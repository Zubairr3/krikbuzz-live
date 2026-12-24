package com.krikbuzz.live.prediction.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.prediction.entity.Bucket;
import com.krikbuzz.live.prediction.entity.Prediction;
import com.krikbuzz.live.prediction.service.PredictionRules.Pos;
import com.krikbuzz.live.prediction.service.PredictionRules.State;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

/** The prediction rules on their own: no Spring, no database. A 5-over innings is used throughout. */
class PredictionRulesTest {

    private static final int MAX = 5;

    private static State at(int round, int innings, int over, boolean finished) {
        return new State(new Pos(round, innings, over), finished);
    }

    // ---- buckets and points ----

    @Test
    void runsFallIntoTheRightBucket() {
        assertThat(Bucket.forRuns(0)).isEqualTo(Bucket.LOW);
        assertThat(Bucket.forRuns(5)).isEqualTo(Bucket.LOW);
        assertThat(Bucket.forRuns(6)).isEqualTo(Bucket.MID);
        assertThat(Bucket.forRuns(10)).isEqualTo(Bucket.MID);
        assertThat(Bucket.forRuns(11)).isEqualTo(Bucket.HIGH);
        assertThat(Bucket.forRuns(36)).isEqualTo(Bucket.HIGH);
        assertThatThrownBy(() -> Bucket.forRuns(-1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void tenForTheRightBucketThreeForTheNextOneZeroOtherwise() {
        for (Bucket b : Bucket.values()) {
            assertThat(b.pointsAgainst(b)).isEqualTo(10);
        }
        assertThat(Bucket.LOW.pointsAgainst(Bucket.MID)).isEqualTo(3);
        assertThat(Bucket.MID.pointsAgainst(Bucket.LOW)).isEqualTo(3);
        assertThat(Bucket.MID.pointsAgainst(Bucket.HIGH)).isEqualTo(3);
        assertThat(Bucket.HIGH.pointsAgainst(Bucket.MID)).isEqualTo(3);
        assertThat(Bucket.LOW.pointsAgainst(Bucket.HIGH)).isEqualTo(0);
        assertThat(Bucket.HIGH.pointsAgainst(Bucket.LOW)).isEqualTo(0);
    }

    @Test
    void bucketsUseTheBriefsLabelsInJson() throws Exception {
        ObjectMapper json = new ObjectMapper();
        assertThat(json.readValue("\"0-5\"", Bucket.class)).isEqualTo(Bucket.LOW);
        assertThat(json.readValue("\"6-10\"", Bucket.class)).isEqualTo(Bucket.MID);
        assertThat(json.readValue("\"11+\"", Bucket.class)).isEqualTo(Bucket.HIGH);
        assertThat(json.writeValueAsString(Bucket.MID)).isEqualTo("\"6-10\"");
        assertThatThrownBy(() -> json.readValue("\"7-9\"", Bucket.class)).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> json.readValue("\"MID\"", Bucket.class)).isInstanceOf(Exception.class);
    }

    @Test
    void settlingSetsPointsAndIsSafeToRepeat() {
        Prediction p = new Prediction("m", 1, 1, 1, 2, Bucket.MID);
        p.settle(8);
        assertThat(p.isScored()).isTrue();
        assertThat(p.getPoints()).isEqualTo(10);
        p.settle(8);
        assertThat(p.getPoints()).isEqualTo(10); // set, not added

        Prediction voided = new Prediction("m", 1, 1, 1, 3, Bucket.MID);
        voided.settle(null);
        assertThat(voided.isScored()).isTrue();
        assertThat(voided.getPoints()).isZero();
        assertThat(voided.getActualRuns()).isNull();
    }

    // ---- when an innings is over ----

    @Test
    void inningsEndsOnOversWicketsOrAChase() {
        assertThat(PredictionRules.inningsFinished(1, 30, 3, 80, Integer.MAX_VALUE, MAX)).isTrue();
        assertThat(PredictionRules.inningsFinished(1, 29, 3, 80, Integer.MAX_VALUE, MAX)).isFalse();
        assertThat(PredictionRules.inningsFinished(1, 12, 10, 40, Integer.MAX_VALUE, MAX)).isTrue();
        assertThat(PredictionRules.inningsFinished(2, 12, 4, 61, 60, MAX)).isTrue();   // passed the target
        assertThat(PredictionRules.inningsFinished(2, 12, 4, 60, 60, MAX)).isFalse();  // level is not a win
        assertThat(PredictionRules.inningsFinished(1, 12, 4, 200, 60, MAX)).isFalse(); // no target in innings 1
    }

    // ---- the next over that can be predicted ----

    @Test
    void beforeAnyBallTheFirstOverIsOpen() {
        assertThat(PredictionRules.nextOpen(State.noBallsYet(), MAX)).isEqualTo(new Pos(1, 1, 0));
    }

    @Test
    void midInningsTheNextOverIsOpen() {
        assertThat(PredictionRules.nextOpen(at(1, 1, 2, false), MAX)).isEqualTo(new Pos(1, 1, 3));
        assertThat(PredictionRules.nextOpen(at(3, 2, 0, false), MAX)).isEqualTo(new Pos(3, 2, 1));
    }

    @Test
    void whenAnInningsIsEndingTheNextInningsOpens() {
        assertThat(PredictionRules.nextOpen(at(1, 1, 4, false), MAX)).isEqualTo(new Pos(1, 2, 0)); // final over
        assertThat(PredictionRules.nextOpen(at(1, 1, 1, true), MAX)).isEqualTo(new Pos(1, 2, 0));  // all out
    }

    @Test
    void whenARoundIsEndingTheNextRoundOpens() {
        assertThat(PredictionRules.nextOpen(at(1, 2, 4, false), MAX)).isEqualTo(new Pos(2, 1, 0)); // final over
        assertThat(PredictionRules.nextOpen(at(1, 2, 2, true), MAX)).isEqualTo(new Pos(2, 1, 0));  // chased down
    }

    // ---- locking ----

    @Test
    void anythingUnstartedIsOpenBeforeTheFirstBall() {
        assertThat(PredictionRules.openRound(State.noBallsYet(), 1, 0, MAX)).hasValue(1);
        assertThat(PredictionRules.openRound(State.noBallsYet(), 2, 4, MAX)).hasValue(1);
    }

    @Test
    void anOverIsLockedAsSoonAsItHasStarted() {
        State s = at(1, 1, 2, false); // over 2 of innings 1 has started
        assertThat(PredictionRules.openRound(s, 1, 0, MAX)).isEmpty(); // past
        assertThat(PredictionRules.openRound(s, 1, 2, MAX)).isEmpty(); // in progress
        assertThat(PredictionRules.openRound(s, 1, 3, MAX)).hasValue(1); // not started
        assertThat(PredictionRules.openRound(s, 1, 4, MAX)).hasValue(1);
    }

    @Test
    void theSecondInningsCanBePredictedWhileTheFirstIsInProgress() {
        State s = at(4, 1, 2, false);
        assertThat(PredictionRules.openRound(s, 2, 0, MAX)).hasValue(4);
    }

    @Test
    void anEarlierInningsIsLockedOnceTheNextHasBegun() {
        State s = at(1, 2, 1, false);
        assertThat(PredictionRules.openRound(s, 1, 3, MAX)).isEmpty();
        assertThat(PredictionRules.openRound(s, 2, 1, MAX)).isEmpty();
        assertThat(PredictionRules.openRound(s, 2, 2, MAX)).hasValue(1);
    }

    @Test
    void oversThatWillNeverBeBowledAreLockedWhenAnInningsEndsEarly() {
        State allOut = at(1, 1, 1, true);
        assertThat(PredictionRules.openRound(allOut, 1, 3, MAX)).isEmpty();
        assertThat(PredictionRules.openRound(allOut, 2, 0, MAX)).hasValue(1);
    }

    @Test
    void whenTheRoundIsEndingOnlyTheNextRoundsFirstInningsIsOpen() {
        State lastOver = at(2, 2, 4, false);
        OptionalInt nextRound = PredictionRules.openRound(lastOver, 1, 0, MAX);
        assertThat(nextRound).hasValue(3);
        assertThat(PredictionRules.openRound(lastOver, 2, 4, MAX)).isEmpty();

        State chased = at(2, 2, 1, true);
        assertThat(PredictionRules.openRound(chased, 1, 2, MAX)).hasValue(3);
        assertThat(PredictionRules.openRound(chased, 2, 2, MAX)).isEmpty();
    }

    @Test
    void whatIsReportedAsNextIsAlwaysOpen() {
        State[] states = {
                State.noBallsYet(), at(1, 1, 0, false), at(1, 1, 3, false), at(1, 1, 4, false), at(1, 1, 2, true),
                at(1, 2, 0, false), at(1, 2, 3, false), at(1, 2, 4, false), at(1, 2, 2, true)};
        for (State s : states) {
            Pos next = PredictionRules.nextOpen(s, MAX);
            assertThat(PredictionRules.openRound(s, next.innings(), next.over(), MAX))
                    .as("state %s, next %s", s, next).hasValue(next.round());
        }
    }

    // ---- when an over counts as finished ----

    @Test
    void anOverIsFinishedOnceTheMatchHasMovedPastIt() {
        Pos latest = new Pos(2, 1, 3);
        assertThat(PredictionRules.isFinished(new Pos(2, 1, 2), latest, false)).isTrue();  // earlier over
        assertThat(PredictionRules.isFinished(new Pos(2, 1, 3), latest, false)).isFalse(); // being bowled
        assertThat(PredictionRules.isFinished(new Pos(2, 1, 3), latest, true)).isTrue();   // its 6th legal ball
        assertThat(PredictionRules.isFinished(new Pos(2, 1, 4), latest, false)).isFalse(); // later over
        assertThat(PredictionRules.isFinished(new Pos(1, 2, 4), latest, false)).isTrue();  // earlier round
        assertThat(PredictionRules.isFinished(new Pos(3, 1, 0), latest, true)).isFalse();  // later round
        assertThat(PredictionRules.isFinished(new Pos(2, 1, 4), new Pos(2, 2, 0), false)).isTrue(); // cut short
    }
}