package com.krikbuzz.live.match;

import static org.assertj.core.api.Assertions.assertThat;

import com.krikbuzz.live.match.service.ScoreService.InningsScore;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;


import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.entity.ExtraType;
import com.krikbuzz.live.match.service.ScoreService;
class ScoreServiceTest {

    private final ScoreService service = new ScoreService();

    private static Ball ball(long seq, int innings, int runs, int extras, ExtraType type, boolean wicket) {
        return new Ball("m", seq, innings, 0, 0, "bat", "bowl", runs, extras, type, wicket, wicket ? "bowled" : null);
    }

    @Test
    void wideAndNoBallAddRunsButAreNotLegalDeliveries() {
        List<Ball> balls = List.of(
                ball(1, 1, 4, 0, ExtraType.NONE, false),     // 4 runs, legal
                ball(2, 1, 0, 1, ExtraType.WIDE, false),     // +1, not legal
                ball(3, 1, 2, 1, ExtraType.NO_BALL, false),  // 2 off the bat + 1, not legal
                ball(4, 1, 0, 2, ExtraType.BYE, false),      // +2, legal
                ball(5, 1, 0, 0, ExtraType.NONE, true));     // wicket, legal

        InningsScore s = service.compute(balls).get(0);

        assertThat(s.runs()).isEqualTo(10);
        assertThat(s.wickets()).isEqualTo(1);
        assertThat(s.legalBalls()).isEqualTo(3);
        assertThat(s.overs()).isEqualTo("0.3");
        assertThat(s.runRate()).isEqualTo(20.0);
    }

    @Test
    void inningsAreScoredSeparately() {
        List<Ball> balls = new ArrayList<>();
        balls.add(ball(1, 1, 6, 0, ExtraType.NONE, false));
        for (int i = 0; i < 6; i++) {
            balls.add(ball(2 + i, 2, 1, 0, ExtraType.NONE, false));
        }

        List<InningsScore> scores = service.compute(balls);

        assertThat(scores).hasSize(2);
        assertThat(scores.get(0).runs()).isEqualTo(6);
        assertThat(scores.get(1).runs()).isEqualTo(6);
        assertThat(scores.get(1).overs()).isEqualTo("1.0");
        assertThat(scores.get(1).runRate()).isEqualTo(6.0);
    }

    @Test
    void oversLabelUsesBallsNotDecimals() {
        assertThat(ScoreService.oversLabel(0)).isEqualTo("0.0");
        assertThat(ScoreService.oversLabel(5)).isEqualTo("0.5");
        assertThat(ScoreService.oversLabel(6)).isEqualTo("1.0");
        assertThat(ScoreService.oversLabel(21)).isEqualTo("3.3");
    }

    @Test
    void runRateIsRunsPerOverRoundedToTwoDecimals() {
        assertThat(ScoreService.runRate(0, 0)).isEqualTo(0.0);
        assertThat(ScoreService.runRate(7, 4)).isEqualTo(10.5);
        assertThat(ScoreService.runRate(10, 7)).isEqualTo(8.57);
    }

    @Test
    void emptyMatchHasNoInnings() {
        assertThat(service.compute(List.of())).isEmpty();
    }
}
