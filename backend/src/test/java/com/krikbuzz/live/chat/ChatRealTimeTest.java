package com.krikbuzz.live.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.chat.repository.ChatMessageRepository;
import com.krikbuzz.live.match.entity.Match;
import com.krikbuzz.live.match.entity.MatchStatus;
import com.krikbuzz.live.match.repository.MatchRepository;
import com.krikbuzz.live.realtime.BallHub;
import com.krikbuzz.live.realtime.EventHub;
import com.krikbuzz.live.simulator.MatchSimulator;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

/**
 * Chat delivered live, over real WebSocket connections to a real server on a random port. The point of
 * these tests: accepted messages reach every fan of the match, rejected ones reach no one, and the ball
 * feed on /ws is not touched by any of it.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ChatRealtimeTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @LocalServerPort
    int port;
    @Autowired
    MatchRepository matches;
    @Autowired
    ChatMessageRepository chatMessages;
    @Autowired
    EventHub eventHub;
    @Autowired
    BallHub ballHub;
    @Autowired
    MatchSimulator simulator;

    private final HttpClient http = HttpClient.newHttpClient();
    private final List<Listener> opened = new CopyOnWriteArrayList<>();

    @AfterEach
    void disconnectEveryone() {
        for (Listener l : opened) {
            if (l.socket != null) {
                l.socket.abort();
            }
        }
    }

    // ---- helpers ----

    private record Reply(int status, JsonNode body) {
    }

    private record Fan(String token, String name) {
    }

    private String newMatch() {
        String id = "chatws-" + UUID.randomUUID();
        matches.save(new Match(id, "Chat socket test", "A", "B", MatchStatus.LIVE, 5));
        return id;
    }

    private Reply request(String method, String path, String token, Object body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json");
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        if (body == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.method(method, HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        }
        HttpResponse<String> res = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        return new Reply(res.statusCode(), res.body().isBlank() ? null : JSON.readTree(res.body()));
    }

    private Fan signup(String name) throws Exception {
        Reply r = request("POST", "/api/auth/signup", null, Map.of(
                "email", "chatws-" + UUID.randomUUID() + "@example.com", "password", "password123", "name", name));
        assertThat(r.status()).isEqualTo(201);
        return new Fan(r.body().get("token").asText(), name);
    }

    private Reply say(String matchId, Fan fan, String text) throws Exception {
        return request("POST", "/api/matches/" + matchId + "/chat", fan.token(), Map.of("text", text));
    }

    private Listener connect(String pathAndQuery) throws Exception {
        Listener listener = new Listener();
        opened.add(listener);
        listener.socket = http.newWebSocketBuilder()
                .buildAsync(URI.create("ws://localhost:" + port + pathAndQuery), listener)
                .get(10, TimeUnit.SECONDS);
        return listener;
    }

    private Listener watchEvents(String matchId) throws Exception {
        return connect("/ws/events?matchId=" + matchId);
    }

    private void awaitConnections(String matchId, int expected) {
        await().atMost(Duration.ofSeconds(10)).until(() -> eventHub.connections(matchId) == expected);
    }

    private void awaitFrames(Listener listener, int count) {
        await().atMost(Duration.ofSeconds(10)).until(() -> listener.frames.size() >= count);
    }

    private int handshakeStatus(String pathAndQuery) throws Exception {
        Listener listener = new Listener();
        opened.add(listener);
        try {
            listener.socket = http.newWebSocketBuilder()
                    .buildAsync(URI.create("ws://localhost:" + port + pathAndQuery), listener)
                    .get(10, TimeUnit.SECONDS);
            return 101; // upgraded
        } catch (ExecutionException e) {
            if (e.getCause() instanceof WebSocketHandshakeException h) {
                return h.getResponse().statusCode();
            }
            throw e;
        }
    }

    // ---- accepted messages ----

    @Test
    void anAcceptedMessageIsPushedToEveryFanOfTheMatch() throws Exception {
        String id = newMatch();
        List<Listener> fans = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            fans.add(watchEvents(id));
        }
        awaitConnections(id, 3);
        Fan sender = signup("Asha");

        Reply sent = say(id, sender, "Hello fans");
        assertThat(sent.status()).isEqualTo(201);

        for (Listener fan : fans) {
            awaitFrames(fan, 1);
            JsonNode frame = fan.frames.get(0);
            assertThat(frame.get("type").asText()).isEqualTo("chat");
            assertThat(frame.get("matchId").asText()).isEqualTo(id);
            assertThat(frame.get("data").get("text").asText()).isEqualTo("Hello fans");
            assertThat(frame.get("data").get("name").asText()).isEqualTo("Asha");
            assertThat(frame.get("data").get("id").asLong()).isEqualTo(sent.body().get("id").asLong());
        }
    }

    @Test
    void aMessageStaysInItsOwnMatch() throws Exception {
        String here = newMatch();
        String elsewhere = newMatch();
        Listener watcherHere = watchEvents(here);
        Listener watcherElsewhere = watchEvents(elsewhere);
        awaitConnections(here, 1);
        awaitConnections(elsewhere, 1);
        Fan sender = signup("Asha");

        assertThat(say(here, sender, "only for this match").status()).isEqualTo(201);
        assertThat(say(elsewhere, sender, "sentinel for the other match").status()).isEqualTo(201);

        awaitFrames(watcherHere, 1);
        awaitFrames(watcherElsewhere, 1);
        assertThat(watcherHere.texts()).containsExactly("only for this match");
        // had the first message leaked it would be ahead of the sentinel
        assertThat(watcherElsewhere.texts()).containsExactly("sentinel for the other match");
    }

    @Test
    void messagesArriveInTheOrderTheyWereSent() throws Exception {
        String id = newMatch();
        Listener fan = watchEvents(id);
        awaitConnections(id, 1);
        Fan sender = signup("Asha");

        for (int i = 1; i <= 5; i++) {
            assertThat(say(id, sender, "m" + i).status()).isEqualTo(201);
        }
        awaitFrames(fan, 5);
        assertThat(fan.texts()).containsExactly("m1", "m2", "m3", "m4", "m5");
    }

    // ---- rejected messages ----

    @Test
    void rejectedMessagesAreNeverStoredOrBroadcast() throws Exception {
        String id = newMatch();
        Listener fan = watchEvents(id);
        awaitConnections(id, 1);
        Fan sender = signup("Asha");

        assertThat(say(id, sender, "you are a bastard").status()).isEqualTo(422);
        assertThat(say(id, sender, "visit www.cheapbets.com").status()).isEqualTo(422);
        assertThat(say(id, sender, "   ").status()).isEqualTo(400);
        assertThat(say(id, sender, "A clean message").status()).isEqualTo(201);

        awaitFrames(fan, 1);
        Thread.sleep(300); // time for any wrongly published frame to arrive
        assertThat(fan.texts()).containsExactly("A clean message");
        assertThat(chatMessages.countByMatchId(id)).isEqualTo(1);
    }

    @Test
    void rateLimitedMessagesAreNeverStoredOrBroadcast() throws Exception {
        String id = newMatch();
        Listener fan = watchEvents(id);
        awaitConnections(id, 1);
        Fan spammer = signup("Spammer");
        Fan other = signup("Other");

        for (int i = 1; i <= 5; i++) {
            assertThat(say(id, spammer, "m" + i).status()).isEqualTo(201);
        }
        assertThat(say(id, spammer, "m6").status()).isEqualTo(429);
        assertThat(say(id, other, "sentinel").status()).isEqualTo(201);

        awaitFrames(fan, 6);
        Thread.sleep(300);
        assertThat(fan.texts()).containsExactly("m1", "m2", "m3", "m4", "m5", "sentinel");
        assertThat(chatMessages.countByMatchId(id)).isEqualTo(6);
    }

    // ---- reconnecting ----

    @Test
    void aFanWhoWasAwayCatchesUpFromTheHistoryEndpoint() throws Exception {
        String id = newMatch();
        Fan sender = signup("Asha");
        Listener fan = watchEvents(id);
        awaitConnections(id, 1);

        assertThat(say(id, sender, "seen live").status()).isEqualTo(201);
        awaitFrames(fan, 1);
        long lastSeen = fan.frames.get(0).get("data").get("id").asLong();

        fan.socket.abort(); // the fan's connection drops
        awaitConnections(id, 0);
        assertThat(say(id, sender, "missed 1").status()).isEqualTo(201);
        assertThat(say(id, sender, "missed 2").status()).isEqualTo(201);

        Reply missed = request("GET", "/api/matches/" + id + "/chat?since=" + lastSeen, null, null);
        assertThat(missed.status()).isEqualTo(200);
        List<String> texts = new ArrayList<>();
        missed.body().get("messages").forEach(m -> texts.add(m.get("text").asText()));
        assertThat(texts).containsExactly("missed 1", "missed 2");
    }

    // ---- the other socket and the hub ----

    @Test
    void theBallFeedStaysBallOnlyAndTheEventSocketCarriesNoBalls() throws Exception {
        String id = newMatch();
        Listener balls = connect("/ws?matchId=" + id);   // live only
        Listener events = watchEvents(id);
        awaitConnections(id, 1);
        await().atMost(Duration.ofSeconds(10)).until(() -> ballHub.connections(id) == 1);
        Fan sender = signup("Asha");

        assertThat(say(id, sender, "chat during play").status()).isEqualTo(201);
        simulator.advance(id);

        awaitFrames(balls, 1);
        awaitFrames(events, 1);
        Thread.sleep(300);
        assertThat(balls.frames).isNotEmpty();
        assertThat(balls.frames).allSatisfy(f -> assertThat(f.get("type").asText()).isEqualTo("ball"));
        assertThat(events.frames).extracting(f -> f.get("type").asText())
                .contains("chat").doesNotContain("ball");
    }

    @Test
    void theHubCarriesOtherEventTypesToo() throws Exception {
        String id = newMatch();
        Listener fan = watchEvents(id);
        awaitConnections(id, 1);

        eventHub.publish(id, "test.event", Map.of("n", 1));

        awaitFrames(fan, 1);
        JsonNode frame = fan.frames.get(0);
        assertThat(frame.get("type").asText()).isEqualTo("test.event");
        assertThat(frame.get("matchId").asText()).isEqualTo(id);
        assertThat(frame.get("data").get("n").asInt()).isEqualTo(1);
    }

    // ---- handshake ----

    @Test
    void theEventSocketChecksTheMatchBeforeUpgrading() throws Exception {
        String id = newMatch();
        assertThat(handshakeStatus("/ws/events")).isEqualTo(400);
        assertThat(handshakeStatus("/ws/events?matchId=")).isEqualTo(400);
        assertThat(handshakeStatus("/ws/events?matchId=no-such-match")).isEqualTo(404);
        assertThat(handshakeStatus("/ws/events?matchId=" + id)).isEqualTo(101);
    }

    // ---- a WebSocket client that keeps every JSON frame ----

    static final class Listener implements WebSocket.Listener {

        final List<JsonNode> frames = new CopyOnWriteArrayList<>();
        volatile WebSocket socket;
        private final StringBuilder partial = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                String text = partial.toString();
                partial.setLength(0);
                try {
                    frames.add(JSON.readTree(text));
                } catch (Exception e) {
                    throw new IllegalStateException("Unexpected frame: " + text, e);
                }
            }
            webSocket.request(1);
            return null;
        }

        /** The text of every chat frame received, in order. */
        List<String> texts() {
            List<String> texts = new ArrayList<>();
            for (JsonNode frame : frames) {
                if ("chat".equals(frame.get("type").asText())) {
                    texts.add(frame.get("data").get("text").asText());
                }
            }
            return texts;
        }
    }
}
