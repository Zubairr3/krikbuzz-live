package com.krikbuzz.live.prediction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.match.dto.BallInput;
import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.entity.ExtraType;
import com.krikbuzz.live.match.entity.Match;
import com.krikbuzz.live.match.entity.MatchStatus;
import com.krikbuzz.live.match.repository.BallRepository;
import com.krikbuzz.live.match.repository.MatchRepository;
import com.krikbuzz.live.match.service.BallService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Predictions and the leaderboard through the real HTTP API. Each test uses its own 5-over match, and
 * bowls deliveries through BallService so the position in the match is exactly what the test says.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PredictionApiTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    MatchRepository matches;
    @Autowired
    BallService ballService;
    @Autowired
    BallRepository ballRepository;

    private record Fan(String token, String name) {
    }

    // ---- helpers ----

    private String newMatch() {
        String id = "pred-" + UUID.randomUUID();
        matches.save(new Match(id, "Prediction test", "A", "B", MatchStatus.LIVE, 5));
        return id;
    }

    private Fan signup(String name) throws Exception {
        String res = mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "fan-" + UUID.randomUUID() + "@example.com",
                                "password", "password123", "name", name))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return new Fan(json.readTree(res).get("token").asText(), name);
    }

    /** One legal delivery in round 1 with the given runs off the bat. */
    private void bowl(String matchId, int innings, int runs) {
        ballService.append(matchId, new BallInput(innings, "Bat", "Bowl", runs, 0, ExtraType.NONE, false, null));
    }

    /** One complete over: six legal deliveries scoring the given runs. */
    private void bowlOver(String matchId, int innings, int... runs) {
        for (int r : runs) {
            bowl(matchId, innings, r);
        }
    }

    private ResultActions predict(String matchId, Fan fan, int innings, int over, String bucket) throws Exception {
        return predictWithBody(matchId, fan, json.writeValueAsString(
                Map.of("innings", innings, "over", over, "bucket", bucket)));
    }

    private ResultActions predictWithBody(String matchId, Fan fan, String body) throws Exception {
        var request = post("/api/matches/" + matchId + "/predictions")
                .contentType(MediaType.APPLICATION_JSON).content(body);
        if (fan != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, "Bearer " + fan.token());
        }
        return mvc.perform(request);
    }

    // ---- placing predictions ----

    @Test
    void placingAPredictionNeedsALogin() throws Exception {
        String id = newMatch();
        predictWithBody(id, null, "{\"innings\":1,\"over\":0,\"bucket\":\"0-5\"}")
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aFanPredictsAnOverThatHasNotStarted() throws Exception {
        String id = newMatch();
        Fan asha = signup("Asha");
        bowlOver(id, 1, 0, 0, 0); // three balls of over 0 so far

        predict(id, asha, 1, 1, "6-10")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.matchId", is(id)))
                .andExpect(jsonPath("$.round", is(1)))
                .andExpect(jsonPath("$.innings", is(1)))
                .andExpect(jsonPath("$.over", is(1)))
                .andExpect(jsonPath("$.bucket", is("6-10")))
                .andExpect(jsonPath("$.scored", is(false)));
    }

    @Test
    void beforeTheFirstBallAnyOverCanBePredicted() throws Exception {
        String id = newMatch();
        Fan asha = signup("Asha");

        predict(id, asha, 1, 0, "0-5").andExpect(status().isCreated());
        predict(id, asha, 2, 3, "11+").andExpect(status().isCreated());
    }

    @Test
    void anOverIsLockedAsSoonAsItsFirstBallIsBowled() throws Exception {
        String id = newMatch();
        Fan asha = signup("Asha");
        bowl(id, 1, 0); // over 0 has started

        predict(id, asha, 1, 0, "0-5").andExpect(status().isConflict());
        predict(id, asha, 1, 1, "0-5").andExpect(status().isCreated());
    }

    @Test
    void pastOversAreLockedToo() throws Exception {
        String id = newMatch();
        Fan asha = signup("Asha");
        bowlOver(id, 1, 0, 0, 0, 0, 0, 0); // over 0 finished
        bowl(id, 1, 1);                    // over 1 has started

        predict(id, asha, 1, 0, "0-5").andExpect(status().isConflict());
        predict(id, asha, 1, 1, "0-5").andExpect(status().isConflict());
        predict(id, asha, 1, 2, "0-5").andExpect(status().isCreated());
    }

    @Test
    void onlyOnePredictionPerFanPerOver() throws Exception {
        String id = newMatch();
        Fan asha = signup("Asha");
        Fan ravi = signup("Ravi");

        predict(id, asha, 1, 2, "0-5").andExpect(status().isCreated());
        predict(id, asha, 1, 2, "11+").andExpect(status().isConflict());   // even with a different bucket
        predict(id, ravi, 1, 2, "11+").andExpect(status().isCreated());    // another fan may

        mvc.perform(get("/api/matches/" + id + "/predictions/mine")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + asha.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.predictions", hasSize(1)))
                .andExpect(jsonPath("$.predictions[0].bucket", is("0-5"))); // the first one stands
    }

    @Test
    void parallelDuplicateRequestsCreateExactlyOnePrediction() throws Exception {
        String id = newMatch();
        Fan asha = signup("Asha");

        ExecutorService pool = Executors.newFixedThreadPool(10);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                Callable<Integer> call = () -> predict(id, asha, 1, 3, "6-10")
                        .andReturn().getResponse().getStatus();
                results.add(pool.submit(call));
            }
            int created = 0;
            int conflicts = 0;
            for (Future<Integer> result : results) {
                int code = result.get(30, TimeUnit.SECONDS);
                if (code == 201) {
                    created++;
                } else if (code == 409) {
                    conflicts++;
                }
            }
            assertThat(created).isEqualTo(1);
            assertThat(conflicts).isEqualTo(9);
        } finally {
            pool.shutdownNow();
        }

        mvc.perform(get("/api/matches/" + id + "/predictions/mine")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + asha.token()))
                .andExpect(jsonPath("$.predictions", hasSize(1)));
    }

    @Test
    void badInputIsRejected() throws Exception {
        String id = newMatch();
        Fan asha = signup("Asha");

        predict(id, asha, 1, 1, "7-9").andExpect(status().isBadRequest());                        // not a bucket
        predictWithBody(id, asha, "{\"innings\":1,\"over\":1}").andExpect(status().isBadRequest()); // no bucket
        predict(id, asha, 3, 1, "0-5").andExpect(status().isBadRequest());                        // innings 3
        predict(id, asha, 1, 5, "0-5").andExpect(status().isBadRequest());                        // overs are 0 to 4
        predict(id, asha, 1, -1, "0-5").andExpect(status().isBadRequest());
        predict("no-such-match", asha, 1, 1, "0-5").andExpect(status().isNotFound());
    }

    @Test
    void nextOverTellsTheUiWhatCanStillBePredicted() throws Exception {
        String id = newMatch();

        mvc.perform(get("/api/matches/" + id + "/predictions/next")) // public, no login
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.round", is(1)))
                .andExpect(jsonPath("$.innings", is(1)))
                .andExpect(jsonPath("$.over", is(0)));

        bowlOver(id, 1, 0, 0, 0);
        mvc.perform(get("/api/matches/" + id + "/predictions/next"))
                .andExpect(jsonPath("$.innings", is(1)))
                .andExpect(jsonPath("$.over", is(1)));
    }

    @Test
    void myPredictionsNeedALoginAndAreNotShared() throws Exception {
        String id = newMatch();
        Fan asha = signup("Asha");
        Fan ravi = signup("Ravi");
        predict(id, asha, 1, 1, "0-5").andExpect(status().isCreated());

        mvc.perform(get("/api/matches/" + id + "/predictions/mine")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/matches/" + id + "/predictions/mine")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ravi.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.predictions", hasSize(0)));
    }

    // ---- scoring and the leaderboard ----

    @Test
    void tenPointsForTheRightBucketThreeForTheNextOneNothingOtherwise() throws Exception {
        String id = newMatch();
        Fan asha = signup("Asha");
        Fan ravi = signup("Ravi");
        Fan meena = signup("Meena");
        signup("Watcher"); // never predicts, so must not appear

        bowlOver(id, 1, 0, 0, 0, 0, 0, 0); // over 0 done; over 1 is next
        predict(id, asha, 1, 1, "11+").andExpect(status().isCreated());
        predict(id, ravi, 1, 1, "6-10").andExpect(status().isCreated());
        predict(id, meena, 1, 1, "0-5").andExpect(status().isCreated());

        bowlOver(id, 1, 4, 4, 4, 0, 0); // five balls of over 1: not finished yet
        mvc.perform(get("/api/matches/" + id + "/leaderboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.leaderboard", hasSize(3)))
                .andExpect(jsonPath("$.leaderboard[0].points", is(0)))
                .andExpect(jsonPath("$.leaderboard[2].points", is(0)));

        bowl(id, 1, 0); // 6th legal ball: the over made 12 runs, which is "11+"
        for (int i = 0; i < 2; i++) { // reading twice must not change anything
            mvc.perform(get("/api/matches/" + id + "/leaderboard"))
                    .andExpect(jsonPath("$.leaderboard", hasSize(3)))
                    .andExpect(jsonPath("$.leaderboard[0].rank", is(1)))
                    .andExpect(jsonPath("$.leaderboard[0].name", is("Asha")))
                    .andExpect(jsonPath("$.leaderboard[0].points", is(10)))
                    .andExpect(jsonPath("$.leaderboard[0].exact", is(1)))
                    .andExpect(jsonPath("$.leaderboard[1].rank", is(2)))
                    .andExpect(jsonPath("$.leaderboard[1].name", is("Ravi")))
                    .andExpect(jsonPath("$.leaderboard[1].points", is(3)))
                    .andExpect(jsonPath("$.leaderboard[2].rank", is(3)))
                    .andExpect(jsonPath("$.leaderboard[2].name", is("Meena")))
                    .andExpect(jsonPath("$.leaderboard[2].points", is(0)));
        }

        mvc.perform(get("/api/matches/" + id + "/predictions/mine")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + asha.token()))
                .andExpect(jsonPath("$.predictions[0].scored", is(true)))
                .andExpect(jsonPath("$.predictions[0].points", is(10)))
                .andExpect(jsonPath("$.predictions[0].actualRuns", is(12)));
    }

    @Test
    void extrasCountTowardsTheRunsOfTheOver() throws Exception {
        String id = newMatch();
        Fan asha = signup("Asha");
        predict(id, asha, 1, 0, "6-10").andExpect(status().isCreated());

        // A wide is not a legal delivery: it adds a run but does not use up one of the six balls.
        ballService.append(id, new BallInput(1, "Bat", "Bowl", 0, 1, ExtraType.WIDE, false, null));
        bowlOver(id, 1, 1, 1, 1, 1, 1, 1); // 7 runs in total, so "6-10"

        mvc.perform(get("/api/matches/" + id + "/leaderboard"))
                .andExpect(jsonPath("$.leaderboard[0].points", is(10)));
        mvc.perform(get("/api/matches/" + id + "/predictions/mine")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + asha.token()))
                .andExpect(jsonPath("$.predictions[0].actualRuns", is(7)));
    }

    @Test
    void anOverThatNeverHappensIsClosedWithZeroPoints() throws Exception {
        String id = newMatch();
        Fan asha = signup("Asha");
        bowl(id, 1, 0);                                  // innings 1, over 0
        predict(id, asha, 1, 2, "0-5").andExpect(status().isCreated());

        bowl(id, 2, 0); // innings 2 begins: innings 1 over 2 will never be bowled

        mvc.perform(get("/api/matches/" + id + "/predictions/mine")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + asha.token()))
                .andExpect(jsonPath("$.predictions[0].scored", is(true)))
                .andExpect(jsonPath("$.predictions[0].points", is(0)))
                .andExpect(jsonPath("$.predictions[0].actualRuns", is(nullValue())));
    }

    @Test
    void theLeaderboardScoresAnOverThatFinishedWithoutAnyEventBeingHeard() throws Exception {
        String id = newMatch();
        Fan asha = signup("Asha");
        predict(id, asha, 1, 0, "6-10").andExpect(status().isCreated());

        // Store a finished over straight into the database, so no BallAppendedEvent is published.
        // This is what the server looks like after a restart that missed the end of an over.
        for (int i = 1; i <= 6; i++) {
            ballRepository.save(new Ball(id, i, 1, 0, i, "Bat", "Bowl", 1, 0, ExtraType.NONE, false, null));
        }

        mvc.perform(get("/api/matches/" + id + "/leaderboard"))
                .andExpect(jsonPath("$.leaderboard[0].name", is("Asha")))
                .andExpect(jsonPath("$.leaderboard[0].points", is(10)));
    }

    @Test
    void theLeaderboardIsPublicAndEmptyBeforeAnyPrediction() throws Exception {
        String id = newMatch();

        mvc.perform(get("/api/matches/" + id + "/leaderboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.leaderboard", hasSize(0)));
        mvc.perform(get("/api/matches/no-such-match/leaderboard")).andExpect(status().isNotFound());
    }

    @Test
    void fansOnEqualPointsShareARank() throws Exception {
        String id = newMatch();
        Fan asha = signup("Asha");
        Fan ravi = signup("Ravi");
        predict(id, asha, 1, 0, "0-5").andExpect(status().isCreated());
        predict(id, ravi, 1, 0, "0-5").andExpect(status().isCreated());

        bowlOver(id, 1, 0, 1, 0, 1, 0, 1); // 3 runs: both exactly right

        mvc.perform(get("/api/matches/" + id + "/leaderboard"))
                .andExpect(jsonPath("$.leaderboard[0].rank", is(1)))
                .andExpect(jsonPath("$.leaderboard[0].name", is("Asha"))) // ties are ordered by name
                .andExpect(jsonPath("$.leaderboard[1].rank", is(1)))
                .andExpect(jsonPath("$.leaderboard[1].name", is("Ravi")));
    }
}