package com.krikbuzz.live.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Google Gemini over plain REST, using the JDK's own HttpClient (no extra dependency).
 *
 * <p>The API key comes from the environment only and travels in a request header, never in the URL,
 * and is never logged. Every failure (no key, over budget, timeout, bad status, bad JSON) becomes
 * {@code Optional.empty()}.
 */
@Component
public class GeminiClient implements AiClient {

    private static final Logger log = LoggerFactory.getLogger(GeminiClient.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final Duration timeout;
    private final AiBudget budget;
    private final HttpClient http;

    @Autowired
    public GeminiClient(@Value("${app.ai.gemini.api-key:}") String apiKey,
                        @Value("${app.ai.gemini.model:gemini-2.5-flash}") String model,
                        @Value("${app.ai.gemini.base-url:https://generativelanguage.googleapis.com}") String baseUrl,
                        @Value("${app.ai.timeout-ms:3000}") long timeoutMs,
                        @Value("${app.ai.max-calls-per-minute:10}") int maxCallsPerMinute) {
        this(apiKey, model, baseUrl, Duration.ofMillis(timeoutMs), new AiBudget(maxCallsPerMinute));
    }

    GeminiClient(String apiKey, String model, String baseUrl, Duration timeout, AiBudget budget) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.timeout = timeout;
        this.budget = budget;
        this.http = HttpClient.newBuilder().connectTimeout(timeout).build();
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isEmpty();
    }

    @Override
    public Optional<String> complete(String instruction, String input) {
        if (!isConfigured() || !budget.tryAcquire()) {
            return Optional.empty();
        }
        try {
            Map<String, Object> body = Map.of(
                    "systemInstruction", Map.of("parts", List.of(Map.of("text", instruction))),
                    "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", input)))),
                    "generationConfig", Map.of("temperature", 0.4, "maxOutputTokens", 120));
            HttpRequest request = HttpRequest.newBuilder(
                            URI.create(baseUrl + "/v1beta/models/" + model + ":generateContent"))
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .header("x-goog-api-key", apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                budget.recordFailure();
                log.warn("AI provider answered HTTP {}", response.statusCode());
                return Optional.empty();
            }
            JsonNode text = JSON.readTree(response.body()).path("candidates").path(0).path("content")
                    .path("parts").path(0).path("text");
            if (!text.isTextual() || text.asText().isBlank()) {
                budget.recordFailure();
                return Optional.empty();
            }
            budget.recordSuccess();
            return Optional.of(text.asText().trim());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            budget.recordFailure();
            log.warn("AI call failed: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }
}