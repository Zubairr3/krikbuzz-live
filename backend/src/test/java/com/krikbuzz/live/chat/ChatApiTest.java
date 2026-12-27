package com.krikbuzz.live.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.chat.repository.ChatMessageRepository;
import com.krikbuzz.live.chat.service.ModerationService;
import com.krikbuzz.live.match.entity.Match;
import com.krikbuzz.live.match.entity.MatchStatus;
import com.krikbuzz.live.match.repository.MatchRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
 * Fan chat through the real HTTP API. Every test signs up its own fans (the rate limit is per fan) and
 * uses its own match, so tests never interfere with each other.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ChatApiTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    MatchRepository matches;
    @Autowired
    ChatMessageRepository chatMessages;

    private record Fan(String token, String name) {
    }

    // ---- helpers ----

    private String newMatch() {
        String id = "chat-" + UUID.randomUUID();
        matches.save(new Match(id, "Chat test", "A", "B", MatchStatus.LIVE, 5));
        return id;
    }

    private Fan signup(String name) throws Exception {
        String res = mvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", "chat-" + UUID.randomUUID() + "@example.com",
                                "password", "password123", "name", name))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return new Fan(json.readTree(res).get("token").asText(), name);
    }

    private ResultActions send(String matchId, Fan fan, String text) throws Exception {
        return sendRaw(matchId, fan, json.writeValueAsString(Map.of("text", text)));
    }

    private ResultActions sendRaw(String matchId, Fan fan, String body) throws Exception {
        var request = post("/api/matches/" + matchId + "/chat")
                .contentType(MediaType.APPLICATION_JSON).content(body);
        if (fan != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, "Bearer " + fan.token());
        }
        return mvc.perform(request);
    }

    /** Sends a message that must be accepted and returns its id. */
    private long sendOk(String matchId, Fan fan, String text) throws Exception {
        String body = send(matchId, fan, text).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asLong();
    }

    private JsonNode history(String matchId, String query) throws Exception {
        String body = mvc.perform(get("/api/matches/" + matchId + "/chat" + query))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    private static List<String> texts(JsonNode history) {
        List<String> texts = new ArrayList<>();
        history.get("messages").forEach(m -> texts.add(m.get("text").asText()));
        return texts;
    }

    // ---- sending ----

    @Test
    void sendingNeedsALogin() throws Exception {
        String id = newMatch();
        send(id, null, "hello").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error", is("Authentication required")));
        assertThat(chatMessages.countByMatchId(id)).isZero();
    }

    @Test
    void aFanCanSendAndTheStoredMessageComesBack() throws Exception {
        String id = newMatch();
        Fan fan = signup("Asha");

        send(id, fan, "  What a catch!  ").andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", notNullValue()))
                .andExpect(jsonPath("$.matchId", is(id)))
                .andExpect(jsonPath("$.name", is("Asha")))
                .andExpect(jsonPath("$.text", is("What a catch!"))) // trimmed
                .andExpect(jsonPath("$.createdAt", notNullValue()));

        assertThat(chatMessages.countByMatchId(id)).isEqualTo(1);
    }

    @Test
    void emptyOrMissingTextIsRejectedWith400() throws Exception {
        String id = newMatch();
        Fan fan = signup("Asha");

        send(id, fan, "").andExpect(status().isBadRequest());
        send(id, fan, "    ").andExpect(status().isBadRequest());
        sendRaw(id, fan, "{}").andExpect(status().isBadRequest());
        sendRaw(id, fan, "not json").andExpect(status().isBadRequest());
        assertThat(chatMessages.countByMatchId(id)).isZero();
    }

    @Test
    void textLongerThan280CharactersIsRejectedAndExactly280IsAccepted() throws Exception {
        String id = newMatch();
        Fan fan = signup("Asha");

        send(id, fan, "ab".repeat(141)).andExpect(status().isBadRequest()); // 282
        send(id, fan, "ab".repeat(140)).andExpect(status().isCreated());    // 280
        assertThat(chatMessages.countByMatchId(id)).isEqualTo(1);
    }

    @Test
    void anUnknownMatchIs404ForSendingAndForHistory() throws Exception {
        Fan fan = signup("Asha");
        send("no-such-match", fan, "hello").andExpect(status().isNotFound());
        mvc.perform(get("/api/matches/no-such-match/chat")).andExpect(status().isNotFound());
    }

    // ---- moderation ----

    @Test
    void abusiveMessagesAreRejectedWith422AndNeverStored() throws Exception {
        String id = newMatch();
        Fan fan = signup("Asha");

        send(id, fan, "you are a bastard").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error", is(ModerationService.REASON_ABUSE)));
        send(id, fan, "F U C K this umpire").andExpect(status().isUnprocessableEntity());

        assertThat(chatMessages.countByMatchId(id)).isZero();
        assertThat(history(id, "").get("messages")).isEmpty();
    }

    @Test
    void linksAreRejectedWith422() throws Exception {
        String id = newMatch();
        Fan fan = signup("Asha");

        send(id, fan, "free tickets at www.cheapbets.com").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error", is(ModerationService.REASON_LINK)));
        assertThat(chatMessages.countByMatchId(id)).isZero();
    }

    // ---- rate limit ----

    @Test
    void theSixthMessageWithinTenSecondsIs429AndIsNotStored() throws Exception {
        String id = newMatch();
        Fan fan = signup("Asha");

        for (int i = 1; i <= 5; i++) {
            send(id, fan, "message " + i).andExpect(status().isCreated());
        }
        send(id, fan, "message 6").andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "10"))
                .andExpect(jsonPath("$.error", notNullValue()));

        assertThat(chatMessages.countByMatchId(id)).isEqualTo(5);
        assertThat(texts(history(id, ""))).doesNotContain("message 6");
    }

    @Test
    void oneFansLimitDoesNotAffectAnotherFan() throws Exception {
        String id = newMatch();
        Fan spammer = signup("Spammer");
        Fan other = signup("Other");

        for (int i = 1; i <= 5; i++) {
            send(id, spammer, "spam " + i).andExpect(status().isCreated());
        }
        send(id, spammer, "spam 6").andExpect(status().isTooManyRequests());
        send(id, other, "I can still talk").andExpect(status().isCreated());
    }

    @Test
    void theLimitIsPerFanNotPerMatch() throws Exception {
        String first = newMatch();
        String second = newMatch();
        Fan fan = signup("Asha");

        for (int i = 1; i <= 3; i++) {
            send(first, fan, "first " + i).andExpect(status().isCreated());
        }
        for (int i = 1; i <= 2; i++) {
            send(second, fan, "second " + i).andExpect(status().isCreated());
        }
        send(second, fan, "one too many").andExpect(status().isTooManyRequests());
        send(first, fan, "also too many").andExpect(status().isTooManyRequests());
    }

    @Test
    void blockedMessagesDoNotConsumeAcceptedMessageSlots() throws Exception {
        String id = newMatch();
        Fan fan = signup("Asha");

        for (int i = 0; i < 5; i++) {
            send(id, fan, "you bastard").andExpect(status().isUnprocessableEntity());
        }
        send(id, fan, "a perfectly nice message").andExpect(status().isCreated());
        assertThat(chatMessages.countByMatchId(id)).isEqualTo(1);
    }

    // ---- history ----

    @Test
    void historyIsPublicOldestFirstAndIsolatedPerMatch() throws Exception {
        String id = newMatch();
        String other = newMatch();
        Fan fan = signup("Asha");

        sendOk(id, fan, "one");
        sendOk(id, fan, "two");
        sendOk(other, fan, "elsewhere");
        sendOk(id, fan, "three");

        JsonNode h = history(id, ""); // no Authorization header: public
        assertThat(h.get("matchId").asText()).isEqualTo(id);
        assertThat(texts(h)).containsExactly("one", "two", "three");
        assertThat(texts(history(other, ""))).containsExactly("elsewhere");
    }

    @Test
    void limitKeepsTheLatestMessagesStillOldestFirst() throws Exception {
        String id = newMatch();
        Fan fan = signup("Asha");
        for (int i = 1; i <= 4; i++) {
            sendOk(id, fan, "m" + i);
        }
        assertThat(texts(history(id, "?limit=2"))).containsExactly("m3", "m4");
    }

    @Test
    void sinceReturnsOnlyWhatAReconnectingFanMissed() throws Exception {
        String id = newMatch();
        Fan fan = signup("Asha");
        sendOk(id, fan, "m1");
        long second = sendOk(id, fan, "m2");
        sendOk(id, fan, "m3");
        long fourth = sendOk(id, fan, "m4");

        assertThat(texts(history(id, "?since=" + second))).containsExactly("m3", "m4");
        assertThat(texts(history(id, "?since=" + fourth))).isEmpty();
        assertThat(texts(history(id, "?since=0"))).containsExactly("m1", "m2", "m3", "m4");
    }

    @Test
    void badHistoryParametersAre400() throws Exception {
        String id = newMatch();
        mvc.perform(get("/api/matches/" + id + "/chat?limit=0")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/matches/" + id + "/chat?limit=201")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/matches/" + id + "/chat?since=-1")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/matches/" + id + "/chat?since=abc")).andExpect(status().isBadRequest());
    }

    @Test
    void anEmptyChatIsAnEmptyList() throws Exception {
        String id = newMatch();
        mvc.perform(get("/api/matches/" + id + "/chat")).andExpect(status().isOk())
                .andExpect(jsonPath("$.messages", hasSize(0)));
    }
}