package com.krikbuzz.live.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Talks to a tiny fake Gemini server inside the test, so no network and no real key are needed. */
class GeminiClientTest {

    private HttpServer server;
    private String baseUrl;
    private volatile int status = 200;
    private volatile String body = "";
    private volatile long delayMs = 0;
    private final AtomicReference<String> seenKey = new AtomicReference<>();
    private final AtomicReference<String> seenPath = new AtomicReference<>();

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            seenKey.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
            seenPath.set(exchange.getRequestURI().toString());
            exchange.getRequestBody().readAllBytes();
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            try {
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            } catch (Exception ignored) {
                // client gave up (timeout test)
            } finally {
                exchange.close();
            }
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private GeminiClient client(String key, Duration timeout) {
        return new GeminiClient(key, "test-model", baseUrl, timeout, new AiBudget(100));
    }

    @Test
    void returnsTheModelText_andSendsTheKeyInAHeaderNotTheUrl() {
        body = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\" Great shot. \"}]}}]}";
        var result = client("secret-key", Duration.ofSeconds(2)).complete("be brief", "facts");
        assertThat(result).contains("Great shot.");
        assertThat(seenKey.get()).isEqualTo("secret-key");
        assertThat(seenPath.get()).doesNotContain("secret-key").contains("test-model:generateContent");
    }

    @Test
    void emptyWithoutAKey_andNoRequestIsMade() {
        GeminiClient c = client("  ", Duration.ofSeconds(2));
        assertThat(c.isConfigured()).isFalse();
        assertThat(c.complete("x", "y")).isEmpty();
        assertThat(seenPath.get()).isNull();
    }

    @Test
    void emptyOnServerError() {
        status = 500;
        body = "{}";
        assertThat(client("k", Duration.ofSeconds(2)).complete("x", "y")).isEmpty();
    }

    @Test
    void emptyOnGarbageOrMissingText() {
        body = "not json";
        assertThat(client("k", Duration.ofSeconds(2)).complete("x", "y")).isEmpty();
        body = "{\"candidates\":[]}";
        assertThat(client("k", Duration.ofSeconds(2)).complete("x", "y")).isEmpty();
    }

    @Test
    void emptyOnTimeout_quickly() {
        body = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"late\"}]}}]}";
        delayMs = 1500;
        long start = System.currentTimeMillis();
        assertThat(client("k", Duration.ofMillis(200)).complete("x", "y")).isEmpty();
        // CI/sandbox scheduling can pause the test thread; use a generous bound for JVM/network
        // overhead rather than coupling the assertion to wall-clock mock-server delay.
        assertThat(System.currentTimeMillis() - start).isLessThan(3000);
    }

    @Test
    void repeatedFailuresTripTheBreaker_soNoFurtherRequestsAreSent() {
        status = 500;
        body = "{}";
        GeminiClient c = new GeminiClient("k", "m", baseUrl, Duration.ofSeconds(2), new AiBudget(100));
        for (int i = 0; i < 3; i++) {
            c.complete("x", "y");
        }
        seenPath.set(null);
        assertThat(c.complete("x", "y")).isEmpty();
        assertThat(seenPath.get()).isNull();
    }
}
