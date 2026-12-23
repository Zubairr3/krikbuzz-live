package com.krikbuzz.live.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.dto.BallInput;
import com.krikbuzz.live.match.entity.ExtraType;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Pure tests of the delivery planner: no Spring, no database. */
class BallPlannerTest {

    private static final int OVERS = 5; // 30 legal balls per innings

    private final BallPlanner planner = new BallPlanner(new Random(42));

    private static Ball ball(int round, long seq, int innings, int ballInOver, int runs, boolean wicket) {
        return new Ball("m", round, seq, innings, 0, ballInOver, "bat", "bowl", runs, 0, ExtraType.NONE,
                wicket, wicket ? "bowled" : null);
    }

    /** n legal balls of one innings with the given runs each, numbered so overs are valid. */
    private static List<Ball> legalBalls(int round, int innings, long firstSeq, int n, int runsEach) {
        List<Ball> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            list.add(new Ball("m", round, firstSeq + i, innings, i / 6, i % 6 + 1, "bat", "bowl",
                    runsEach, 0, ExtraType.NONE, false, null));
        }
        return list;
    }

    @Test
    void firstDeliveryOfAnEmptyMatchIsRoundOneInningsOneOpeningBatter() {
        BallInput first = planner.next(List.of(), OVERS);

        assertThat(first.round()).isEqualTo(1);
        assertThat(first.innings()).isEqualTo(1);
        assertThat(first.batter()).isEqualTo(BallPlanner.TEAM_A.get(0));
        assertThat(BallPlanner.TEAM_B).contains(first.bowler());
    }

    @Test
    void inningsOneContinuesWhileOversAndWicketsRemain() {
        List<Ball> balls = legalBalls(1, 1, 1, 29, 1); // one ball short of 5 overs

        BallInput next = planner.next(balls, OVERS);

        assertThat(next.round()).isEqualTo(1);
        assertThat(next.innings()).isEqualTo(1);
    }

    @Test
    void inningsOneEndsAfterTheOverLimitAndInningsTwoStartsWithTheOtherTeam() {
        List<Ball> balls = legalBalls(1, 1, 1, 30, 1);

        BallInput next = planner.next(balls, OVERS);

        assertThat(next.round()).isEqualTo(1);
        assertThat(next.innings()).isEqualTo(2);
        assertThat(next.batter()).isEqualTo(BallPlanner.TEAM_B.get(0));
        assertThat(BallPlanner.TEAM_A).contains(next.bowler());
    }

    @Test
    void inningsOneEndsWhenAllOut() {
        List<Ball> balls = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            balls.add(new Ball("m", 1, i + 1, 1, 0, i + 1, "bat", "bowl", 0, 0, ExtraType.NONE, true, "bowled"));
        }

        assertThat(planner.next(balls, OVERS).innings()).isEqualTo(2);
    }

    @Test
    void wideDoesNotUseUpABallOfTheOverLimit() {
        List<Ball> balls = legalBalls(1, 1, 1, 29, 0);
        balls.add(new Ball("m", 1, 30, 1, 4, 5, "bat", "bowl", 0, 1, ExtraType.WIDE, false, null)); // not legal

        assertThat(planner.next(balls, OVERS).innings()).isEqualTo(1); // still 29 legal balls
    }

    @Test
    void inningsTwoEndsOnlyWhenTheTargetIsPassedNotMerelyEqualled() {
        List<Ball> balls = new ArrayList<>();
        balls.add(ball(1, 1, 1, 1, 6, false));
        balls.add(ball(1, 2, 1, 2, 6, false)); // innings 1 total = 12 (cut short only for the test)
        balls.add(ball(1, 3, 2, 1, 6, false));
        balls.add(ball(1, 4, 2, 2, 6, false)); // 12 = tied, the chase is still on

        BallInput afterTie = planner.next(balls, OVERS);
        assertThat(afterTie.round()).isEqualTo(1);
        assertThat(afterTie.innings()).isEqualTo(2);

        balls.add(ball(1, 5, 2, 3, 1, false)); // 13 > 12: chased down

        BallInput afterChase = planner.next(balls, OVERS);
        assertThat(afterChase.round()).isEqualTo(2);
        assertThat(afterChase.innings()).isEqualTo(1);
        assertThat(afterChase.batter()).isEqualTo(BallPlanner.TEAM_A.get(0)); // fresh innings, openers back
    }

    @Test
    void inningsTwoEndsOnOversAndTheNextDeliveryStartsANewRound() {
        List<Ball> balls = new ArrayList<>(legalBalls(1, 1, 1, 30, 2)); // 60 to chase
        balls.addAll(legalBalls(1, 2, 31, 30, 1));                     // 30: fell short

        BallInput next = planner.next(balls, OVERS);

        assertThat(next.round()).isEqualTo(2);
        assertThat(next.innings()).isEqualTo(1);
    }

    @Test
    void roundNumberKeepsGrowingAcrossRounds() {
        List<Ball> balls = new ArrayList<>(legalBalls(7, 1, 500, 30, 2));
        balls.addAll(legalBalls(7, 2, 530, 30, 1));

        assertThat(planner.next(balls, OVERS).round()).isEqualTo(8);
    }

    @Test
    void oddRunsChangeTheStrikerAndEvenRunsDoNot() {
        InningsState afterOne = InningsState.replay(List.of(ball(1, 1, 1, 1, 1, false)));
        assertThat(afterOne.strikerIdx()).isEqualTo(1);
        assertThat(afterOne.nonStrikerIdx()).isEqualTo(0);

        InningsState afterTwo = InningsState.replay(List.of(ball(1, 1, 1, 1, 2, false)));
        assertThat(afterTwo.strikerIdx()).isEqualTo(0);

        InningsState afterBoundary = InningsState.replay(List.of(ball(1, 1, 1, 1, 4, false)));
        assertThat(afterBoundary.strikerIdx()).isEqualTo(0);
    }

    @Test
    void endsAreChangedAtTheEndOfAnOver() {
        List<Ball> overOfDots = legalBalls(1, 1, 1, 6, 0);

        InningsState state = InningsState.replay(overOfDots);

        assertThat(state.strikerIdx()).isEqualTo(1); // the other batter faces the next over
        assertThat(state.nonStrikerIdx()).isEqualTo(0);
    }

    @Test
    void aWicketBringsInTheNextBatterInOrder() {
        InningsState state = InningsState.replay(List.of(ball(1, 1, 1, 1, 0, true)));

        assertThat(state.wickets()).isEqualTo(1);
        assertThat(state.strikerIdx()).isEqualTo(2);
        assertThat(state.nonStrikerIdx()).isEqualTo(1);
        assertThat(state.nextBatterIdx()).isEqualTo(3);
    }

    @Test
    void byesCountAsRunsRunSoTheBattersCross() {
        Ball bye = new Ball("m", 1, 1, 1, 0, 1, "bat", "bowl", 0, 1, ExtraType.BYE, false, null);

        InningsState state = InningsState.replay(List.of(bye));

        assertThat(state.strikerIdx()).isEqualTo(1);
        assertThat(state.runs()).isEqualTo(1);
        assertThat(state.legalBalls()).isEqualTo(1);
    }

    @Test
    void everyGeneratedDeliveryIsValidCricket() {
        for (long seed = 0; seed < 50; seed++) {
            BallPlanner p = new BallPlanner(new Random(seed));
            for (int i = 0; i < 200; i++) {
                BallInput input = p.next(List.of(), OVERS);
                input.validate(); // throws if a delivery could not happen in cricket
            }
        }
    }

    @Test
    void sameSeedGivesTheSameMatch() {
        BallPlanner a = new BallPlanner(new Random(7));
        BallPlanner b = new BallPlanner(new Random(7));
        for (int i = 0; i < 100; i++) {
            assertThat(a.next(List.of(), OVERS)).isEqualTo(b.next(List.of(), OVERS));
        }
    }

    @Test
    void matchesLookRealisticOverManyDeliveries() {
        BallPlanner p = new BallPlanner(new Random(2026));
        int n = 20_000;
        int wickets = 0;
        int extras = 0;
        int sixes = 0;
        long runs = 0;
        for (int i = 0; i < n; i++) {
            BallInput in = p.next(List.of(), OVERS);
            if (in.wicket()) {
                wickets++;
            }
            if (in.extraType() != ExtraType.NONE) {
                extras++;
            }
            if (in.runs() == 6) {
                sixes++;
            }
            runs += in.runs() + in.extras();
        }
        double wicketRate = (double) wickets / n;
        double extraRate = (double) extras / n;
        double runsPerBall = (double) runs / n;
        assertThat(wicketRate).isBetween(0.04, 0.08);
        assertThat(extraRate).isBetween(0.05, 0.11);
        assertThat(runsPerBall).isBetween(0.9, 1.7); // roughly 5.5 to 10 runs an over
        assertThat(sixes).isPositive();
    }
}
