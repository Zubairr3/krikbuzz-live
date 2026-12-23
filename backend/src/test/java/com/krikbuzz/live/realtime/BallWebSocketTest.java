package com.krikbuzz.live.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.entity.Match;
import com.krikbuzz.live.match.repository.MatchRepository;
import com.krikbuzz.live.match.entity.MatchStatus;
import com.krikbuzz.live.simulator.MatchSimulator;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.LongStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

/**
 * The live feed over real WebSocket connections to a real server on a random port, using the JDK's own
 * WebSocket client. Every ball is produced by the same simulator the demo match uses.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class BallWebSocketTest {

    @LocalServerPort
    int port;
    @Autowired
    MatchSimulator simulator;
    @Autowired
    MatchRepository matches;
    @Autowired
    BallHub hub;

    private final HttpClient http = HttpClient.newHttpClient();
    private final List<TestClient> opened = new CopyOnWriteArrayList<>();

    @AfterEach
    void disconnectEveryone() {
        for (TestClient c : opened) {
            if (c.socket != null) {
                c.socket.abort();
            }
        }
    }

    // ---- helpers ----

    private String newMatch() {
        String id = "ws-" + UUID.randomUUID();
        matches.save(new Match(id, "Socket test", "A", "B", MatchStatus.LIVE, 5));
        return id;
    }

    private void bowl(String matchId, int balls) {
        for (int i = 0; i < balls; i++) {
            simulator.advance(matchId);
        }
    }

    private TestClient connect(String matchId, Long since) throws Exception {
        String url = "ws://localhost:" + port + "/ws?matchId=" + matchId + (since == null ? "" : "&since=" + since);
        TestClient client = new TestClient();
        opened.add(client);
        client.socket = http.newWebSocketBuilder().buildAsync(URI.create(url), client).get(10, TimeUnit.SECONDS);
        return client;
    }

    private void awaitConnections(String matchId, int expected) {
        await().atMost(Duration.ofSeconds(10)).until(() -> hub.connections(matchId) == expected);
    }

    private void awaitBalls(TestClient client, int count) {
        await().atMost(Duration.ofSeconds(15)).until(() -> client.seqs.size() >= count);
    }

    private static List<Long> range(long from, long to) {
        return LongStream.rangeClosed(from, to).boxed().toList();
    }

    private int handshakeStatus(String pathAndQuery) throws Exception {
        TestClient client = new TestClient();
        opened.add(client); // so a successful upgrade is closed again after the test
        try {
            client.socket = http.newWebSocketBuilder()
                    .buildAsync(URI.create("ws://localhost:" + port + pathAndQuery), client)
                    .get(10, TimeUnit.SECONDS);
            return 101; // upgraded
        } catch (ExecutionException e) {
            if (e.getCause() instanceof WebSocketHandshakeException h) {
                return h.getResponse().statusCode();
            }
            throw e;
        }
    }

    // ---- fan-out ----

    @Test
    void fiftyFansEachReceiveEveryBallInOrderWithinOneSecond() throws Exception {
        String id = newMatch();
        bowl(id, 5); // warm-up: JIT, JSON, connection pool, so the timing below is realistic

        List<TestClient> fans = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            fans.add(connect(id, null)); // live only
        }
        awaitConnections(id, 50);

        Map<Long, Long> bowledAt = new HashMap<>();
        for (int i = 0; i < 20; i++) {
            long before = System.nanoTime();
            Ball ball = simulator.advance(id);
            bowledAt.put(ball.getSeq(), before);
            Thread.sleep(50); // spacing like a real feed
        }
        await().atMost(Duration.ofSeconds(15)).until(() -> fans.stream().allMatch(f -> f.seqs.size() >= 20));

        double worstMs = 0;
        for (TestClient fan : fans) {
            assertThat(fan.seqs).containsExactlyElementsOf(range(6, 25));
            for (long seq = 6; seq <= 25; seq++) {
                double ms = (fan.arrival.get(seq) - bowledAt.get(seq)) / 1_000_000.0;
                worstMs = Math.max(worstMs, ms);
                assertThat(ms).as("latency of seq %d", seq).isLessThan(1000.0);
            }
        }
        System.out.printf("50 fans x 20 balls: worst latency from bowling to receipt was %.1f ms%n", worstMs);
    }

    @Test
    void everyMessageIsABallWithAnIncreasingIntegerSeq() throws Exception {
        String id = newMatch();
        TestClient fan = connect(id, null);
        awaitConnections(id, 1);

        bowl(id, 12);
        awaitBalls(fan, 12);

        for (JsonNode message : fan.messages) {
            assertThat(message.get("type").asText()).isEqualTo("ball");
            assertThat(message.get("seq").isIntegralNumber()).isTrue();
            assertThat(message.get("matchId").asText()).isEqualTo(id);
        }
        assertThat(fan.seqs).isSorted().doesNotHaveDuplicates();
    }

    // ---- reconnect replay ----

    @Test
    void aReconnectingFanGetsEveryMissedBallInOrderBeforeTheLiveOnes() throws Exception {
        String id = newMatch();
        bowl(id, 30);

        TestClient fan = connect(id, 10L); // last seen seq 10
        awaitBalls(fan, 20);
        bowl(id, 5); // live balls after the replay
        awaitBalls(fan, 25);

        assertThat(fan.seqs).containsExactlyElementsOf(range(11, 35));
    }

    @Test
    void sinceZeroReplaysTheWholeMatchAcrossRounds() throws Exception {
        String id = newMatch();
        bowl(id, 300); // maxOvers 5, so several rounds

        TestClient fan = connect(id, 0L);
        awaitBalls(fan, 300);

        assertThat(fan.seqs).containsExactlyElementsOf(range(1, 300));
        assertThat(fan.messages.get(0).get("round").asInt()).isEqualTo(1);
        assertThat(fan.messages.get(299).get("round").asInt()).isGreaterThan(3);
    }

    @Test
    void ballsBowledWhileTheReplayIsRunningAreNeitherLostNorRepeated() throws Exception {
        String id = newMatch();
        bowl(id, 200);

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<?> bowling = pool.submit(() -> bowl(id, 100)); // keeps bowling while the fan connects
            TestClient fan = connect(id, 0L);
            bowling.get(30, TimeUnit.SECONDS);
            awaitBalls(fan, 300);
            Thread.sleep(300); // give any stray duplicate time to show up

            assertThat(fan.seqs).containsExactlyElementsOf(range(1, 300));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void leavingSinceOutMeansLiveBallsOnly() throws Exception {
        String id = newMatch();
        bowl(id, 10);

        TestClient fan = connect(id, null);
        awaitConnections(id, 1);
        bowl(id, 3);
        awaitBalls(fan, 3);
        Thread.sleep(300);

        assertThat(fan.seqs).containsExactly(11L, 12L, 13L);
    }

    @Test
    void aFanAheadOfTheServerIsTreatedAsCaughtUpAndStillGetsNewBalls() throws Exception {
        String id = newMatch();
        bowl(id, 5);

        TestClient fan = connect(id, 999L); // e.g. the server's database was reset
        awaitConnections(id, 1);
        bowl(id, 2);
        awaitBalls(fan, 2);
        Thread.sleep(300);

        assertThat(fan.seqs).containsExactly(6L, 7L);
    }

    @Test
    void twoFansAtDifferentPositionsEachGetTheirOwnCorrectCatchUp() throws Exception {
        String id = newMatch();
        bowl(id, 40);

        TestClient early = connect(id, 5L);
        TestClient late = connect(id, 35L);
        awaitBalls(early, 35);
        awaitBalls(late, 5);
        Thread.sleep(300);

        assertThat(early.seqs).containsExactlyElementsOf(range(6, 40));
        assertThat(late.seqs).containsExactlyElementsOf(range(36, 40));
    }

    // ---- connection handling ----

    @Test
    void aFanWhoDisconnectsIsRemovedFromTheHub() throws Exception {
        String id = newMatch();
        TestClient fan = connect(id, null);
        awaitConnections(id, 1);

        fan.socket.sendClose(WebSocket.NORMAL_CLOSURE, "bye").get(5, TimeUnit.SECONDS);

        awaitConnections(id, 0);
        bowl(id, 3); // balls with nobody listening must not cause any trouble
    }

    @Test
    void badRequestsAreRejectedBeforeTheUpgrade() throws Exception {
        String id = newMatch();

        assertThat(handshakeStatus("/ws")).as("no matchId").isEqualTo(400);
        assertThat(handshakeStatus("/ws?matchId=")).as("blank matchId").isEqualTo(400);
        assertThat(handshakeStatus("/ws?matchId=no-such-match")).as("unknown match").isEqualTo(404);
        assertThat(handshakeStatus("/ws?matchId=" + id + "&since=abc")).as("non-numeric since").isEqualTo(400);
        assertThat(handshakeStatus("/ws?matchId=" + id + "&since=-5")).as("negative since").isEqualTo(400);
        assertThat(handshakeStatus("/ws?matchId=" + id)).as("valid request").isEqualTo(101);
        assertThat(handshakeStatus("/ws?matchId=" + id + "&since=0")).as("valid since=0").isEqualTo(101);
    }

    // ---- test client ----

    /** Records every JSON message it receives, with the time each seq first arrived. */
    static final class TestClient implements WebSocket.Listener {

        private static final ObjectMapper JSON = new ObjectMapper();

        final List<JsonNode> messages = new CopyOnWriteArrayList<>();
        final List<Long> seqs = new CopyOnWriteArrayList<>();
        final Map<Long, Long> arrival = new ConcurrentHashMap<>();
        volatile WebSocket socket;
        private final StringBuilder partial = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                String text = partial.toString();
                partial.setLength(0);
                try {
                    JsonNode node = JSON.readTree(text);
                    long seq = node.get("seq").asLong();
                    arrival.putIfAbsent(seq, System.nanoTime());
                    messages.add(node);
                    seqs.add(seq);
                } catch (Exception e) {
                    throw new IllegalStateException("Unexpected frame: " + text, e);
                }
            }
            webSocket.request(1);
            return null;
        }
    }
}