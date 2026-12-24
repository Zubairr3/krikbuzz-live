package com.krikbuzz.live.prediction.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * One fan's guess for one over of one round of a match.
 *
 * <p>The unique constraint is what really guarantees "one prediction per fan per over": even if two
 * requests race past the service's own check, the database refuses the second row.
 */
@Entity
@Table(name = "predictions",
        uniqueConstraints = @UniqueConstraint(name = "uk_prediction_fan_over",
                columnNames = {"match_id", "user_id", "round_no", "innings", "over_no"}),
        indexes = @Index(name = "idx_prediction_match_scored", columnList = "match_id, scored"))
public class Prediction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false)
    private String matchId;

    @Column(name = "user_id", nullable = false)
    private long userId;

    @Column(name = "round_no", nullable = false)
    private int roundNo;

    @Column(nullable = false)
    private int innings;

    /** Same numbering as a ball's {@code over}: the first over is 0. */
    @Column(name = "over_no", nullable = false)
    private int over;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private Bucket bucket;

    @Column(nullable = false)
    private boolean scored;

    @Column(nullable = false)
    private int points;

    /** Runs actually scored in the over; stays null if the over was never bowled (the prediction is void). */
    @Column(name = "actual_runs")
    private Integer actualRuns;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected Prediction() {
    }

    public Prediction(String matchId, long userId, int roundNo, int innings, int over, Bucket bucket) {
        this.matchId = matchId;
        this.userId = userId;
        this.roundNo = roundNo;
        this.innings = innings;
        this.over = over;
        this.bucket = bucket;
    }

    /**
     * Marks the over as finished and awards points. Pass null if the over never happened (the innings
     * ended first): the prediction is closed with 0 points. Setting, not adding, makes this safe to repeat.
     */
    public void settle(Integer actualRuns) {
        this.actualRuns = actualRuns;
        this.points = actualRuns == null ? 0 : bucket.pointsAgainst(Bucket.forRuns(actualRuns));
        this.scored = true;
    }

    public Long getId() {
        return id;
    }

    public String getMatchId() {
        return matchId;
    }

    public long getUserId() {
        return userId;
    }

    public int getRoundNo() {
        return roundNo;
    }

    public int getInnings() {
        return innings;
    }

    public int getOver() {
        return over;
    }

    public Bucket getBucket() {
        return bucket;
    }

    public boolean isScored() {
        return scored;
    }

    public int getPoints() {
        return points;
    }

    public Integer getActualRuns() {
        return actualRuns;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}