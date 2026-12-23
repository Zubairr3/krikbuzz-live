package com.krikbuzz.live.simulator;

import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.dto.BallInput;
import com.krikbuzz.live.match.entity.ExtraType;
import java.util.List;
import java.util.Random;

/**
 * Decides what the next delivery of the demo match is. Pure logic: it reads the balls of the current
 * round and returns the next {@link BallInput}, so it needs no database and is easy to test with a
 * seeded {@link Random}.
 *
 * <p>It also decides when an innings ends and when the match starts over:
 * innings 1 ends after the over limit or 10 wickets; innings 2 also ends when the target is passed;
 * after innings 2 the next delivery is round + 1, innings 1, so the demo loops forever.
 */
public final class BallPlanner {

    static final List<String> TEAM_A = List.of(
            "Aarav Nair", "Vihaan Rao", "Kabir Menon", "Ishaan Pillai", "Arjun Bhatt", "Dev Kulkarni",
            "Neel Verma", "Rudra Iyer", "Samar Khanna", "Yash Tandon", "Om Prakash");

    static final List<String> TEAM_B = List.of(
            "Zain Qureshi", "Aditya Sethi", "Reyansh Gill", "Vivaan Malik", "Krish Anand", "Shaurya Bedi",
            "Tanay Ghosh", "Veer Chauhan", "Harsh Vora", "Pranav Dutta", "Lakshya Rane");

    private static final List<String> WICKET_TYPES = List.of("bowled", "caught", "lbw", "run out", "stumped");
    private static final int WICKETS_TO_END_INNINGS = 10;
    private static final int BOWLERS_USED = 5; // the last five in the order take an over each in turn

    private final Random random;

    public BallPlanner(Random random) {
        this.random = random;
    }

    /**
     * @param currentRound every ball of the latest round, oldest first (empty if the match has not started)
     * @param maxOvers     overs per innings
     */
    public BallInput next(List<Ball> currentRound, int maxOvers) {
        int round = 1;
        int innings = 1;
        InningsState state = InningsState.fresh();

        if (!currentRound.isEmpty()) {
            Ball last = currentRound.get(currentRound.size() - 1);
            round = last.getRoundNo();
            innings = last.getInnings();
            int firstInningsRuns = runsOf(currentRound, 1);
            state = InningsState.replay(ballsOf(currentRound, innings));
            if (isFinished(state, innings, maxOvers, firstInningsRuns)) {
                if (innings == 1) {
                    innings = 2;
                } else {
                    round++;
                    innings = 1;
                }
                state = InningsState.fresh();
            }
        }
        return delivery(round, innings, state);
    }

    /** True when no more deliveries can be bowled in this innings. */
    static boolean isFinished(InningsState state, int innings, int maxOvers, int firstInningsRuns) {
        return state.legalBalls() >= maxOvers * 6
                || state.wickets() >= WICKETS_TO_END_INNINGS
                || (innings == 2 && state.runs() > firstInningsRuns); // chased the target down
    }

    private BallInput delivery(int round, int innings, InningsState state) {
        List<String> batting = innings == 1 ? TEAM_A : TEAM_B;
        List<String> bowling = innings == 1 ? TEAM_B : TEAM_A;
        String batter = batting.get(state.strikerIdx());
        int over = state.legalBalls() / 6;
        String bowler = bowling.get(bowling.size() - BOWLERS_USED + (over % BOWLERS_USED));

        double r = random.nextDouble();
        if (r < 0.04) {
            return new BallInput(innings, batter, bowler, 0, 1, ExtraType.WIDE, false, null, round);
        }
        if (r < 0.06) {
            return new BallInput(innings, batter, bowler, runsOffBat(), 1, ExtraType.NO_BALL, false, null, round);
        }
        if (r < 0.07) {
            return new BallInput(innings, batter, bowler, 0, 1, ExtraType.BYE, false, null, round);
        }
        if (r < 0.08) {
            return new BallInput(innings, batter, bowler, 0, 1, ExtraType.LEG_BYE, false, null, round);
        }
        if (r < 0.14) {
            String how = WICKET_TYPES.get(random.nextInt(WICKET_TYPES.size()));
            return new BallInput(innings, batter, bowler, 0, 0, ExtraType.NONE, true, how, round);
        }
        return new BallInput(innings, batter, bowler, runsOffBat(), 0, ExtraType.NONE, false, null, round);
    }

    private int runsOffBat() {
        double x = random.nextDouble();
        if (x < 0.35) {
            return 0;
        }
        if (x < 0.65) {
            return 1;
        }
        if (x < 0.75) {
            return 2;
        }
        if (x < 0.77) {
            return 3;
        }
        if (x < 0.90) {
            return 4;
        }
        return 6;
    }

    private static List<Ball> ballsOf(List<Ball> balls, int innings) {
        return balls.stream().filter(b -> b.getInnings() == innings).toList();
    }

    private static int runsOf(List<Ball> balls, int innings) {
        return ballsOf(balls, innings).stream().mapToInt(Ball::totalRuns).sum();
    }
}
