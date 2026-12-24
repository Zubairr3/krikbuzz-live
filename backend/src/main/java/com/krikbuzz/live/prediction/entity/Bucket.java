package com.krikbuzz.live.prediction.entity;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * The runs a fan expects in an over: "0-5", "6-10" or "11+". The buckets are ordered, so "the next
 * one" (the neighbouring bucket) is worth partial points.
 */
public enum Bucket {
    LOW("0-5"),
    MID("6-10"),
    HIGH("11+");

    public static final int POINTS_EXACT = 10;
    public static final int POINTS_ADJACENT = 3;

    private final String label;

    Bucket(String label) {
        this.label = label;
    }

    /** The text used in the API, e.g. "6-10". */
    @JsonValue
    public String label() {
        return label;
    }

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static Bucket fromLabel(String label) {
        if (label != null) {
            String trimmed = label.trim();
            for (Bucket bucket : values()) {
                if (bucket.label.equals(trimmed)) {
                    return bucket;
                }
            }
        }
        throw new IllegalArgumentException("bucket must be one of 0-5, 6-10, 11+");
    }

    /** The bucket that a given number of runs in an over falls into. */
    public static Bucket forRuns(int runs) {
        if (runs < 0) {
            throw new IllegalArgumentException("runs cannot be negative");
        }
        if (runs <= 5) {
            return LOW;
        }
        return runs <= 10 ? MID : HIGH;
    }

    /** 10 for the right bucket, 3 for the neighbouring one, 0 otherwise. */
    public int pointsAgainst(Bucket actual) {
        int distance = Math.abs(ordinal() - actual.ordinal());
        if (distance == 0) {
            return POINTS_EXACT;
        }
        return distance == 1 ? POINTS_ADJACENT : 0;
    }
}