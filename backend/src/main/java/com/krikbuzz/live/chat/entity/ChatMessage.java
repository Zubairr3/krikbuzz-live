package com.krikbuzz.live.chat.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * One accepted chat message. Only messages that passed validation, the rate limit and moderation are
 * ever stored, so everything in this table is safe to show to every fan.
 *
 * <p>The sender's display name is copied in at send time, so reading the history never needs a user lookup.
 * The id grows with time, so it doubles as the cursor for "give me what I missed" ({@code ?since=<id>}).
 */
@Entity
@Table(name = "chat_messages",
        indexes = @Index(name = "idx_chat_match_id", columnList = "match_id, id"))
public class ChatMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false)
    private String matchId;

    @Column(name = "user_id", nullable = false)
    private long userId;

    @Column(name = "user_name", nullable = false)
    private String userName;

    /** Called "body" in the database because TEXT is a type name in SQL. */
    @Column(name = "body", nullable = false, length = 500)
    private String text;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected ChatMessage() {
    }

    public ChatMessage(String matchId, long userId, String userName, String text) {
        this.matchId = matchId;
        this.userId = userId;
        this.userName = userName;
        this.text = text;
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

    public String getUserName() {
        return userName;
    }

    public String getText() {
        return text;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}