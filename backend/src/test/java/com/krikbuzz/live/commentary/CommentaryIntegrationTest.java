package com.krikbuzz.live.commentary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.ai.AiClient;
import com.krikbuzz.live.commentary.service.CommentaryService;
import com.krikbuzz.live.match.dto.BallInput;
import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.entity.ExtraType;
import com.krikbuzz.live.match.entity.Match;
import com.krikbuzz.live.match.entity.MatchStatus;
import com.krikbuzz.live.match.repository.BallRepository;
import com.krikbuzz.live.match.repository.MatchRepository;
import com.krikbuzz.live.match.service.BallService;
import com.krikbuzz.live.realtime.BallHub;
import com.krikbuzz.live.realtime.EventHub;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;

/** Commentary end to end, with a controllable fake in place of the real AI provider. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class CommentaryIntegrationTest {

    static class FakeAi implements AiClient {
        volatile boolean configured = true;
        volatile BiFunction<String, String, Optional<String>> behaviour = (i, in) -> Optional.empty();
        final AtomicInteger calls = new AtomicInteger();

        @Override
        public boolean isConfigured() {
            return configured;
        }

        @Override
        public Optional<String> complete(String instruction, String input) {
            calls.incrementAndGet();
            return behaviour.apply(instruction, input);
        }
    }

    @TestConfiguration
    static class Config {
        @Bean
        @Primary
        FakeAi fakeAi() {
            return new FakeAi();
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    @LocalServerPort
    int port;
    @Autowired
    FakeAi ai;
    @Autowired
    MatchRepository matches;
    @Autowired
    BallRepository balls;
    @Autowired
    BallService ballService;
    @Autowired
    CommentaryService commentary;
    @Autowired
    EventHub eventHub;
    @Autowired
    BallHub ballHub;

    private final List<WebSocket> sockets = new CopyOnWriteArrayList<>();
    private String matchId;

    @BeforeEach
    void setUp() {
        ai.configured = true;
        ai.behaviour = (i, in) -> Optional.empty();
        ai.calls.set(0);
        matchId = "c-" + UUID.randomUUID().toString().substring(0, 8);
        matches.save(new Match(matchId, "Commentary test", "A", "B", MatchStatus.LIVE, 5));
    }

    @AfterEach
    void tearDown() {
        sockets.forEach(WebSocket::abort);
    }

    private List<String> listen(String path) throws Exception {
        List<String> frames = new CopyOnWriteArrayList<>();
        WebSocket ws = HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(
                URI.create("ws://localhost:" + port + path + "?matchId=" + matchId), new WebSocket.Listener() {
                    @Override
                    public CompletionStage<?> onText(WebSocket w, CharSequence data, boolean last) {
                        frames.add(data.toString());
                        w.request(1);
                        return null;
                    }

                    @Override
                    public void onOpen(WebSocket w) {
                        w.request(1);
                    }
                }).get(5, TimeUnit.SECONDS);
        sockets.add(ws);
        return frames;
    }

    private Ball bowl(int runs, boolean wicket) {
        return ballService.append(matchId, new BallInput(1, "Aarav Nair", "Zain Qureshi", runs, 0,
                ExtraType.NONE, wicket, wicket ? "bowled" : null));
    }

    private List<JsonNode> commentaryFrames(List<String> frames) {
        return frames.stream().map(f -> {
            try {
                return JSON.readTree(f);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }).filter(n -> "commentary".equals(n.path("type").asText())).toList();
    }

    @Test
    void everyBallGetsATemplateLine_storedAndBroadcast() throws Exception {
        ai.configured = false;
        List<String> events = listen("/ws/events");
        await().atMost(5, TimeUnit.SECONDS).until(() -> eventHub.connections(matchId) == 1);

        Ball ball = bowl(1, false);

        await().atMost(5, TimeUnit.SECONDS).until(() -> commentaryFrames(events).size() == 1);
        JsonNode data = commentaryFrames(events).get(0).path("data");
        assertThat(data.path("seq").asLong()).isEqualTo(ball.getSeq());
        assertThat(data.path("source").asText()).isEqualTo("template");
        assertThat(data.path("text").asText()).isEqualTo("Zain Qureshi to Aarav Nair, 1 run.");
        assertThat(balls.findByMatchIdAndSeq(matchId, ball.getSeq()).orElseThrow().getCommentary())
                .isEqualTo(data.path("text").asText());
        assertThat(ai.calls.get()).isZero(); // provider disabled: no AI request
    }

    @Test
    void aValidAiLineIsUsedForANotableBall() throws Exception {
        ai.behaviour = (i, in) -> Optional.of("Aarav Nair sends Zain Qureshi into the stands for SIX.");
        List<String> events = listen("/ws/events");
        await().atMost(5, TimeUnit.SECONDS).until(() -> eventHub.connections(matchId) == 1);

        bowl(6, false);

        await().atMost(5, TimeUnit.SECONDS).until(() -> commentaryFrames(events).size() == 1);
        JsonNode data = commentaryFrames(events).get(0).path("data");
        assertThat(data.path("source").asText()).isEqualTo("ai");
        assertThat(data.path("text").asText()).contains("into the stands");
    }

    @Test
    void anOrdinaryBallAsksTheAiAndStoresAcceptedAiSource() throws Exception {
        ai.behaviour = (i, in) -> Optional.of("Aarav Nair faces Zain Qureshi for 1 run.");
        List<String> events = listen("/ws/events");
        await().atMost(5, TimeUnit.SECONDS).until(() -> eventHub.connections(matchId) == 1);

        Ball ball = bowl(1, false);

        await().atMost(5, TimeUnit.SECONDS).until(() -> commentaryFrames(events).size() == 1);
        JsonNode data = commentaryFrames(events).get(0).path("data");
        assertThat(data.path("source").asText()).isEqualTo("ai");
        assertThat(ai.calls.get()).isEqualTo(1);
        assertThat(balls.findByMatchIdAndSeq(matchId, ball.getSeq()).orElseThrow().getCommentary())
                .isEqualTo(data.path("text").asText());
    }

    @Test
    void anAiLineWithInventedNumbersIsRejected_andTheTemplateIsUsed() throws Exception {
        ai.behaviour = (i, in) -> Optional.of("Aarav Nair hits his 100th six, a world record!");
        List<String> events = listen("/ws/events");
        await().atMost(5, TimeUnit.SECONDS).until(() -> eventHub.connections(matchId) == 1);

        bowl(6, false);

        await().atMost(5, TimeUnit.SECONDS).until(() -> commentaryFrames(events).size() == 1);
        JsonNode data = commentaryFrames(events).get(0).path("data");
        assertThat(data.path("source").asText()).isEqualTo("fallback");
        assertThat(data.path("text").asText()).startsWith("SIX!").doesNotContain("100");
        assertThat(ai.calls.get()).isEqualTo(1);
    }

    @Test
    void aWicketAsksTheAi_andANonNotableBallDoesNot() {
        ai.configured = true;
        bowl(2, false);
        bowl(0, true);
        await().atMost(5, TimeUnit.SECONDS).until(
                () -> balls.findByMatchIdOrderBySeqAsc(matchId).stream().allMatch(b -> b.getCommentary() != null));
        assertThat(ai.calls.get()).isEqualTo(2);
    }

    @Test
    void aHangingAiNeverDelaysTheBallFeed() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        ai.behaviour = (i, in) -> {
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return Optional.empty();
        };
        List<String> ballFrames = listen("/ws");
        await().atMost(5, TimeUnit.SECONDS).until(() -> ballHub.connections(matchId) == 1);

        try {
            long start = System.currentTimeMillis();
            bowl(6, false);
            bowl(4, false);
            long took = System.currentTimeMillis() - start;
            assertThat(took).as("append() must not wait for the AI").isLessThan(1500);
            await().atMost(1, TimeUnit.SECONDS).until(() -> ballFrames.size() == 2);
        } finally {
            release.countDown();
        }
        await().atMost(5, TimeUnit.SECONDS).until(
                () -> balls.findByMatchIdOrderBySeqAsc(matchId).stream().allMatch(b -> b.getCommentary() != null));
    }

    @Test
    void anAiThatThrowsStillYieldsTheTemplateLine() {
        ai.behaviour = (i, in) -> {
            throw new IllegalStateException("provider exploded");
        };
        Ball ball = bowl(4, false);
        await().atMost(5, TimeUnit.SECONDS).until(
                () -> balls.findByMatchIdAndSeq(matchId, ball.getSeq()).orElseThrow().getCommentary() != null);
        assertThat(balls.findByMatchIdAndSeq(matchId, ball.getSeq()).orElseThrow().getCommentary())
                .startsWith("FOUR!");
    }

    @Test
    void generatingTwiceOrInParallelPublishesExactlyOnce() throws Exception {
        ai.configured = false;
        List<String> events = listen("/ws/events");
        await().atMost(5, TimeUnit.SECONDS).until(() -> eventHub.connections(matchId) == 1);
        Ball ball = bowl(3, false);
        await().atMost(5, TimeUnit.SECONDS).until(() -> commentaryFrames(events).size() == 1);
        String stored = balls.findByMatchIdAndSeq(matchId, ball.getSeq()).orElseThrow().getCommentary();

        Thread a = new Thread(() -> commentary.generate(matchId, ball.getSeq()));
        Thread b = new Thread(() -> commentary.generate(matchId, ball.getSeq()));
        a.start();
        b.start();
        a.join();
        b.join();
        Thread.sleep(300);

        assertThat(commentaryFrames(events)).hasSize(1);
        assertThat(balls.findByMatchIdAndSeq(matchId, ball.getSeq()).orElseThrow().getCommentary())
                .isEqualTo(stored);
    }

    @Test
    void restCatchUpCarriesTheCommentary() throws Exception {
        Ball ball = bowl(2, false);
        await().atMost(5, TimeUnit.SECONDS).until(
                () -> balls.findByMatchIdAndSeq(matchId, ball.getSeq()).orElseThrow().getCommentary() != null);
        var response = HttpClient.newHttpClient().send(
                java.net.http.HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + "/api/matches/" + matchId + "/balls?since=0")).build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        JsonNode first = JSON.readTree(response.body()).path("balls").get(0);
        assertThat(first.path("commentary").asText()).isEqualTo("Zain Qureshi to Aarav Nair, 2 runs.");
    }

    @Test
    void withoutAKeyTheAppStillWritesCommentary() {
        ai.configured = false;
        Ball ball = bowl(6, false);
        await().atMost(5, TimeUnit.SECONDS).until(
                () -> balls.findByMatchIdAndSeq(matchId, ball.getSeq()).orElseThrow().getCommentary() != null);
        assertThat(ai.calls.get()).isZero();
        assertThat(balls.findByMatchIdAndSeq(matchId, ball.getSeq()).orElseThrow().getCommentary())
                .startsWith("SIX!");
    }
}