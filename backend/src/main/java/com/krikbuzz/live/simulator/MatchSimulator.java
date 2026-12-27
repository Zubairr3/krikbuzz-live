package com.krikbuzz.live.simulator;

import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.dto.BallInput;
import com.krikbuzz.live.match.service.BallService;
import com.krikbuzz.live.match.entity.Match;
import com.krikbuzz.live.match.repository.MatchRepository;
import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Drives a match by bowling one delivery every {@code interval-ms}. Every delivery goes through
 * {@link BallService#append}, the same path any real feed would use, so seq numbers, overs and the
 * scoreboard are produced by exactly the same code.
 *
 * <p>Every ball is kept permanently. The simulator never deletes history: a client that was away for
 * any length of time can still fetch every ball after its last seq.
 *
 * <p>This runs in one server instance. With several instances, only one should run the simulator,
 * otherwise each would bowl its own balls into the same match.
 */
@Service
public class MatchSimulator {

    private static final Logger log = LoggerFactory.getLogger(MatchSimulator.class);

    private final BallService ballService;
    private final MatchRepository matches;
    private final long intervalMs;
    private final BallPlanner planner = new BallPlanner(new Random());
    private final Map<String, ScheduledFuture<?>> running = new ConcurrentHashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread t = new Thread(task, "match-simulator");
        t.setDaemon(true);
        return t;
    });

    public MatchSimulator(BallService ballService, MatchRepository matches,
                          @Value("${app.simulator.interval-ms:2000}") long intervalMs) {
        if (intervalMs < 1) {
            throw new IllegalArgumentException("app.simulator.interval-ms must be at least 1");
        }
        if (intervalMs > 3000) {
            log.warn("app.simulator.interval-ms is {}; the brief needs a ball at least every 3000 ms", intervalMs);
        }
        this.ballService = ballService;
        this.matches = matches;
        this.intervalMs = intervalMs;
    }

    /** Starts bowling a ball every interval. Returns false if this match was already running. */
    public boolean start(String matchId) {
        boolean[] created = {false};
        running.computeIfAbsent(matchId, id -> {
            created[0] = true;
            log.info("Simulator started for match {} (one ball every {} ms)", id, intervalMs);
            return scheduler.scheduleWithFixedDelay(() -> tick(id), intervalMs, intervalMs, TimeUnit.MILLISECONDS);
        });
        return created[0];
    }

    /** Stops the scheduled bowling. Returns false if it was not running. */
    public synchronized boolean stop(String matchId) {
        ScheduledFuture<?> future = running.remove(matchId);
        if (future == null) {
            return false;
        }
        future.cancel(false);
        return true;
    }

    public boolean isRunning(String matchId) {
        return running.containsKey(matchId);
    }

    /**
     * Bowls exactly one delivery now. Synchronized so the scheduler thread and an admin request can
     * never both plan from the same state, which would bowl the same delivery twice.
     */
    public synchronized Ball advance(String matchId) {
        Match match = matches.findById(matchId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown match: " + matchId));

        Optional<Ball> last = ballService.latest(matchId);
        int round = last.map(Ball::getRoundNo).orElse(1);
        List<Ball> currentRound = last.isPresent() ? ballService.inRound(matchId, round) : List.of();

        BallInput input = planner.next(matchId, currentRound, match.getMaxOvers());
        Ball ball = ballService.append(matchId, input);

        if (input.round() > round) {
            // A new run-through has begun. Nothing is deleted: every ball of every round stays stored,
            // and seq keeps counting up, so any client can replay from any seq it has ever seen.
            log.info("Match {} started round {} (seq continues at {})", matchId, input.round(), ball.getSeq());
        }
        return ball;
    }

    private synchronized void tick(String matchId) {
        if (!running.containsKey(matchId)) {
            return;
        }
        try {
            advance(matchId);
        } catch (Exception e) {
            // Never let an exception escape: the scheduler would silently stop all future ticks.
            log.warn("Simulator tick failed for match {}: {}", matchId, e.toString());
        }
    }

    @PreDestroy
    void shutdown() {
        scheduler.shutdownNow();
    }
}