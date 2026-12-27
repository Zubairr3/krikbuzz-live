package com.krikbuzz.live.chat.service;

import com.krikbuzz.live.chat.repository.ChatMessageRepository;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Persistent rolling-window limiter. Accepted chat rows are the source of truth, so refreshes,
 * reconnects and application restarts cannot reset a fan's accepted-message count.
 */
@Component
public class JpaChatRateLimiter implements ChatRateLimiter {

    private final ChatMessageRepository messages;
    private final int maxMessages;
    private final Duration window;

    public JpaChatRateLimiter(ChatMessageRepository messages,
                              @Value("${app.chat.rate-limit.max-messages:5}") int maxMessages,
                              @Value("${app.chat.rate-limit.window-seconds:10}") long windowSeconds) {
        this.messages = messages;
        this.maxMessages = maxMessages;
        this.window = Duration.ofSeconds(windowSeconds);
    }

    @Override
    public synchronized boolean tryAcquire(long userId) {
        Instant cutoff = Instant.now().minus(window);
        return messages.countByUserIdAndCreatedAtGreaterThan(userId, cutoff) < maxMessages;
    }
}
