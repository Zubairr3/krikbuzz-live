package com.krikbuzz.live.ai;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.LongSupplier;

/**
 * Keeps AI usage inside a free tier and stops hammering a provider that is down.
 *
 * <ul>
 *   <li>Budget: at most {@code maxCallsPerMinute} calls in any rolling minute.</li>
 *   <li>Circuit breaker: after {@code failureThreshold} failures in a row, no calls for {@code pause}.</li>
 * </ul>
 * Thread-safe. The clock is injectable so tests do not need to sleep.
 */
public class AiBudget {

    private final int maxCallsPerMinute;
    private final int failureThreshold;
    private final long pauseMillis;
    private final LongSupplier clockMillis;

    private final Deque<Long> calls = new ArrayDeque<>();
    private int consecutiveFailures;
    private long pausedUntil;

    public AiBudget(int maxCallsPerMinute, int failureThreshold, Duration pause, LongSupplier clockMillis) {
        this.maxCallsPerMinute = maxCallsPerMinute;
        this.failureThreshold = failureThreshold;
        this.pauseMillis = pause.toMillis();
        this.clockMillis = clockMillis;
    }

    public AiBudget(int maxCallsPerMinute) {
        this(maxCallsPerMinute, 3, Duration.ofSeconds(60), System::currentTimeMillis);
    }

    /** Asks permission for one call. True means go ahead (and the call is counted). */
    public synchronized boolean tryAcquire() {
        long now = clockMillis.getAsLong();
        if (now < pausedUntil) {
            return false;
        }
        while (!calls.isEmpty() && now - calls.peekFirst() >= 60_000) {
            calls.pollFirst();
        }
        if (calls.size() >= maxCallsPerMinute) {
            return false;
        }
        calls.addLast(now);
        return true;
    }

    public synchronized void recordSuccess() {
        consecutiveFailures = 0;
    }

    public synchronized void recordFailure() {
        consecutiveFailures++;
        if (consecutiveFailures >= failureThreshold) {
            pausedUntil = clockMillis.getAsLong() + pauseMillis;
            consecutiveFailures = 0;
        }
    }

    /** True while the circuit breaker is holding calls back. */
    public synchronized boolean isPaused() {
        return clockMillis.getAsLong() < pausedUntil;
    }
}