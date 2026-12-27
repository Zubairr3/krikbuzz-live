package com.krikbuzz.live.match.dto;

import com.krikbuzz.live.match.service.ScoreService.InningsScore;
import java.time.Instant;
import java.util.List;


import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.entity.ExtraType;
import com.krikbuzz.live.match.entity.Match;
import com.krikbuzz.live.match.entity.MatchStatus;
import com.krikbuzz.live.match.service.ScoreService;
import com.krikbuzz.live.simulator.TeamRoster;
public final class MatchDtos {

    private MatchDtos() {
    }

    public record MatchDto(String id, String title, String teamA, String teamB, MatchStatus status, int maxOvers,
                           List<String> teamARoster, List<String> teamBRoster) {
        public static MatchDto from(Match m) {
            return new MatchDto(m.getId(), m.getTitle(), m.getTeamA(), m.getTeamB(), m.getStatus(), m.getMaxOvers(),
                    TeamRoster.forTeam(m.getId(), m.getTeamA(), 1),
                    TeamRoster.forTeam(m.getId(), m.getTeamB(), 2));
        }
    }

    /** The shape of a ball over REST and over the WebSocket: {@code type} is always "ball". */
    public record BallDto(
            String type,
            long seq,
            String matchId,
            int round,
            int innings,
            int over,
            int ballInOver,
            String overLabel,
            String batter,
            String bowler,
            int runs,
            int extras,
            int totalRuns,
            ExtraType extraType,
            boolean legal,
            boolean wicket,
            String wicketType,
            String commentary,
            Instant createdAt) {

        public static BallDto from(Ball b) {
            return new BallDto("ball", b.getSeq(), b.getMatchId(), b.getRoundNo(), b.getInnings(), b.getOver(),
                    b.getBallInOver(), b.getOver() + "." + b.getBallInOver(), b.getBatter(), b.getBowler(),
                    b.getRuns(), b.getExtras(), b.totalRuns(), b.getExtraType(), b.isLegal(), b.isWicket(),
                    b.getWicketType(), b.getCommentary(), b.getCreatedAt());
        }
    }

    public record BallsResponse(List<BallDto> balls) {
    }

    /** {@code round} is the run-through being scored; the scoreboard never mixes rounds. */
    public record ScoreboardResponse(String matchId, MatchStatus status, int round, long lastSeq,
                                     List<InningsScore> innings) {
    }
}
