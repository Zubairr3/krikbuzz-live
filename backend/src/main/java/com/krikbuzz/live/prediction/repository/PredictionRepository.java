package com.krikbuzz.live.prediction.repository;

import com.krikbuzz.live.prediction.entity.Prediction;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PredictionRepository extends JpaRepository<Prediction, Long> {

    boolean existsByMatchIdAndUserIdAndRoundNoAndInningsAndOver(
            String matchId, long userId, int roundNo, int innings, int over);

    /** Predictions whose over has not been scored yet. */
    List<Prediction> findByMatchIdAndScoredFalse(String matchId);

    List<Prediction> findByMatchIdAndUserIdOrderByCreatedAtDesc(String matchId, long userId, Limit limit);

    /** One row per fan who has predicted in this match, with their totals. Unscored predictions count as 0 points. */
    @Query("""
            select p.userId as userId,
                   sum(case when p.scored = true then p.points else 0 end) as points,
                   count(p) as predictions,
                   sum(case when p.scored = true then 1 else 0 end) as scored,
                   sum(case when p.scored = true and p.points = :exactPoints then 1 else 0 end) as exact
            from Prediction p
            where p.matchId = :matchId
            group by p.userId
            """)
    List<LeaderRow> leaderboard(@Param("matchId") String matchId, @Param("exactPoints") int exactPoints);

    interface LeaderRow {
        Long getUserId();

        Long getPoints();

        Long getPredictions();

        Long getScored();

        Long getExact();
    }
}