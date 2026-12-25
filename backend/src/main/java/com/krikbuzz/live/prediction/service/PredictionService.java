package com.krikbuzz.live.prediction.service;

import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.entity.Match;
import com.krikbuzz.live.match.service.BallService;
import com.krikbuzz.live.match.service.MatchService;
import com.krikbuzz.live.match.service.ScoreService;
import com.krikbuzz.live.match.service.ScoreService.InningsScore;
import com.krikbuzz.live.prediction.dto.PredictionDtos.LeaderboardEntry;
import com.krikbuzz.live.prediction.dto.PredictionDtos.LeaderboardResponse;
import com.krikbuzz.live.prediction.dto.PredictionDtos.MyPredictionsResponse;
import com.krikbuzz.live.prediction.dto.PredictionDtos.NextOverDto;
import com.krikbuzz.live.prediction.dto.PredictionDtos.PredictionDto;
import com.krikbuzz.live.prediction.entity.Bucket;
import com.krikbuzz.live.prediction.entity.Prediction;
import com.krikbuzz.live.prediction.repository.PredictionRepository;
import com.krikbuzz.live.prediction.repository.PredictionRepository.LeaderRow;
import com.krikbuzz.live.prediction.service.PredictionRules.Pos;
import com.krikbuzz.live.prediction.service.PredictionRules.State;
import com.krikbuzz.live.security.AuthUser;
import com.krikbuzz.live.user.entity.User;
import com.krikbuzz.live.user.repository.UserRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Placing predictions and reading the leaderboard. The rules themselves live in {@link PredictionRules}. */
@Service
public class PredictionService {

    private static final Logger log = LoggerFactory.getLogger(PredictionService.class);
    private static final int LIST_LIMIT = 100;

    private final MatchService matchService;
    private final BallService ballService;
    private final ScoreService scoreService;
    private final PredictionRepository predictions;
    private final PredictionScoringService scoring;
    private final UserRepository users;

    public PredictionService(MatchService matchService, BallService ballService, ScoreService scoreService,
                             PredictionRepository predictions, PredictionScoringService scoring,
                             UserRepository users) {
        this.matchService = matchService;
        this.ballService = ballService;
        this.scoreService = scoreService;
        this.predictions = predictions;
        this.scoring = scoring;
        this.users = users;
    }

    public PredictionDto place(String matchId, AuthUser fan, int innings, int over, Bucket bucket) {
        Match match = matchService.require(matchId);
        int maxOvers = match.getMaxOvers();
        if (over < 0 || over >= maxOvers) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "over must be between 0 and " + (maxOvers - 1));
        }

        int round = openRound(matchId, maxOvers, innings, over)
                .orElseThrow(PredictionService::locked);
        if (predictions.existsByMatchIdAndUserIdAndRoundNoAndInningsAndOver(
                matchId, fan.id(), round, innings, over)) {
            throw alreadyPredicted();
        }

        Prediction saved;
        try {
            saved = predictions.save(new Prediction(matchId, fan.id(), round, innings, over, bucket));
        } catch (DataIntegrityViolationException e) {
            throw alreadyPredicted(); // a parallel request got there first; the unique constraint caught it
        }

        // A ball may have started this over between the check above and the save. Look again, and if
        // the over is now locked, take the prediction back so nobody can predict a started over.
        OptionalInt recheck = openRound(matchId, maxOvers, innings, over);
        if (recheck.isEmpty() || recheck.getAsInt() != round) {
            predictions.delete(saved);
            throw locked();
        }
        return PredictionDto.from(saved);
    }

    /** The first over that can still be predicted. */
    public NextOverDto next(String matchId) {
        Match match = matchService.require(matchId);
        Pos next = PredictionRules.nextOpen(state(matchId, match.getMaxOvers()), match.getMaxOvers());
        return new NextOverDto(matchId, next.round(), next.innings(), next.over());
    }

    public MyPredictionsResponse mine(String matchId, AuthUser fan) {
        matchService.require(matchId);
        List<PredictionDto> list = predictions
                .findByMatchIdAndUserIdOrderByCreatedAtDesc(matchId, fan.id(), Limit.of(LIST_LIMIT))
                .stream().map(PredictionDto::from).toList();
        return new MyPredictionsResponse(list);
    }

    public LeaderboardResponse leaderboard(String matchId) {
        matchService.require(matchId);
        try {
            scoring.settleCatchUp(matchId); // score any over that finished without us hearing about it
        } catch (Exception e) {
            log.warn("Leaderboard catch-up failed for match {}: {}", matchId, e.toString());
        }

        List<LeaderRow> rows = predictions.leaderboard(matchId, Bucket.POINTS_EXACT);
        Map<Long, String> names = new HashMap<>();
        for (User u : users.findAllById(rows.stream().map(LeaderRow::getUserId).toList())) {
            names.put(u.getId(), u.getName());
        }

        Comparator<LeaderRow> order = Comparator
                .comparing(LeaderRow::getPoints, Comparator.reverseOrder())
                .thenComparing(LeaderRow::getExact, Comparator.reverseOrder())
                .thenComparing(row -> names.getOrDefault(row.getUserId(), "").toLowerCase())
                .thenComparing(LeaderRow::getUserId);
        List<LeaderRow> sorted = rows.stream().sorted(order).limit(LIST_LIMIT).toList();

        List<LeaderboardEntry> entries = new ArrayList<>();
        LeaderRow previous = null;
        int rank = 0;
        for (int i = 0; i < sorted.size(); i++) {
            LeaderRow row = sorted.get(i);
            boolean tied = previous != null
                    && previous.getPoints().equals(row.getPoints())
                    && previous.getExact().equals(row.getExact());
            if (!tied) {
                rank = i + 1; // fans on equal points and exact hits share a rank
            }
            entries.add(new LeaderboardEntry(rank, row.getUserId(),
                    names.getOrDefault(row.getUserId(), "Fan"), row.getPoints(), row.getPredictions(),
                    row.getScored(), row.getExact()));
            previous = row;
        }
        return new LeaderboardResponse(matchId, entries);
    }

    private OptionalInt openRound(String matchId, int maxOvers, int innings, int over) {
        return PredictionRules.openRound(state(matchId, maxOvers), innings, over, maxOvers);
    }

    /** Where the match stands, worked out from the stored balls of the current round. */
    private State state(String matchId, int maxOvers) {
        Optional<Ball> latest = ballService.latest(matchId);
        if (latest.isEmpty()) {
            return State.noBallsYet();
        }
        Ball last = latest.get();
        List<InningsScore> scores = scoreService.compute(ballService.inRound(matchId, last.getRoundNo()));
        InningsScore current = scores.stream()
                .filter(s -> s.innings() == last.getInnings()).findFirst().orElseThrow();
        int firstInningsRuns = scores.stream()
                .filter(s -> s.innings() == 1).mapToInt(InningsScore::runs).findFirst()
                .orElse(Integer.MAX_VALUE);
        boolean finished = PredictionRules.inningsFinished(last.getInnings(), current.legalBalls(),
                current.wickets(), current.runs(), firstInningsRuns, maxOvers);
        return new State(new Pos(last.getRoundNo(), last.getInnings(), last.getOver()), finished);
    }

    private static ResponseStatusException locked() {
        return new ResponseStatusException(HttpStatus.CONFLICT,
                "Predictions for this over are closed: it has already started");
    }

    private static ResponseStatusException alreadyPredicted() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "You have already predicted this over");
    }
}