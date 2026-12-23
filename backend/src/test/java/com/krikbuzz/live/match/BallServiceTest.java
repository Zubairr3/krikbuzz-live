package com.krikbuzz.live.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;


import com.krikbuzz.live.match.dto.BallInput;
import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.entity.ExtraType;
import com.krikbuzz.live.match.service.BallService;
@SpringBootTest
@ActiveProfiles("test")
class BallServiceTest {

    @Autowired
    BallService service;

    private static String newMatchId() {
        return "t-" + UUID.randomUUID();
    }

    private static BallInput dot(int innings) {
        return new BallInput(innings, "Batter", "Bowler", 0, 0, ExtraType.NONE, false, null);
    }

    private static BallInput wide(int innings) {
        return new BallInput(innings, "Batter", "Bowler", 0, 1, ExtraType.WIDE, false, null);
    }

    @Test
    void seqStartsAtOneAndIncreasesByOne() {
        String m = newMatchId();
        for (int i = 1; i <= 5; i++) {
            assertThat(service.append(m, dot(1)).getSeq()).isEqualTo(i);
        }
    }

    @Test
    void anOverHasSixLegalBallsAndWidesDoNotCount() {
        String m = newMatchId();
        Ball b1 = service.append(m, dot(1));
        Ball b2 = service.append(m, dot(1));
        Ball w = service.append(m, wide(1));       // mid-over wide
        assertThat(w.getOver()).isZero();
        assertThat(w.getBallInOver()).isEqualTo(2); // unchanged by a wide
        assertThat(w.isLegal()).isFalse();

        for (int i = 0; i < 3; i++) {
            service.append(m, dot(1));
        }
        Ball sixth = service.append(m, dot(1));
        assertThat(sixth.getOver()).isZero();
        assertThat(sixth.getBallInOver()).isEqualTo(6);

        Ball firstOfNextOver = service.append(m, dot(1));
        assertThat(firstOfNextOver.getOver()).isEqualTo(1);
        assertThat(firstOfNextOver.getBallInOver()).isEqualTo(1);
        assertThat(b1.getOver()).isZero();
        assertThat(b2.getBallInOver()).isEqualTo(2);
    }

    @Test
    void aWideBowledAfterTheSixthLegalBallStartsTheNextOver() {
        String m = newMatchId();
        for (int i = 0; i < 6; i++) {
            service.append(m, dot(1));
        }
        Ball w = service.append(m, wide(1));
        assertThat(w.getOver()).isEqualTo(1);
        assertThat(w.getBallInOver()).isZero();

        Ball next = service.append(m, dot(1));
        assertThat(next.getOver()).isEqualTo(1);
        assertThat(next.getBallInOver()).isEqualTo(1);
    }

    @Test
    void secondInningsStartsAtOverZeroButKeepsCountingSeq() {
        String m = newMatchId();
        for (int i = 0; i < 7; i++) {
            service.append(m, dot(1));
        }
        Ball first = service.append(m, dot(2));
        assertThat(first.getSeq()).isEqualTo(8);
        assertThat(first.getOver()).isZero();
        assertThat(first.getBallInOver()).isEqualTo(1);
    }

    @Test
    void afterReturnsOnlyNewerBallsInOrder() {
        String m = newMatchId();
        for (int i = 0; i < 5; i++) {
            service.append(m, dot(1));
        }
        List<Ball> missed = service.after(m, 3);
        assertThat(missed).extracting(Ball::getSeq).containsExactly(4L, 5L);
        assertThat(service.after(m, 5)).isEmpty();
        assertThat(service.after(m, 0)).hasSize(5);
    }

    @Test
    void rejectsImpossibleDeliveries() {
        String m = newMatchId();
        assertThatThrownBy(() -> service.append(m,
                new BallInput(1, "B", "W", 7, 0, ExtraType.NONE, false, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.append(m,
                new BallInput(1, "B", "W", 1, 1, ExtraType.WIDE, false, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.append(m,
                new BallInput(1, "B", "W", 0, 0, ExtraType.NONE, true, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(service.all(m)).isEmpty(); // nothing was stored
    }

    @Test
    void concurrentWritersNeverProduceDuplicateOrMissingSeq() throws Exception {
        String m = newMatchId();
        int threads = 8;
        int perThread = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<Ball>> futures = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            for (int i = 0; i < perThread; i++) {
                Callable<Ball> task = () -> service.append(m, dot(1));
                futures.add(pool.submit(task));
            }
        }
        for (Future<Ball> f : futures) {
            f.get();
        }
        pool.shutdown();

        List<Long> seqs = service.all(m).stream().map(Ball::getSeq).toList();
        assertThat(seqs).hasSize(threads * perThread);
        for (int i = 0; i < seqs.size(); i++) {
            assertThat(seqs.get(i)).isEqualTo(i + 1L);
        }
    }
}
