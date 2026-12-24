package com.krikbuzz.live.prediction.dto;

import com.krikbuzz.live.prediction.entity.Bucket;
import com.krikbuzz.live.prediction.entity.Prediction;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;

public final class PredictionDtos {

    private PredictionDtos() {
    }

    /** {@code over} counts from 0, exactly like the {@code over} field of a ball. */
    public record PlacePredictionRequest(
            @NotNull @Min(1) @Max(2) Integer innings,
            @NotNull @Min(0) Integer over,
            @NotNull Bucket bucket) {
    }

    public record PredictionDto(long id, String matchId, int round, int innings, int over, Bucket bucket,
                                boolean scored, int points, Integer actualRuns, Instant createdAt) {
        public static PredictionDto from(Prediction p) {
            return new PredictionDto(p.getId(), p.getMatchId(), p.getRoundNo(), p.getInnings(), p.getOver(),
                    p.getBucket(), p.isScored(), p.getPoints(), p.getActualRuns(), p.getCreatedAt());
        }
    }

    public record MyPredictionsResponse(List<PredictionDto> predictions) {
    }

    /** The first over that can still be predicted. */
    public record NextOverDto(String matchId, int round, int innings, int over) {
    }

    public record LeaderboardEntry(int rank, long userId, String name, long points, long predictions,
                                   long scored, long exact) {
    }

    public record LeaderboardResponse(String matchId, List<LeaderboardEntry> leaderboard) {
    }
}