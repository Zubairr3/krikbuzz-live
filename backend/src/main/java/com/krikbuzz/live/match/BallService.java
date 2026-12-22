package com.krikbuzz.live.match;

import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * The only place balls are created. It assigns the next seq and works out which over a delivery
 * belongs to, so nothing else can get the numbering wrong.
 *
 * <p>The method is synchronized and deliberately NOT {@code @Transactional}: the lock must cover both
 * "read the last seq" and "save the next one", and a transaction opened before the lock could commit
 * after it is released. This is correct for one server instance. With several instances the
 * unique (match_id, seq) constraint would reject a clash, and the writer would need to retry.
 */
@Service
public class BallService {

    private final BallRepository balls;

    public BallService(BallRepository balls) {
        this.balls = balls;
    }

    public synchronized Ball append(String matchId, BallInput input) {
        input.validate();

        long seq = balls.findTopByMatchIdOrderBySeqDesc(matchId)
                .map(last -> last.getSeq() + 1)
                .orElse(1L);

        int over = 0;
        int legalInOver = 0;
        Optional<Ball> previous = balls.findTopByMatchIdAndRoundNoAndInningsOrderBySeqDesc(
                matchId, input.round(), input.innings());
        if (previous.isPresent()) {
            Ball p = previous.get();
            if (p.getBallInOver() >= 6) {
                // The previous delivery completed an over, so this one starts the next.
                over = p.getOver() + 1;
            } else {
                over = p.getOver();
                legalInOver = p.getBallInOver();
            }
        }
        int ballInOver = legalInOver + (input.extraType().isLegalDelivery() ? 1 : 0);

        Ball ball = new Ball(matchId, input.round(), seq, input.innings(), over, ballInOver,
                input.batter().trim(), input.bowler().trim(), input.runs(), input.extras(),
                input.extraType(), input.wicket(), input.wicket() ? input.wicketType().trim() : null);
        return balls.save(ball);
    }

    public List<Ball> after(String matchId, long since) {
        return balls.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(matchId, since);
    }

    public List<Ball> all(String matchId) {
        return balls.findByMatchIdOrderBySeqAsc(matchId);
    }

    /** The most recently stored delivery of the match, if any. */
    public Optional<Ball> latest(String matchId) {
        return balls.findTopByMatchIdOrderBySeqDesc(matchId);
    }

    /** Every ball of one round, oldest first. Used for the scoreboard, which scores one round only. */
    public List<Ball> inRound(String matchId, int round) {
        return balls.findByMatchIdAndRoundNoOrderBySeqAsc(matchId, round);
    }
}