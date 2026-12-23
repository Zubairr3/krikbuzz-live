package com.krikbuzz.live.match.dto;


import com.krikbuzz.live.match.entity.ExtraType;
/**
 * What happens on a delivery. The server adds seq, over and ball-in-over when it stores it.
 * {@code round} is which run-through of the match this is (1 for an ordinary match).
 */
public record BallInput(
        int innings,
        String batter,
        String bowler,
        int runs,
        int extras,
        ExtraType extraType,
        boolean wicket,
        String wicketType,
        int round) {

    /** A delivery in round 1, the only round of an ordinary match. */
    public BallInput(int innings, String batter, String bowler, int runs, int extras, ExtraType extraType,
                     boolean wicket, String wicketType) {
        this(innings, batter, bowler, runs, extras, extraType, wicket, wicketType, 1);
    }

    /** Rejects deliveries that can't happen in cricket, so the scorecard can never be corrupted. */
    public void validate() {
        if (round < 1) {
            throw new IllegalArgumentException("round must be 1 or greater");
        }
        if (innings < 1 || innings > 2) {
            throw new IllegalArgumentException("innings must be 1 or 2");
        }
        if (batter == null || batter.isBlank() || bowler == null || bowler.isBlank()) {
            throw new IllegalArgumentException("batter and bowler are required");
        }
        if (extraType == null) {
            throw new IllegalArgumentException("extraType is required");
        }
        if (runs < 0 || runs > 6) {
            throw new IllegalArgumentException("runs off the bat must be between 0 and 6");
        }
        if (extras < 0 || extras > 7) {
            throw new IllegalArgumentException("extras must be between 0 and 7");
        }
        switch (extraType) {
            case NONE -> {
                if (extras != 0) {
                    throw new IllegalArgumentException("extras must be 0 when extraType is NONE");
                }
            }
            case WIDE, BYE, LEG_BYE -> {
                if (extras < 1) {
                    throw new IllegalArgumentException(extraType + " needs at least 1 extra");
                }
                if (runs != 0) {
                    throw new IllegalArgumentException("no runs off the bat on a " + extraType);
                }
            }
            case NO_BALL -> {
                if (extras < 1) {
                    throw new IllegalArgumentException("NO_BALL needs at least 1 extra");
                }
            }
        }
        if (wicket && (wicketType == null || wicketType.isBlank())) {
            throw new IllegalArgumentException("wicketType is required when wicket is true");
        }
    }
}
