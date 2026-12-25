package com.krikbuzz.live.chat.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** The 5-messages-per-10-seconds rule on its own, with a clock the test controls. */
class ChatRateLimiterTest {

    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);

    private long now = 0;

    private InMemoryChatRateLimiter limiter() {
        return new InMemoryChatRateLimiter(5, Duration.ofSeconds(10), () -> now);
    }

    @Test
    void fiveMessagesAreAllowedAndTheSixthIsRefused() {
        InMemoryChatRateLimiter limiter = limiter();
        for (int i = 0; i < 5; i++) {
            assertThat(limiter.tryAcquire(1)).as("message %d", i + 1).isTrue();
        }
        assertThat(limiter.tryAcquire(1)).isFalse();
    }

    @Test
    void theWindowSlidesSoOldMessagesStopCounting() {
        InMemoryChatRateLimiter limiter = limiter();
        for (int i = 0; i < 5; i++) { // at 0, 1, 2, 3, 4 seconds
            assertThat(limiter.tryAcquire(1)).isTrue();
            now += SECOND;
        }
        now = 9 * SECOND;
        assertThat(limiter.tryAcquire(1)).as("9 s: the first message is still inside the window").isFalse();

        now = 10 * SECOND;
        assertThat(limiter.tryAcquire(1)).as("10 s: the first message has just left the window").isTrue();
        assertThat(limiter.tryAcquire(1)).as("but only one slot opened").isFalse();

        now = 11 * SECOND;
        assertThat(limiter.tryAcquire(1)).as("11 s: the second message has left too").isTrue();
    }

    @Test
    void refusedAttemptsAreNotCountedSoSpammingDoesNotExtendTheWait() {
        InMemoryChatRateLimiter limiter = limiter();
        for (int i = 0; i < 5; i++) {
            assertThat(limiter.tryAcquire(1)).isTrue();
        }
        now = 5 * SECOND;
        for (int i = 0; i < 100; i++) {
            assertThat(limiter.tryAcquire(1)).isFalse();
        }
        now = 10 * SECOND; // ten seconds after the five accepted messages, not after the spam
        assertThat(limiter.tryAcquire(1)).isTrue();
    }

    @Test
    void everyFanHasTheirOwnLimit() {
        InMemoryChatRateLimiter limiter = limiter();
        for (int i = 0; i < 5; i++) {
            assertThat(limiter.tryAcquire(1)).isTrue();
        }
        assertThat(limiter.tryAcquire(1)).isFalse();
        assertThat(limiter.tryAcquire(2)).isTrue();
    }

    @Test
    void parallelRequestsFromOneFanNeverGetMoreThanFiveThrough() throws Exception {
        InMemoryChatRateLimiter limiter = new InMemoryChatRateLimiter(5, Duration.ofMinutes(10), System::nanoTime);
        ExecutorService pool = Executors.newFixedThreadPool(16);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < 100; i++) {
                Callable<Boolean> attempt = () -> limiter.tryAcquire(7);
                results.add(pool.submit(attempt));
            }
            int allowed = 0;
            for (Future<Boolean> result : results) {
                if (result.get(10, TimeUnit.SECONDS)) {
                    allowed++;
                }
            }
            assertThat(allowed).isEqualTo(5);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void fansWhoWentQuietAreForgotten() {
        InMemoryChatRateLimiter limiter = limiter();
        for (long fan = 1; fan <= 999; fan++) {
            limiter.tryAcquire(fan);
        }
        assertThat(limiter.tracked()).isEqualTo(999);

        now = 11 * SECOND;
        limiter.tryAcquire(5000); // the 1000th call triggers the clean-up
        assertThat(limiter.tracked()).isEqualTo(1);
    }
}