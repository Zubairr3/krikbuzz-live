package com.krikbuzz.live.chat.service;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Sliding-window limit: at most {@code maxMessages} per fan in any {@code window}. (Default: 5 in 10 s.)
 *
 * <p>Each fan has a list of the times of their recent accepted messages. A new message is allowed if
 * fewer than {@code maxMessages} of those are still inside the window. Refused attempts are not
 * recorded, so a fan who keeps hammering the button is allowed again exactly one window after their
 * oldest counted message, not later.
 *
 * <p>All work for one fan happens inside {@link ConcurrentHashMap#compute}, which runs one call at a
 * time per key: two parallel requests from the same fan can never both take the last free slot.
 */
@Component
public class InMemoryChatRateLimiter implements ChatRateLimiter {

    /** Every this many calls, fans who have gone quiet are forgotten so the map cannot grow forever. */
    private static final int SWEEP_EVERY = 1000;

    private final int maxMessages;
    private final long windowNanos;
    private final LongSupplier nanoClock;
    private final ConcurrentMap<Long, ArrayDeque<Long>> recent = new ConcurrentHashMap<>();
    private final AtomicInteger calls = new AtomicInteger();

    @Autowired
    public InMemoryChatRateLimiter(@Value("${app.chat.rate-limit.max-messages:5}") int maxMessages,
                                   @Value("${app.chat.rate-limit.window-seconds:10}") long windowSeconds) {
        this(maxMessages, Duration.ofSeconds(windowSeconds), System::nanoTime);
    }

    /** For tests: a clock they control. */
    InMemoryChatRateLimiter(int maxMessages, Duration window, LongSupplier nanoClock) {
        this.maxMessages = maxMessages;
        this.windowNanos = window.toNanos();
        this.nanoClock = nanoClock;
    }

    @Override
    public boolean tryAcquire(long userId) {
        long now = nanoClock.getAsLong();
        boolean[] allowed = new boolean[1];
        recent.compute(userId, (id, times) -> {
            ArrayDeque<Long> window = times != null ? times : new ArrayDeque<>();
            evictExpired(window, now);
            allowed[0] = window.size() < maxMessages;
            if (allowed[0]) {
                window.addLast(now);
            }
            return window.isEmpty() ? null : window;
        });
        if (calls.incrementAndGet() % SWEEP_EVERY == 0) {
            sweep(now);
        }
        return allowed[0];
    }

    private void evictExpired(ArrayDeque<Long> window, long now) {
        while (!window.isEmpty() && now - window.peekFirst() >= windowNanos) {
            window.pollFirst();
        }
    }

    private void sweep(long now) {
        for (Long userId : recent.keySet()) {
            recent.computeIfPresent(userId, (id, window) -> {
                evictExpired(window, now);
                return window.isEmpty() ? null : window;
            });
        }
    }

    /** How many fans are currently being tracked (for tests). */
    int tracked() {
        return recent.size();
    }
}