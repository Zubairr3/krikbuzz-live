package com.krikbuzz.live.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

/** The typed-event hub on its own: fake sockets, no Spring, no network. */
class EventHubTest {

    private final ObjectMapper json = new ObjectMapper();
    private final EventHub hub = new EventHub(json);
    private final List<EventSession> joined = new ArrayList<>();

    @AfterEach
    void everyoneLeaves() {
        for (EventSession session : joined) {
            hub.unregister(session);
            session.stop();
        }
    }

    /** A fake socket that records every text frame it is asked to send. */
    private WebSocketSession socket(List<String> received) throws Exception {
        WebSocketSession ws = mock(WebSocketSession.class);
        when(ws.isOpen()).thenReturn(true);
        when(ws.getId()).thenReturn("test-socket");
        doAnswer(call -> {
            if (call.getArgument(0) instanceof TextMessage text) {
                received.add(text.getPayload());
            }
            return null;
        }).when(ws).sendMessage(any());
        return ws;
    }

    private EventSession join(WebSocketSession ws, String matchId, int queueCapacity) {
        EventSession session = new EventSession(ws, matchId, queueCapacity, 60);
        hub.register(session);
        Thread.ofVirtual().start(session);
        joined.add(session);
        return session;
    }

    @Test
    void anEventReachesEveryFanOfThatMatchAndNoOneElse() throws Exception {
        List<String> a1 = new CopyOnWriteArrayList<>();
        List<String> a2 = new CopyOnWriteArrayList<>();
        List<String> b1 = new CopyOnWriteArrayList<>();
        join(socket(a1), "match-a", 100);
        join(socket(a2), "match-a", 100);
        join(socket(b1), "match-b", 100);

        hub.publish("match-a", "chat", Map.of("text", "hello"));
        hub.publish("match-b", "chat", Map.of("text", "other match"));

        await().atMost(Duration.ofSeconds(5)).until(() -> a1.size() == 1 && a2.size() == 1 && !b1.isEmpty());
        assertThat(json.readTree(a1.get(0)).get("data").get("text").asText()).isEqualTo("hello");
        assertThat(json.readTree(a2.get(0)).get("data").get("text").asText()).isEqualTo("hello");
        // Had the first event leaked to match-b it would be queued ahead of its own event.
        assertThat(b1.get(0)).contains("other match");
    }

    @Test
    void everyFrameHasTheTypeMatchIdAndDataShape() throws Exception {
        List<String> received = new CopyOnWriteArrayList<>();
        join(socket(received), "m1", 100);

        hub.publish("m1", "commentary", Map.of("seq", 7, "line", "Four!"));

        await().atMost(Duration.ofSeconds(5)).until(() -> received.size() == 1);
        JsonNode frame = json.readTree(received.get(0));
        assertThat(frame.get("type").asText()).isEqualTo("commentary");
        assertThat(frame.get("matchId").asText()).isEqualTo("m1");
        assertThat(frame.get("data").get("seq").asInt()).isEqualTo(7);
        assertThat(frame.get("data").get("line").asText()).isEqualTo("Four!");
    }

    @Test
    void eventsArriveInTheOrderTheyWerePublished() throws Exception {
        List<String> received = new CopyOnWriteArrayList<>();
        join(socket(received), "m1", 100);

        for (int i = 1; i <= 20; i++) {
            hub.publish("m1", "chat", Map.of("n", i));
        }

        await().atMost(Duration.ofSeconds(5)).until(() -> received.size() == 20);
        for (int i = 0; i < 20; i++) {
            assertThat(json.readTree(received.get(i)).get("data").get("n").asInt()).isEqualTo(i + 1);
        }
    }

    @Test
    void connectionsAreCountedAndPublishingToNobodyIsHarmless() throws Exception {
        hub.publish("empty", "chat", Map.of("text", "nobody is listening")); // must not throw
        assertThat(hub.connections("empty")).isZero();

        EventSession first = join(socket(new CopyOnWriteArrayList<>()), "m1", 100);
        EventSession second = join(socket(new CopyOnWriteArrayList<>()), "m1", 100);
        assertThat(hub.connections("m1")).isEqualTo(2);

        hub.unregister(first);
        assertThat(hub.connections("m1")).isEqualTo(1);
        hub.unregister(second);
        assertThat(hub.connections("m1")).isZero();
    }

    @Test
    void aSlowFanIsClosedAndDoesNotHoldBackTheOthers() throws Exception {
        CountDownLatch neverReleased = new CountDownLatch(1);
        WebSocketSession slow = mock(WebSocketSession.class);
        when(slow.isOpen()).thenReturn(true);
        when(slow.getId()).thenReturn("slow-socket");
        doAnswer(call -> {
            neverReleased.await(); // a client that has stopped reading
            return null;
        }).when(slow).sendMessage(any());

        List<String> fast = new CopyOnWriteArrayList<>();
        join(slow, "m1", 2);
        join(socket(fast), "m1", 100);

        long start = System.nanoTime();
        for (int i = 1; i <= 10; i++) {
            hub.publish("m1", "chat", Map.of("n", i));
        }
        long publishMillis = (System.nanoTime() - start) / 1_000_000;

        assertThat(publishMillis).as("publishing never waits for a fan").isLessThan(1000);
        await().atMost(Duration.ofSeconds(5)).until(() -> fast.size() == 10);
        verify(slow, timeout(5000)).close(argThat(status -> status.getCode() == 1013));
    }
}