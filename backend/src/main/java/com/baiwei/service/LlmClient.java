package com.baiwei.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

/**
 * Minimal OpenAI-compatible chat client (DeepSeek by default; Qwen/OpenAI/etc.
 * work by changing AI_BASE_URL + AI_MODEL). No extra dependency: JDK HttpClient
 * + Jackson (already on the classpath via spring-boot-starter-web).
 *
 * The API key comes only from the AI_API_KEY environment variable and is never
 * logged or persisted. When no key is configured, or a call fails/times out,
 * {@link #chat} returns empty and callers degrade to the rule engine.
 */
@Component
public class LlmClient {
    private static final Logger log = LoggerFactory.getLogger(LlmClient.class);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);

    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    public LlmClient(@Value("${baiwei.ai.api-key:}") String apiKey,
                     @Value("${baiwei.ai.base-url:https://api.deepseek.com}") String baseUrl,
                     @Value("${baiwei.ai.model:deepseek-chat}") String model) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        String b = (baseUrl == null || baseUrl.isBlank()) ? "https://api.deepseek.com" : baseUrl.trim();
        this.baseUrl = b.endsWith("/") ? b.substring(0, b.length() - 1) : b;
        this.model = (model == null || model.isBlank()) ? "deepseek-chat" : model.trim();
        log.info("AI assistant: {}", enabled()
                ? "LLM enabled (model=" + this.model + ", base-url=" + this.baseUrl + "), rule engine as fallback"
                : "no AI_API_KEY configured, using rule engine only");
    }

    public boolean enabled() {
        return !apiKey.isBlank();
    }

    public String model() {
        return model;
    }

    /**
     * One chat completion. Returns the assistant text, or empty on any failure
     * (no key, non-200, timeout, malformed response) so callers can degrade.
     */
    public Optional<String> chat(String systemPrompt, String userPrompt) {
        if (!enabled()) return Optional.empty();
        try {
            ObjectNode body = mapper.createObjectNode();
            body.put("model", model);
            body.put("temperature", 0.3);
            body.put("max_tokens", 800); // bound output cost per call
            ArrayNode messages = body.putArray("messages");
            messages.addObject().put("role", "system").put("content", systemPrompt);
            messages.addObject().put("role", "user").put("content", userPrompt);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/chat/completions"))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(
                            mapper.writeValueAsString(body), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> resp = http.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200) {
                log.warn("LLM call failed: HTTP {} (degrading to rule engine)", resp.statusCode());
                return Optional.empty();
            }
            JsonNode content = mapper.readTree(resp.body())
                    .path("choices").path(0).path("message").path("content");
            if (!content.isTextual() || content.asText().isBlank()) {
                log.warn("LLM returned empty/malformed content (degrading to rule engine)");
                return Optional.empty();
            }
            return Optional.of(content.asText().trim());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("LLM call interrupted (degrading to rule engine)");
            return Optional.empty();
        } catch (Exception e) {
            // Timeout, DNS, TLS, JSON errors etc. Never include the key or body.
            log.warn("LLM call error: {} (degrading to rule engine)", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }
}
