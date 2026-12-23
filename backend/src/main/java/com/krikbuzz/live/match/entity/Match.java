package com.krikbuzz.live.match.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "matches")
public class Match {

    @Id
    private String id;

    @Column(nullable = false)
    private String title;

    @Column(name = "team_a", nullable = false)
    private String teamA;

    @Column(name = "team_b", nullable = false)
    private String teamB;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MatchStatus status;

    /** Overs per innings. */
    @Column(name = "max_overs", nullable = false)
    private int maxOvers;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected Match() {
    }

    public Match(String id, String title, String teamA, String teamB, MatchStatus status, int maxOvers) {
        this.id = id;
        this.title = title;
        this.teamA = teamA;
        this.teamB = teamB;
        this.status = status;
        this.maxOvers = maxOvers;
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getTeamA() {
        return teamA;
    }

    public String getTeamB() {
        return teamB;
    }

    public MatchStatus getStatus() {
        return status;
    }

    public void setStatus(MatchStatus status) {
        this.status = status;
    }

    public int getMaxOvers() {
        return maxOvers;
    }
}
