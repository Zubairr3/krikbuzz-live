package com.krikbuzz.live;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.match.BallInput;
import com.krikbuzz.live.match.BallService;
import com.krikbuzz.live.match.ExtraType;
import com.krikbuzz.live.match.Match;
import com.krikbuzz.live.match.MatchRepository;
import com.krikbuzz.live.match.MatchStatus;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** Tests the public HTTP contract the organisers' tests rely on. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiContractTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    MatchRepository matches;
    @Autowired
    BallService ballService;

    private String body(Map<String, ?> map) throws Exception {
        return json.writeValueAsString(map);
    }

    private static String uniqueEmail() {
        return "fan-" + UUID.randomUUID() + "@example.com";
    }

    private String signupToken() throws Exception {
        String res = mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", uniqueEmail(), "password", "password123", "name", "Fan"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(res).get("token").asText();
    }

    private String adminToken() throws Exception {
        String res = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", "admin@test.local", "password", "admin-test-password"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(res).get("token").asText();
    }

    // ---- health ----

    @Test
    void healthReturnsOk() throws Exception {
        mvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("ok")));
    }

    // ---- auth ----

    @Test
    void signupReturnsTokenAndFanUser() throws Exception {
        String email = uniqueEmail();
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", email, "password", "password123", "name", "Asha"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token", not(emptyOrNullString())))
                .andExpect(jsonPath("$.user.email", is(email)))
                .andExpect(jsonPath("$.user.name", is("Asha")))
                .andExpect(jsonPath("$.user.role", is("FAN")))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.user.password").doesNotExist());
    }

    @Test
    void signupCannotSelfAssignAdminRole() throws Exception {
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", uniqueEmail(), "password", "password123",
                                "name", "Sneaky", "role", "ADMIN"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.role", is("FAN")));
    }

    @Test
    void duplicateEmailIsRejectedEvenWithDifferentCase() throws Exception {
        String email = uniqueEmail();
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", email, "password", "password123", "name", "A"))))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", email.toUpperCase(), "password", "password123", "name", "B"))))
                .andExpect(status().isConflict());
    }

    @Test
    void signupValidatesInput() throws Exception {
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", "not-an-email", "password", "password123", "name", "A"))))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", uniqueEmail(), "password", "short", "name", "A"))))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", uniqueEmail(), "password", "password123", "name", " "))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void loginWorksAndFailsGenericallyOnBadCredentials() throws Exception {
        String email = uniqueEmail();
        mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .content(body(Map.of("email", email, "password", "password123", "name", "A"))));

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", email, "password", "password123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token", not(emptyOrNullString())))
                .andExpect(jsonPath("$.user.email", is(email)));

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", email, "password", "wrong-password"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error", is("Invalid email or password")));

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", uniqueEmail(), "password", "password123"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error", is("Invalid email or password")));
    }

    @Test
    void seededAdminHasAdminRole() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("email", "admin@test.local", "password", "admin-test-password"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role", is("ADMIN")));
    }

    // ---- roles on the server ----

    @Test
    void simulateRequiresAuthenticationAndAdminRole() throws Exception {
        mvc.perform(post("/api/matches/demo/simulate"))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/matches/demo/simulate").header("Authorization", "Bearer " + signupToken()))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/matches/demo/simulate").header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isNotImplemented()); // passes the role check; simulator is a Day 2 task
    }

    @Test
    void tamperedOrGarbageTokenIsRejected() throws Exception {
        mvc.perform(post("/api/matches/demo/simulate").header("Authorization", "Bearer not.a.token"))
                .andExpect(status().isUnauthorized());

        String token = signupToken();
        String tampered = token.substring(0, token.length() - 2) + "xx";
        mvc.perform(post("/api/matches/demo/simulate").header("Authorization", "Bearer " + tampered))
                .andExpect(status().isUnauthorized());
    }

    // ---- matches and balls ----

    @Test
    void matchesListIsPublicAndContainsTheDemoMatch() throws Exception {
        mvc.perform(get("/api/matches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem("demo")));
    }

    @Test
    void ballsSinceReturnsEveryMissedBallInOrder() throws Exception {
        String id = "t-" + UUID.randomUUID();
        matches.save(new Match(id, "Test match", "A", "B", MatchStatus.LIVE, 5));
        for (int i = 0; i < 5; i++) {
            ballService.append(id, new BallInput(1, "Batter", "Bowler", i % 3, 0, ExtraType.NONE, false, null));
        }

        mvc.perform(get("/api/matches/{id}/balls", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balls", hasSize(5)))
                .andExpect(jsonPath("$.balls[0].type", is("ball")))
                .andExpect(jsonPath("$.balls[0].seq", is(1)));

        mvc.perform(get("/api/matches/{id}/balls", id).param("since", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balls", hasSize(2)))
                .andExpect(jsonPath("$.balls[0].seq", is(4)))
                .andExpect(jsonPath("$.balls[1].seq", is(5)));

        mvc.perform(get("/api/matches/{id}/balls", id).param("since", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balls", hasSize(0)));
    }

    @Test
    void ballsEndpointRejectsUnknownMatchAndBadCursor() throws Exception {
        mvc.perform(get("/api/matches/nope/balls")).andExpect(status().isNotFound());
        mvc.perform(get("/api/matches/demo/balls").param("since", "-1")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/matches/demo/balls").param("since", "abc")).andExpect(status().isBadRequest());
    }

    @Test
    void scoreboardIsCorrectToTheBall() throws Exception {
        String id = "t-" + UUID.randomUUID();
        matches.save(new Match(id, "Test match", "A", "B", MatchStatus.LIVE, 5));
        ballService.append(id, new BallInput(1, "B", "W", 4, 0, ExtraType.NONE, false, null));   // 4, legal
        ballService.append(id, new BallInput(1, "B", "W", 0, 1, ExtraType.WIDE, false, null));   // +1, not legal
        ballService.append(id, new BallInput(1, "B", "W", 0, 0, ExtraType.NONE, true, "bowled")); // wicket, legal

        mvc.perform(get("/api/matches/{id}/scoreboard", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastSeq", is(3)))
                .andExpect(jsonPath("$.innings[0].runs", is(5)))
                .andExpect(jsonPath("$.innings[0].wickets", is(1)))
                .andExpect(jsonPath("$.innings[0].overs", is("0.2")))
                .andExpect(jsonPath("$.innings[0].runRate", is(15.0)));
    }

    @Test
    void errorsAreJsonWithAnErrorField() throws Exception {
        mvc.perform(get("/api/matches/nope/balls"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error", is("Match not found")));
    }
}
