package com.krikbuzz.live.ask;

import static org.assertj.core.api.Assertions.assertThat;

import com.krikbuzz.live.ask.dto.AskDtos.AskResponse;
import com.krikbuzz.live.ask.service.AnswerComposer;
import com.krikbuzz.live.ask.service.QuestionClassifier.Question;
import com.krikbuzz.live.ask.service.QuestionClassifier.Topic;
import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.entity.ExtraType;
import com.krikbuzz.live.match.service.ScoreService;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class AnswerComposerTest {

    private final AnswerComposer composer = new AnswerComposer(new ScoreService());
    private long seq;

    private Ball ball(int innings, int over, int inOver, String batter, String bowler, int runs, int extras,
                      ExtraType type, boolean wicket, String wicketType) {
        return new Ball("m", 1, ++seq, innings, over, inOver, batter, bowler, runs, extras, type, wicket, wicketType);
    }

    /** Innings 1: Aarav 4, Aarav 6, Rohan 1, wide, Rohan out bowled by Zain (4 legal balls). */
    private List<Ball> sample() {
        List<Ball> b = new ArrayList<>();
        b.add(ball(1, 0, 1, "Aarav Nair", "Zain Qureshi", 4, 0, ExtraType.NONE, false, null));
        b.add(ball(1, 0, 2, "Aarav Nair", "Zain Qureshi", 6, 0, ExtraType.NONE, false, null));
        b.add(ball(1, 0, 3, "Rohan Mehta", "Zain Qureshi", 1, 0, ExtraType.NONE, false, null));
        b.add(ball(1, 0, 3, "Rohan Mehta", "Zain Qureshi", 0, 1, ExtraType.WIDE, false, null));
        b.add(ball(1, 0, 4, "Rohan Mehta", "Zain Qureshi", 0, 0, ExtraType.NONE, true, "bowled"));
        return b;
    }

    private AskResponse ask(Topic t, String player, Integer innings, List<Ball> balls) {
        return composer.compose(new Question(t, player, innings), balls);
    }

    @Test
    void scoreWicketsOversRunRate() {
        List<Ball> b = sample();
        assertThat(ask(Topic.SCORE, null, null, b).answer()).isEqualTo("Innings 1: 12/1 after 0.4 overs.");
        assertThat(ask(Topic.WICKETS, null, null, b).answer()).isEqualTo("Innings 1: 1 wicket down.");
        assertThat(ask(Topic.OVERS, null, null, b).answer()).isEqualTo("Innings 1: 0.4 overs bowled.");
        assertThat(ask(Topic.RUN_RATE, null, null, b).answer()).isEqualTo("Innings 1 run rate is 18.0 runs per over.");
        assertThat(ask(Topic.SCORE, null, null, b).grounded()).isTrue();
    }

    @Test
    void topBatterAndPlayerRuns() {
        List<Ball> b = sample();
        assertThat(ask(Topic.TOP_BATTER, null, null, b).answer())
                .isEqualTo("In innings 1, Aarav Nair leads with 10 runs.");
        assertThat(ask(Topic.PLAYER_RUNS, "Rohan Mehta", null, b).answer())
                .isEqualTo("Rohan Mehta has 1 run off 2 balls.");
    }

    @Test
    void bowlerWicketsIgnoreRunOuts() {
        List<Ball> b = sample();
        b.add(ball(1, 1, 1, "Aarav Nair", "Zain Qureshi", 0, 0, ExtraType.NONE, true, "run out"));
        assertThat(ask(Topic.BOWLER_WICKETS, "Zain Qureshi", null, b).answer())
                .isEqualTo("Zain Qureshi has taken 1 wicket (run-outs not counted).");
    }

    @Test
    void boundariesExtrasAndLastBall() {
        List<Ball> b = sample();
        assertThat(ask(Topic.BOUNDARIES, null, null, b).answer()).isEqualTo("Innings 1: 1 four and 1 six.");
        assertThat(ask(Topic.EXTRAS, null, null, b).answer())
                .isEqualTo("Innings 1: 1 extra run (1 wide, 0 no-balls).");
        assertThat(ask(Topic.LAST_BALL, null, null, b).answer())
                .isEqualTo("Last ball (0.4, innings 1): Zain Qureshi to Rohan Mehta, WICKET, Rohan Mehta out (bowled).");
    }

    @Test
    void leadingNeedsTwoInnings() {
        List<Ball> b = sample();
        AskResponse one = ask(Topic.LEADING, null, null, b);
        assertThat(one.grounded()).isFalse();
        b.add(ball(2, 0, 1, "Dev Kapoor", "Zain Qureshi", 6, 0, ExtraType.NONE, false, null));
        assertThat(ask(Topic.LEADING, null, null, b).answer())
                .isEqualTo("Innings 1 is ahead: 12/1 against 6/0 in innings 2, a gap of 6 runs.");
    }

    @Test
    void anInningsThatHasNotStartedIsSaidSo() {
        assertThat(ask(Topic.SCORE, null, 2, sample()).answer()).isEqualTo("Innings 2 hasn't started yet.");
    }

    @Test
    void noBallsYet() {
        AskResponse r = ask(Topic.SCORE, null, null, List.of());
        assertThat(r.answer()).isEqualTo("No balls have been bowled yet in this match.");
        assertThat(r.grounded()).isTrue();
    }

    @Test
    void refusalsAreNotGrounded() {
        for (Topic t : new Topic[] {Topic.FUTURE, Topic.UNKNOWN_PLAYER, Topic.UNSUPPORTED}) {
            AskResponse r = ask(t, null, null, sample());
            assertThat(r.grounded()).as(t.name()).isFalse();
            assertThat(r.answer()).doesNotContainPattern("\\d");
        }
    }
}