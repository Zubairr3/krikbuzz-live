package com.krikbuzz.live.prediction.service;

import java.util.OptionalInt;

/**
 * The rules of predicting, as pure functions with no database, so they are easy to test exhaustively.
 *
 * <p>A position is (round, innings, over). Positions are ordered by round, then innings, then over. An
 * over "has started" as soon as one delivery of it exists, and from then on it can no longer be predicted.
 */
final class PredictionRules {

    static final int WICKETS_TO_END_INNINGS = 10;

    private PredictionRules() {
    }

    record Pos(int round, int innings, int over) {
    }

    /** Where the match stands: the position of its latest ball, and whether that ball's innings is over. */
    record State(Pos latest, boolean inningsFinished) {

        static State noBallsYet() {
            return new State(null, false);
        }
    }

    /** True when no more deliveries can be bowled in the innings. Mirrors the simulator's own rule. */
    static boolean inningsFinished(int innings, int legalBalls, int wickets, int runs, int firstInningsRuns,
                                   int maxOvers) {
        return legalBalls >= maxOvers * 6
                || wickets >= WICKETS_TO_END_INNINGS
                || (innings == 2 && runs > firstInningsRuns);
    }

    /** True when the latest innings is the second one and it is over, or is in its final over. */
    private static boolean roundEnding(State s, int maxOvers) {
        return s.latest().innings() == 2 && (s.inningsFinished() || s.latest().over() + 1 >= maxOvers);
    }

    /** True when the latest innings is over, or is in its final over. */
    private static boolean inningsEnding(State s, int maxOvers) {
        return s.inningsFinished() || s.latest().over() + 1 >= maxOvers;
    }

    /** The earliest over that can still be predicted. */
    static Pos nextOpen(State s, int maxOvers) {
        if (s.latest() == null) {
            return new Pos(1, 1, 0);
        }
        Pos l = s.latest();
        if (inningsEnding(s, maxOvers)) {
            return l.innings() == 1 ? new Pos(l.round(), 2, 0) : new Pos(l.round() + 1, 1, 0);
        }
        return new Pos(l.round(), l.innings(), l.over() + 1);
    }

    /**
     * The round a prediction for (innings, over) would belong to, or empty if it is locked: its over
     * has started, is in the past, or can no longer happen because the innings is over.
     */
    static OptionalInt openRound(State s, int innings, int over, int maxOvers) {
        if (s.latest() == null) {
            return OptionalInt.of(1);
        }
        Pos l = s.latest();
        if (roundEnding(s, maxOvers)) {
            // Nothing is left to bowl in this round, so only the next round's first innings is open.
            return innings == 1 ? OptionalInt.of(l.round() + 1) : OptionalInt.empty();
        }
        if (innings < l.innings()) {
            return OptionalInt.empty();
        }
        if (innings == l.innings() && (over <= l.over() || s.inningsFinished())) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(l.round());
    }

    /**
     * Has the over of a prediction ended, given where the match is now? Everything strictly before the
     * latest ball's over has ended (including overs that were cut short by an innings ending). The
     * latest ball's own over has ended only if that ball was its 6th legal delivery.
     */
    static boolean isFinished(Pos prediction, Pos latest, boolean latestOverComplete) {
        int byRound = Integer.compare(prediction.round(), latest.round());
        if (byRound != 0) {
            return byRound < 0;
        }
        int byInnings = Integer.compare(prediction.innings(), latest.innings());
        if (byInnings != 0) {
            return byInnings < 0;
        }
        int byOver = Integer.compare(prediction.over(), latest.over());
        if (byOver != 0) {
            return byOver < 0;
        }
        return latestOverComplete;
    }
}