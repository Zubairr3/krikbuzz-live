package com.krikbuzz.live.match;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BallRepository extends JpaRepository<Ball, Long> {

    /** Every ball after the given seq, oldest first. Used for REST catch-up and WebSocket replay. */
    List<Ball> findByMatchIdAndSeqGreaterThanOrderBySeqAsc(String matchId, long seq);

    List<Ball> findByMatchIdOrderBySeqAsc(String matchId);

    Optional<Ball> findTopByMatchIdOrderBySeqDesc(String matchId);

    Optional<Ball> findTopByMatchIdAndInningsOrderBySeqDesc(String matchId, int innings);
}
