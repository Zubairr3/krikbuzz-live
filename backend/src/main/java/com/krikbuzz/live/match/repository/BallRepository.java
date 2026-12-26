package com.krikbuzz.live.match.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;


import com.krikbuzz.live.match.entity.Ball;
public interface BallRepository extends JpaRepository<Ball, Long> {

    /** Every ball after the given seq, oldest first. Used for REST catch-up and WebSocket replay. */
    List<Ball> findByMatchIdAndSeqGreaterThanOrderBySeqAsc(String matchId, long seq);

    /** At most {@code limit} balls after the given seq, oldest first. Used to replay in bounded pages. */
    List<Ball> findByMatchIdAndSeqGreaterThanOrderBySeqAsc(String matchId, long seq, Limit limit);

    List<Ball> findByMatchIdOrderBySeqAsc(String matchId);

    Optional<Ball> findTopByMatchIdOrderBySeqDesc(String matchId);

    Optional<Ball> findTopByMatchIdAndInningsOrderBySeqDesc(String matchId, int innings);

    /** The most recent delivery of one innings within one round. */
    Optional<Ball> findTopByMatchIdAndRoundNoAndInningsOrderBySeqDesc(String matchId, int roundNo, int innings);

    /** Every delivery of one over (wides and no-balls included), oldest first. Used to score predictions. */
    List<Ball> findByMatchIdAndRoundNoAndInningsAndOverOrderBySeqAsc(String matchId, int roundNo, int innings, int over);

    /** Every ball of one round, oldest first. */
    List<Ball> findByMatchIdAndRoundNoOrderBySeqAsc(String matchId, int roundNo);

    /** One ball by its match and seq. */
    Optional<Ball> findByMatchIdAndSeq(String matchId, long seq);

    /**
     * Stores commentary only if the ball has none yet. Returns 1 if this call stored it, 0 if another
     * writer got there first, so a line is saved (and broadcast) exactly once.
     */
    @Modifying
    @Transactional
    @Query("update Ball b set b.commentary = :text where b.matchId = :matchId and b.seq = :seq and b.commentary is null")
    int setCommentaryIfAbsent(@Param("matchId") String matchId, @Param("seq") long seq, @Param("text") String text);
}