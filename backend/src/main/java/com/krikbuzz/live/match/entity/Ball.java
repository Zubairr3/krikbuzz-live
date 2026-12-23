package com.krikbuzz.live.match.entity;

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
import org.hibernate.annotations.ColumnDefault;

/**
 * One delivery. {@code seq} increases by one per delivery within a match and is the cursor clients use
 * to catch up: "give me everything after seq N". The unique constraint guarantees no two balls of a
 * match can share a seq, even if two writers race.
 *
 * <p>{@code roundNo} is which run-through of the match a ball belongs to. A normal match has one round.
 * The always-live demo match starts a new round each time it finishes, so it can loop forever while
 * {@code seq} keeps increasing and the scoreboard only counts the current round.
 */
@Entity
@Table(name = "balls",
        uniqueConstraints = @UniqueConstraint(name = "uk_ball_match_seq", columnNames = {"match_id", "seq"}),
        indexes = @Index(name = "idx_ball_match_round_innings", columnList = "match_id, round_no, innings"))
public class Ball {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false)
    private String matchId;

    @ColumnDefault("1") // lets Hibernate add this NOT NULL column to a table that already has rows
    @Column(name = "round_no", nullable = false)
    private int roundNo = 1;

    @Column(nullable = false)
    private long seq;

    @Column(nullable = false)
    private int innings;

    /** Zero-based over this delivery belongs to (over 0 is the first over). */
    @Column(name = "over_no", nullable = false)
    private int over;

    /** Legal deliveries bowled in this over, counting this one (0 to 6). */
    @Column(name = "ball_in_over", nullable = false)
    private int ballInOver;

    @Column(nullable = false)
    private String batter;

    @Column(nullable = false)
    private String bowler;

    /** Runs scored off the bat. */
    @Column(nullable = false)
    private int runs;

    /** Extras conceded on this delivery (wide/no-ball penalty, byes, leg byes). */
    @Column(nullable = false)
    private int extras;

    @Enumerated(EnumType.STRING)
    @Column(name = "extra_type", nullable = false)
    private ExtraType extraType;

    @Column(nullable = false)
    private boolean legal;

    @Column(nullable = false)
    private boolean wicket;

    @Column(name = "wicket_type")
    private String wicketType;

    /** One line of AI commentary, filled in after the ball is published. May be null for a while. */
    @Column(length = 500)
    private String commentary;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected Ball() {
    }

    /** A ball in round 1 (the only round of an ordinary match). */
    public Ball(String matchId, long seq, int innings, int over, int ballInOver, String batter, String bowler,
                int runs, int extras, ExtraType extraType, boolean wicket, String wicketType) {
        this(matchId, 1, seq, innings, over, ballInOver, batter, bowler, runs, extras, extraType, wicket,
                wicketType);
    }

    public Ball(String matchId, int roundNo, long seq, int innings, int over, int ballInOver, String batter,
                String bowler, int runs, int extras, ExtraType extraType, boolean wicket, String wicketType) {
        this.matchId = matchId;
        this.roundNo = roundNo;
        this.seq = seq;
        this.innings = innings;
        this.over = over;
        this.ballInOver = ballInOver;
        this.batter = batter;
        this.bowler = bowler;
        this.runs = runs;
        this.extras = extras;
        this.extraType = extraType;
        this.legal = extraType.isLegalDelivery();
        this.wicket = wicket;
        this.wicketType = wicketType;
    }

    public int totalRuns() {
        return runs + extras;
    }

    public Long getId() {
        return id;
    }

    public String getMatchId() {
        return matchId;
    }

    public int getRoundNo() {
        return roundNo;
    }

    public long getSeq() {
        return seq;
    }

    public int getInnings() {
        return innings;
    }

    public int getOver() {
        return over;
    }

    public int getBallInOver() {
        return ballInOver;
    }

    public String getBatter() {
        return batter;
    }

    public String getBowler() {
        return bowler;
    }

    public int getRuns() {
        return runs;
    }

    public int getExtras() {
        return extras;
    }

    public ExtraType getExtraType() {
        return extraType;
    }

    public boolean isLegal() {
        return legal;
    }

    public boolean isWicket() {
        return wicket;
    }

    public String getWicketType() {
        return wicketType;
    }

    public String getCommentary() {
        return commentary;
    }

    public void setCommentary(String commentary) {
        this.commentary = commentary;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
