package com.krikbuzz.live.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.service.BallService;
import com.krikbuzz.live.match.entity.ExtraType;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

/**
 * Tests the per-fan sender on its own: a mocked socket records what is written, and a mocked
 * BallService stands in for the database. No Spring, no network.
 */
class ClientSessionTest {

    private static final String MATCH = "m";

    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private final List<String> sent = new CopyOnWriteArrayList<>();

    private WebSocketSession ws;
    private BallService ballService;
    private ClientSession client;
    private Thread thread;

    @BeforeEach
    void setUp() throws Exception {
        ws = mock(WebSocketSession.class);
        when(ws.isOpen()).thenReturn(true);
        when(ws.getId()).thenReturn("test");
        doAnswer(invocation -> {
            Object message = invocation.getArgument(0);
            if (message instanceof TextMessage text) {
                sent.add(text.getPayload());
            }
            return null;
        }).when(ws).sendMessage(any());
        ballService = mock(BallService.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (client != null) {
            client.stop();
        }
        if (thread != null) {
            thread.join(2000);
        }
    }

    // ---- helpers ----

    private void create(long startAfter, int capacity, long pingSeconds) {
        client = new ClientSession(ws, MATCH, startAfter, ballService, json, capacity, pingSeconds);
    }

    private void startThread() {
        thread = Thread.ofVirtual().start(client);
    }

    private void start(long startAfter) {
        create(startAfter, 100, 30);
        startThread();
    }

    private static ClientSession.Frame frame(long seq) {
        return new ClientSession.Frame(seq, "{\"type\":\"ball\",\"seq\":" + seq + "}");
    }

    private static Ball ball(long seq) {
        return new Ball(MATCH, seq, 1, (int) (seq / 6), (int) (seq % 6), "Batter", "Bowler", 1, 0,
                ExtraType.NONE, false, null);
    }

    private long seqOf(String payload) {
        try {
            return json.readTree(payload).get("seq").asLong();
        } catch (Exception e) {
            throw new IllegalStateException(payload, e);
        }
    }

    private List<Long> seqsSent() {
        return sent.stream().map(this::seqOf).toList();
    }

    private void awaitSent(int count) {
        await().atMost(Duration.ofSeconds(5)).until(() -> sent.size() >= count);
    }

    // ---- queue policy ----

    @Test
    void aFullQueueRefusesTheNextFrameInsteadOfBlocking() {
        create(ClientSession.LIVE_ONLY, 2, 30); // thread never started, so nothing drains the queue

        assertThat(client.offer(frame(1))).isTrue();
        assertThat(client.offer(frame(2))).isTrue();
        assertThat(client.offer(frame(3))).isFalse();
    }

    // ---- live delivery ----

    @Test
    void liveBallsGoOutInOrderAndDuplicatesAreSkipped() {
        start(ClientSession.LIVE_ONLY);

        client.offer(frame(1));
        client.offer(frame(2));
        client.offer(frame(2)); // a duplicate delivery of seq 2
        client.offer(frame(3));
        client.offer(frame(4));
        awaitSent(4);

        assertThat(seqsSent()).containsExactly(1L, 2L, 3L, 4L);
    }

    @Test
    void liveOnlyNeverTouchesTheDatabase() {
        start(ClientSession.LIVE_ONLY);

        client.offer(frame(6));
        client.offer(frame(7));
        awaitSent(2);

        assertThat(seqsSent()).containsExactly(6L, 7L);
        verifyNoInteractions(ballService);
    }

    @Test
    void aHoleInTheLiveFeedIsFilledFromTheDatabaseBeforeTheLaterBall() {
        when(ballService.page(eq(MATCH), eq(1L), anyInt())).thenReturn(List.of(ball(2), ball(3), ball(4)));
        start(ClientSession.LIVE_ONLY);

        client.offer(frame(1));
        awaitSent(1);
        client.offer(frame(4)); // 2 and 3 never arrived live
        awaitSent(4);
        client.offer(frame(5));
        awaitSent(5);

        assertThat(seqsSent()).containsExactly(1L, 2L, 3L, 4L, 5L);
    }

    // ---- replay ----

    @Test
    void replaysStoredBallsThenGoesLiveWithoutLosingOrRepeatingAny() {
        when(ballService.page(eq(MATCH), eq(0L), anyInt()))
                .thenReturn(List.of(ball(1), ball(2), ball(3), ball(4), ball(5)));
        create(0, 100, 30);
        // Balls 4, 5 and 6 were published while the replay was about to read the database:
        // 4 and 5 are in the database AND in the queue, 6 is only in the queue.
        client.offer(frame(4));
        client.offer(frame(5));
        client.offer(frame(6));
        startThread();
        awaitSent(6);

        assertThat(seqsSent()).containsExactly(1L, 2L, 3L, 4L, 5L, 6L);
    }

    @Test
    void replayStartsAfterTheSeqTheFanSaid() {
        when(ballService.page(eq(MATCH), eq(3L), anyInt())).thenReturn(List.of(ball(4), ball(5)));
        start(3);

        client.offer(frame(6));
        awaitSent(3);

        assertThat(seqsSent()).containsExactly(4L, 5L, 6L);
    }

    @Test
    void aLongReplayIsReadInPagesUntilTheDatabaseHasNothingMore() {
        when(ballService.page(eq(MATCH), eq(0L), anyInt())).thenReturn(List.of(ball(1), ball(2)));
        when(ballService.page(eq(MATCH), eq(2L), anyInt())).thenReturn(List.of(ball(3), ball(4)));
        when(ballService.page(eq(MATCH), eq(4L), anyInt())).thenReturn(List.of(ball(5)));
        start(0);

        awaitSent(5);

        assertThat(seqsSent()).containsExactly(1L, 2L, 3L, 4L, 5L);
        verify(ballService, timeout(2000)).page(eq(MATCH), eq(5L), anyInt()); // the final, empty page
    }

    // ---- keep-alive and closing ----

    @Test
    void anIdleConnectionIsPingedSoProxiesDoNotDropIt() throws Exception {
        create(ClientSession.LIVE_ONLY, 100, 1);
        startThread();

        verify(ws, timeout(4000).atLeastOnce()).sendMessage(isA(PingMessage.class));
    }

    @Test
    void aSlowFanIsClosedWithServiceOverload() throws Exception {
        start(ClientSession.LIVE_ONLY);

        client.overload();

        verify(ws, timeout(3000)).close(argThat((CloseStatus status) -> status.getCode() == 1013));
    }

    @Test
    void aFanWhoLeavesStopsTheSenderAndTheSocketIsClosedNormally() throws Exception {
        start(ClientSession.LIVE_ONLY);

        client.stop();

        verify(ws, timeout(3000)).close(CloseStatus.NORMAL);
    }
}