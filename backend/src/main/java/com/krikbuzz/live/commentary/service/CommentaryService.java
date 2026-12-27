package com.krikbuzz.live.commentary.service;

import com.krikbuzz.live.ai.AiClient;
import com.krikbuzz.live.commentary.dto.CommentaryDtos.CommentaryEvent;
import com.krikbuzz.live.commentary.dto.CommentaryDtos.Facts;
import com.krikbuzz.live.match.dto.MatchDtos.BallDto;
import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.event.BallAppendedEvent;
import com.krikbuzz.live.match.repository.BallRepository;
import com.krikbuzz.live.match.service.BallService;
import com.krikbuzz.live.match.service.ScoreService;
import com.krikbuzz.live.match.service.ScoreService.InningsScore;
import com.krikbuzz.live.realtime.EventHub;
import com.krikbuzz.live.realtime.EventTypes;
import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * One line of commentary per ball, written AFTER the ball is stored and broadcast.
 *
 * <p>The listener only drops a task on a small bounded queue and returns, so the ball feed is never
 * delayed. A worker thread then builds the facts, writes the deterministic template line, and for
 * notable balls (wicket, four, six) may swap in an AI rewrite that passes {@link CommentaryGuard}.
 * The line is saved only if the ball has none yet, and broadcast on /ws/events only when saved, so
 * every ball gets exactly one commentary line and one event.
 */
@Service
public class CommentaryService {

    private static final Logger log = LoggerFactory.getLogger(CommentaryService.class);

    static final String INSTRUCTION = "You write one short line of cricket commentary (under 25 words, "
            + "one sentence, plain English) about a single delivery. Use ONLY the facts given. Do not add "
            + "any number, name, statistic, milestone or opinion that is not in the facts. Output the line only.";

    private final BallService ballService;
    private final BallRepository ballRepository;
    private final ScoreService scoreService;
    private final EventHub events;
    private final AiClient ai;
    private final ThreadPoolExecutor pool;

    public CommentaryService(BallService ballService, BallRepository ballRepository, ScoreService scoreService,
                             EventHub events, AiClient ai) {
        this.ballService = ballService;
        this.ballRepository = ballRepository;
        this.scoreService = scoreService;
        this.events = events;
        this.ai = ai;
        AtomicInteger n = new AtomicInteger();
        ThreadFactory daemon = r -> {
            Thread t = new Thread(r, "commentary-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        };
        this.pool = new ThreadPoolExecutor(2, 2, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(500), daemon);
    }

    /** Runs inside BallService.append, so it must return immediately and never throw. */
    @EventListener
    public void onBall(BallAppendedEvent event) {
        BallDto ball = event.ball();
        try {
            pool.execute(() -> {
                try {
                    generate(ball.matchId(), ball.seq());
                } catch (Exception e) {
                    log.warn("Commentary failed for {}#{}: {}", ball.matchId(), ball.seq(), e.toString());
                }
            });
        } catch (RejectedExecutionException e) {
            log.warn("Commentary queue full; skipping {}#{}", ball.matchId(), ball.seq());
        }
    }

    /** Writes and broadcasts the commentary of one ball. Safe to call twice: the second call does nothing. */
    public void generate(String matchId, long seq) {
        Optional<Ball> found = ballRepository.findByMatchIdAndSeq(matchId, seq);
        if (found.isEmpty() || found.get().getCommentary() != null) {
            return;
        }
        Ball ball = found.get();
        Facts facts = factsFor(ball);

        String text = CommentaryTemplates.line(facts);
        String source = ai.isConfigured() ? "fallback" : "template";
        if (ai.isConfigured()) {
            Optional<String> rewritten;
            try {
                rewritten = ai.complete(INSTRUCTION, describe(facts));
            } catch (RuntimeException e) {
                rewritten = Optional.empty(); // a misbehaving provider must never cost the ball its line
            }
            if (rewritten.isPresent() && CommentaryGuard.accepts(rewritten.get(), facts)) {
                text = rewritten.get();
                source = "ai";
            }
        }
        if (ballRepository.setCommentaryIfAbsent(matchId, seq, text) == 1) {
            events.publish(matchId, EventTypes.COMMENTARY, new CommentaryEvent(
                    seq, ball.getRoundNo(), ball.getInnings(), facts.overLabel(), text, source));
        }
    }

    private Facts factsFor(Ball b) {
        List<Ball> upTo = ballService.inRound(b.getMatchId(), b.getRoundNo()).stream()
                .filter(x -> x.getInnings() == b.getInnings() && x.getSeq() <= b.getSeq())
                .toList();
        InningsScore s = scoreService.compute(upTo).stream().findFirst()
                .orElse(new InningsScore(b.getInnings(), b.totalRuns(), b.isWicket() ? 1 : 0, 0, "0.0", 0));
        return new Facts(b.getBatter(), b.getBowler(), b.getRuns(), b.getExtras(), b.totalRuns(),
                b.getExtraType(), b.isWicket(), b.getWicketType(), b.getOver() + "." + b.getBallInOver(),
                s.runs(), s.wickets(), s.overs());
    }

    private static String describe(Facts f) {
        return "Batter: " + f.batter() + "\nBowler: " + f.bowler() + "\nRuns off the bat: " + f.runs()
                + "\nExtras: " + f.extras() + " (" + f.extraType() + ")\nWicket: "
                + (f.wicket() ? "yes, " + f.wicketType() : "no") + "\nOver.ball: " + f.overLabel()
                + "\nInnings score after this ball: " + f.inningsRuns() + "/" + f.inningsWickets() + " in "
                + f.inningsOvers() + " overs";
    }

    @PreDestroy
    void shutdown() {
        pool.shutdownNow();
    }
}