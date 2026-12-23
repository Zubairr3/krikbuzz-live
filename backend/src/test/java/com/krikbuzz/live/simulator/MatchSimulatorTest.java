package com.krikbuzz.live.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.service.BallService;
import com.krikbuzz.live.match.entity.Match;
import com.krikbuzz.live.match.repository.MatchRepository;
import com.krikbuzz.live.match.entity.MatchStatus;
import com.krikbuzz.live.match.service.ScoreService;
import com.krikbuzz.live.match.service.ScoreService.InningsScore;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** The simulator against the real services and an in-memory database. */
@SpringBootTest
@ActiveProfiles("test")
class MatchSimulatorTest {

    private static final int OVERS = 2; // 12 legal balls per innings keeps rounds short

    @Autowired
    MatchSimulator simulator;
    @Autowired
    MatchRepository matches;
    @Autowired
    BallService ballService;
    @Autowired
    ScoreService scoreService;

    private String newMatch() {
        String id = "sim-" + UUID.randomUUID();
        matches.save(new Match(id, "Sim test", "A", "B", MatchStatus.LIVE, OVERS));
        return id;
    }

    private List<Ball> bowl(String id, int n) {
        List<Ball> bowled = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            bowled.add(simulator.advance(id));
        }
        return bowled;
    }

    @Test
    void seqIsContiguousAcrossManyRounds() {
        String id = newMatch();

        List<Ball> bowled = bowl(id, 400);

        for (int i = 0; i < bowled.size(); i++) {
            assertThat(bowled.get(i).getSeq()).isEqualTo(i + 1L);
        }
    }

    @Test
    void everyInningsObeysTheRulesOfTheGame() {
        String id = newMatch();
        List<Ball> bowled = bowl(id, 600);

        Map<Integer, Map<Integer, List<Ball>>> byRoundAndInnings = new TreeMap<>();
        for (Ball b : bowled) {
            byRoundAndInnings.computeIfAbsent(b.getRoundNo(), r -> new TreeMap<>())
                    .computeIfAbsent(b.getInnings(), i -> new ArrayList<>()).add(b);
        }
        int lastRound = byRoundAndInnings.keySet().stream().max(Integer::compare).orElseThrow();
        assertThat(lastRound).as("the demo should have looped many times").isGreaterThan(5);

        byRoundAndInnings.forEach((round, innings) -> {
            List<Ball> first = innings.get(1);
            List<Ball> second = innings.get(2);
            assertThat(first).as("round %d innings 1", round).isNotNull();
            boolean roundInProgress = round == lastRound;

            assertInningsIsLegal(first, OVERS);
            if (second != null) {
                // Innings 2 only exists once innings 1 is truly over.
                assertThat(isOver(first)).as("round %d: innings 1 ended before innings 2", round).isTrue();
                assertInningsIsLegal(second, OVERS);
                int target = first.stream().mapToInt(Ball::totalRuns).sum();
                int runsBeforeLast = 0;
                for (int i = 0; i < second.size() - 1; i++) {
                    runsBeforeLast += second.get(i).totalRuns();
                }
                assertThat(runsBeforeLast)
                        .as("round %d: no ball bowled after the target was passed", round)
                        .isLessThanOrEqualTo(target);
            }
            if (!roundInProgress) {
                assertThat(second).as("round %d finished both innings", round).isNotNull();
                int target = first.stream().mapToInt(Ball::totalRuns).sum();
                int chased = second.stream().mapToInt(Ball::totalRuns).sum();
                assertThat(isOver(second) || chased > target)
                        .as("round %d: innings 2 ended for a reason", round).isTrue();
            }
        });
    }

    /** Overs, ball-in-over and the legal flag follow the laws on every single ball. */
    @Test
    void overNumbersFollowLegalBallsOnly() {
        String id = newMatch();
        List<Ball> bowled = bowl(id, 300);

        Map<String, Integer> legalSoFar = new TreeMap<>();
        for (Ball b : bowled) {
            String key = b.getRoundNo() + "/" + b.getInnings();
            int legalBefore = legalSoFar.getOrDefault(key, 0);
            assertThat(b.getOver()).as("over of seq %d", b.getSeq()).isEqualTo(legalBefore / 6);
            int expectedBallInOver = b.isLegal() ? legalBefore % 6 + 1 : legalBefore % 6;
            assertThat(b.getBallInOver()).as("ball in over of seq %d", b.getSeq()).isEqualTo(expectedBallInOver);
            assertThat(b.getBallInOver()).isBetween(0, 6);
            if (b.isLegal()) {
                legalSoFar.put(key, legalBefore + 1);
            }
        }
    }

    @Test
    void ballsFromOlderRoundsAreRetained() {
        String id = newMatch();
        List<Ball> bowled = bowl(id, 400);
        int lastRound = bowled.get(bowled.size() - 1).getRoundNo();
        assertThat(lastRound).as("the demo should have looped many times").isGreaterThan(5);

        List<Ball> stored = ballService.all(id);

        assertThat(stored).as("every ball ever bowled is still stored").hasSize(400);
        for (int round = 1; round <= lastRound; round++) {
            int r = round;
            assertThat(stored).as("round %d is still stored", r).anyMatch(b -> b.getRoundNo() == r);
        }
        // Round by round, what is stored is exactly what was bowled.
        for (int round = 1; round <= lastRound; round++) {
            int r = round;
            List<Long> bowledSeqs = bowled.stream().filter(b -> b.getRoundNo() == r).map(Ball::getSeq).toList();
            List<Long> storedSeqs = ballService.inRound(id, r).stream().map(Ball::getSeq).toList();
            assertThat(storedSeqs).as("round %d", r).isEqualTo(bowledSeqs);
        }
    }

    @Test
    void seqKeepsIncreasingByOneAcrossRoundChanges() {
        String id = newMatch();
        List<Ball> bowled = bowl(id, 400);

        int roundChanges = 0;
        for (int i = 1; i < bowled.size(); i++) {
            Ball previous = bowled.get(i - 1);
            Ball current = bowled.get(i);
            assertThat(current.getSeq()).as("seq after seq %d", previous.getSeq())
                    .isEqualTo(previous.getSeq() + 1);
            if (current.getRoundNo() != previous.getRoundNo()) {
                roundChanges++;
                assertThat(current.getRoundNo()).isEqualTo(previous.getRoundNo() + 1);
                assertThat(current.getInnings()).as("a new round starts with innings 1").isEqualTo(1);
            }
        }
        assertThat(roundChanges).as("the test must actually cross round boundaries").isGreaterThan(5);
        // The stored copy agrees: seq 1..400, no gaps, no resets, no duplicates.
        List<Long> storedSeqs = ballService.all(id).stream().map(Ball::getSeq).toList();
        for (int i = 0; i < storedSeqs.size(); i++) {
            assertThat(storedSeqs.get(i)).isEqualTo(i + 1L);
        }
    }

    @Test
    void reconnectingFromAnOldSeqRetrievesEveryLaterBallInOrder() {
        String id = newMatch();
        List<Ball> bowled = bowl(id, 400);
        int lastRound = bowled.get(bowled.size() - 1).getRoundNo();

        // A fan who last saw the very start, a seq early in round 1, the middle, and the last ball.
        for (long since : new long[] {0, 1, 7, 150, 399, 400}) {
            List<Long> expected = bowled.stream().map(Ball::getSeq).filter(s -> s > since).toList();

            List<Ball> caughtUp = ballService.after(id, since);

            assertThat(caughtUp).extracting(Ball::getSeq)
                    .as("balls after seq %d", since)
                    .isEqualTo(expected)
                    .isSorted();
        }
        // The oldest fan recovers balls from every round, not just the latest.
        List<Ball> fromTheStart = ballService.after(id, 0);
        assertThat(fromTheStart).extracting(Ball::getRoundNo).first().isEqualTo(1);
        assertThat(fromTheStart).extracting(Ball::getRoundNo).last().isEqualTo(lastRound);
        assertThat(fromTheStart).extracting(Ball::getRoundNo).isSorted();
        assertThat(fromTheStart).hasSize(400);
    }

    @Test
    void scoreboardCountsOnlyTheCurrentRoundEvenThoughOlderRoundsAreStored() {
        String id = newMatch();
        List<Ball> bowled = bowl(id, 250);
        int round = bowled.get(bowled.size() - 1).getRoundNo();
        assertThat(round).isGreaterThan(3);

        List<InningsScore> board = scoreService.compute(ballService.inRound(id, round));

        int expectedRuns1 = bowled.stream().filter(b -> b.getRoundNo() == round && b.getInnings() == 1)
                .mapToInt(Ball::totalRuns).sum();
        assertThat(board.get(0).innings()).isEqualTo(1);
        assertThat(board.get(0).runs()).isEqualTo(expectedRuns1);
        assertThat(board.get(0).legalBalls()).isLessThanOrEqualTo(OVERS * 6);
        assertThat(board.get(0).wickets()).isLessThanOrEqualTo(10);

        // Older rounds are stored, and counting them would give a visibly different (larger) number:
        // that is exactly what the round-scoped scoreboard must not do.
        int runsInAllStoredBalls = ballService.all(id).stream().mapToInt(Ball::totalRuns).sum();
        int runsInCurrentRound = board.stream().mapToInt(InningsScore::runs).sum();
        assertThat(ballService.all(id).size()).isEqualTo(250);
        assertThat(runsInCurrentRound).isLessThan(runsInAllStoredBalls);
        assertThat(board.stream().mapToInt(InningsScore::legalBalls).sum())
                .isLessThanOrEqualTo(2 * OVERS * 6);
    }

    @Test
    void schedulerBowlsOnItsOwnAndStopsOnRequest() {
        String id = newMatch();

        assertThat(simulator.isRunning(id)).isFalse();
        assertThat(simulator.start(id)).isTrue();
        assertThat(simulator.start(id)).as("second start is a no-op").isFalse();
        assertThat(simulator.isRunning(id)).isTrue();

        await().atMost(Duration.ofSeconds(10)).until(() -> ballService.all(id).size() >= 5);

        assertThat(simulator.stop(id)).isTrue();
        assertThat(simulator.stop(id)).as("already stopped").isFalse();
        assertThat(simulator.isRunning(id)).isFalse();

        await().pollDelay(Duration.ofMillis(200)).atMost(Duration.ofSeconds(5)).until(() -> true);
        int afterStop = ballService.all(id).size();
        await().pollDelay(Duration.ofMillis(250)).atMost(Duration.ofSeconds(5)).until(() -> true);
        assertThat(ballService.all(id)).hasSize(afterStop); // nothing more is bowled
    }

    @Test
    void anAdminBallAndTheSchedulerNeverBowlTheSameDeliveryTwice() throws Exception {
        String id = newMatch();
        simulator.start(id);

        ExecutorService pool = Executors.newFixedThreadPool(4);
        List<Future<?>> futures = new ArrayList<>();
        for (int t = 0; t < 4; t++) {
            futures.add(pool.submit(() -> bowl(id, 25)));
        }
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();
        simulator.stop(id);
        await().pollDelay(Duration.ofMillis(100)).atMost(Duration.ofSeconds(5)).until(() -> true);

        List<Ball> stored = ballService.all(id);
        List<Long> seqs = stored.stream().map(Ball::getSeq).toList();
        assertThat(seqs).doesNotHaveDuplicates().isSorted();
        for (int i = 0; i < seqs.size(); i++) {
            assertThat(seqs.get(i)).isEqualTo(i + 1L); // starts at 1, no gaps, nothing deleted
        }
        // 4 threads x 25 balls were bowled, plus any the scheduler added.
        assertThat(seqs).hasSizeGreaterThanOrEqualTo(100);
    }

    @Test
    void unknownMatchIsRejected() {
        assertThatThrownBy(() -> simulator.advance("no-such-match"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no-such-match");
    }

    // ---- helpers ----

    private static boolean isOver(List<Ball> inningsBalls) {
        long legal = inningsBalls.stream().filter(Ball::isLegal).count();
        long wickets = inningsBalls.stream().filter(Ball::isWicket).count();
        return legal >= OVERS * 6L || wickets >= 10;
    }

    private static void assertInningsIsLegal(List<Ball> inningsBalls, int overs) {
        long legal = inningsBalls.stream().filter(Ball::isLegal).count();
        long wickets = inningsBalls.stream().filter(Ball::isWicket).count();
        assertThat(legal).as("legal balls in an innings").isLessThanOrEqualTo(overs * 6L);
        assertThat(wickets).as("wickets in an innings").isLessThanOrEqualTo(10);
    }
}