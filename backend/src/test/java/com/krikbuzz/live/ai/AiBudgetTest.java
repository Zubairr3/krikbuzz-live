package com.krikbuzz.live.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class AiBudgetTest {

    private final AtomicLong now = new AtomicLong(1_000_000);

    private AiBudget budget(int perMinute) {
        return new AiBudget(perMinute, 3, Duration.ofSeconds(60), now::get);
    }

    @Test
    void allowsUpToTheLimitThenRefuses() {
        AiBudget b = budget(3);
        assertThat(b.tryAcquire()).isTrue();
        assertThat(b.tryAcquire()).isTrue();
        assertThat(b.tryAcquire()).isTrue();
        assertThat(b.tryAcquire()).isFalse();
    }

    @Test
    void budgetRefillsAsTheMinuteRollsOn() {
        AiBudget b = budget(1);
        assertThat(b.tryAcquire()).isTrue();
        assertThat(b.tryAcquire()).isFalse();
        now.addAndGet(60_001);
        assertThat(b.tryAcquire()).isTrue();
    }

    @Test
    void threeFailuresInARowPauseCalls() {
        AiBudget b = budget(100);
        b.recordFailure();
        b.recordFailure();
        assertThat(b.isPaused()).isFalse();
        b.recordFailure();
        assertThat(b.isPaused()).isTrue();
        assertThat(b.tryAcquire()).isFalse();
        now.addAndGet(60_001);
        assertThat(b.isPaused()).isFalse();
        assertThat(b.tryAcquire()).isTrue();
    }

    @Test
    void aSuccessResetsTheFailureCount() {
        AiBudget b = budget(100);
        b.recordFailure();
        b.recordFailure();
        b.recordSuccess();
        b.recordFailure();
        b.recordFailure();
        assertThat(b.isPaused()).isFalse();
    }
}