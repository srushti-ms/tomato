package com.tomato.support.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.support.dto.SupportDtos.OrderContext;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

public class GroqAiProvider implements AiProvider {
    private static final Logger log = LoggerFactory.getLogger(GroqAiProvider.class);
    private final RestClient client;
    private final ObjectMapper mapper;
    private final String key;
    private final String model;
    private final String baseUrl;

    public GroqAiProvider(RestClient client, ObjectMapper mapper, String key, String model, String baseUrl) {
        this.client = client;
        this.mapper = mapper;
        this.key = key;
        this.model = model;
        this.baseUrl = baseUrl;
    }

    @Override
    public String answer(String message, OrderContext context, Map<Topic, String> facts) {
        return ProviderRetry.call(() -> request(message, context, facts));
    }

    private String request(String message, OrderContext context, Map<Topic, String> facts) {
        if (key == null || key.isBlank() || model == null || model.isBlank() || baseUrl == null || baseUrl.isBlank())
            throw unavailable();
        try {
            String input = mapper.writeValueAsString(Map.of("message", message, "facts", facts));
            var body = Map.of("model", model, "stream", false,
                    "response_format", Map.of("type", "json_object"),
                    "messages", List.of(Map.of("role", "system", "content", GeminiAiProvider.INSTRUCTION),
                            Map.of("role", "user", "content", input)));
            String response = client.post().uri(baseUrl.replaceAll("/+$", "") + "/chat/completions")
                    .header("Authorization", "Bearer " + key).body(body).retrieve().body(String.class);
            if (response == null || response.isBlank()) throw invalid();
            JsonNode root = mapper.readTree(response);
            JsonNode content = root == null ? null : root.path("choices").path(0).path("message").path("content");
            if (content == null || !content.isTextual() || content.asText().isBlank()) throw invalid();
            JsonNode result = mapper.readTree(content.asText());
            String answer = result == null ? "" : result.path("answer").asText("");
            if (answer.isBlank() || answer.length() > 6000) throw invalid();
            return answer.strip();
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            log.warn("Groq HTTP failure status={}", status);
            if (status == 429) throw new SupportProviderException(HttpStatus.TOO_MANY_REQUESTS,
                    "Support is busy. Please try again later.");
            if (status == 502 || status == 503 || status == 504)
                throw new SupportProviderException(HttpStatus.SERVICE_UNAVAILABLE, "AI support is currently unavailable.", true);
            throw unavailable();
        } catch (ResourceAccessException e) {
            log.warn("Groq transport failure exception={}", e.getClass().getName());
            for (Throwable cause = e; cause != null; cause = cause.getCause())
                if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException)
                    throw new SupportProviderException(HttpStatus.GATEWAY_TIMEOUT, "Support request timed out.");
            throw unavailable();
        } catch (IOException | IllegalArgumentException e) {
            log.warn("Groq response format failure exception={}", e.getClass().getName());
            throw invalid();
        } catch (RestClientException e) {
            log.warn("Groq client failure exception={}", e.getClass().getName());
            throw unavailable();
        }
    }

    private static SupportProviderException unavailable() {
        return new SupportProviderException(HttpStatus.SERVICE_UNAVAILABLE, "AI support is currently unavailable.");
    }
    private static SupportProviderException invalid() {
        return new SupportProviderException(HttpStatus.BAD_GATEWAY, "AI support returned an invalid response.");
    }
}