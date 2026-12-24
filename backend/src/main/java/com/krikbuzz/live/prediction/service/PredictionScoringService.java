package com.krikbuzz.live.prediction.service;

import com.krikbuzz.live.match.dto.MatchDtos.BallDto;
import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.event.BallAppendedEvent;
import com.krikbuzz.live.match.service.BallService;
import com.krikbuzz.live.prediction.entity.Prediction;
import com.krikbuzz.live.prediction.repository.PredictionRepository;
import com.krikbuzz.live.prediction.service.PredictionRules.Pos;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Scores predictions once their over has finished.
 *
 * <p>It runs in two ways. Normally it reacts to the ball that finishes an over. As a safety net the
 * leaderboard also calls {@link #settleCatchUp}, so an over that finished while the server was down or
 * restarting is still scored. Scoring is idempotent: it sets a prediction's points rather than adding
 * to them, and only touches predictions that are not scored yet, so running it twice is harmless.
 */
@Service
public class PredictionScoringService {

    private static final Logger log = LoggerFactory.getLogger(PredictionScoringService.class);

    private final PredictionRepository predictions;
    private final BallService ballService;

    public PredictionScoringService(PredictionRepository predictions, BallService ballService) {
        this.predictions = predictions;
        this.ballService = ballService;
    }

    /**
     * Runs on the thread that stored the ball, so it must be quick and must never throw. An over can
     * only newly finish on its 6th legal ball, or when the next innings or round begins (over 0), so
     * any other ball is ignored without touching the database.
     */
    @EventListener
    public void onBallAppended(BallAppendedEvent event) {
        BallDto ball = event.ball();
        boolean overComplete = ball.legal() && ball.ballInOver() == 6;
        if (!overComplete && ball.over() != 0) {
            return;
        }
        try {
            settle(ball.matchId(), new Pos(ball.round(), ball.innings(), ball.over()), overComplete);
        } catch (Exception e) {
            log.warn("Could not score predictions for match {}: {}", ball.matchId(), e.toString());
        }
    }

    /** Scores anything that should already have been scored, judging by the latest ball. */
    public int settleCatchUp(String matchId) {
        return ballService.latest(matchId)
                .map(last -> settle(matchId, new Pos(last.getRoundNo(), last.getInnings(), last.getOver()),
                        last.isLegal() && last.getBallInOver() == 6))
                .orElse(0);
    }

    private int settle(String matchId, Pos latest, boolean latestOverComplete) {
        List<Prediction> open = predictions.findByMatchIdAndScoredFalse(matchId);
        if (open.isEmpty()) {
            return 0;
        }
        Map<Pos, Integer> runsByOver = new HashMap<>();
        List<Prediction> settled = new ArrayList<>();
        for (Prediction p : open) {
            Pos at = new Pos(p.getRoundNo(), p.getInnings(), p.getOver());
            if (!PredictionRules.isFinished(at, latest, latestOverComplete)) {
                continue;
            }
            if (!runsByOver.containsKey(at)) {
                runsByOver.put(at, runsInOver(matchId, at));
            }
            p.settle(runsByOver.get(at));
            settled.add(p);
        }
        predictions.saveAll(settled);
        return settled.size();
    }

    /** Bat runs plus all extras in the over, or null if the over was never bowled. */
    private Integer runsInOver(String matchId, Pos at) {
        List<Ball> balls = ballService.inOver(matchId, at.round(), at.innings(), at.over());
        if (balls.isEmpty()) {
            return null;
        }
        return balls.stream().mapToInt(Ball::totalRuns).sum();
    }
}