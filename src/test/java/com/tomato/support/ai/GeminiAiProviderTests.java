package com.tomato.support.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

@org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
class GeminiAiProviderTests {
    final ObjectMapper mapper = new ObjectMapper();
    final RestClient.Builder builder = RestClient.builder();
    final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    final GeminiAiProvider provider = new GeminiAiProvider(builder.build(), mapper,
            "test-key", "test-flash", "https://example.invalid");
    final String url = "https://example.invalid/v1beta/models/test-flash:generateContent";

    @Test void parsesGeneratedAnswer() throws Exception {
        String answer = "Your order status is READY.";
        String inner = mapper.writeValueAsString(Map.of("answer", answer));
        String outer = mapper.writeValueAsString(Map.of("candidates", List.of(Map.of("content",
                Map.of("parts", List.of(Map.of("text", inner)))))));
        server.expect(requestTo(url)).andExpect(header("x-goog-api-key", "test-key"))
                .andRespond(withSuccess(outer, MediaType.APPLICATION_JSON));
        assertThat(provider.answer("status", null, Map.of(AiProvider.Topic.STATUS, answer))).isEqualTo(answer);
        server.verify();
    }

    @Test void handlesAuthenticationRateLimitAndUnavailable() {
        for (HttpStatus status : new HttpStatus[]{HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN,
                HttpStatus.TOO_MANY_REQUESTS, HttpStatus.SERVICE_UNAVAILABLE}) {
            var localBuilder = RestClient.builder();
            var mock = MockRestServiceServer.bindTo(localBuilder).build();
            var local = new GeminiAiProvider(localBuilder.build(), mapper, "test-key", "test-flash", "https://example.invalid");
            mock.expect(status == HttpStatus.SERVICE_UNAVAILABLE
                    ? org.springframework.test.web.client.ExpectedCount.times(2)
                    : org.springframework.test.web.client.ExpectedCount.once(), requestTo(url)).andRespond(withStatus(status));
            assertThatThrownBy(() -> local.answer("hello", null, Map.of()))
                    .isInstanceOfSatisfying(SupportProviderException.class, e -> {
                        assertThat(e.status()).isEqualTo(status == HttpStatus.TOO_MANY_REQUESTS
                                ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.SERVICE_UNAVAILABLE);
                        assertThat(e.getMessage()).doesNotContain("test-key");
                    });
            mock.verify();
        }
    }

    @Test void handlesTimeout() {
        server.expect(requestTo(url)).andRespond(request -> { throw new SocketTimeoutException(); });
        assertThatThrownBy(() -> provider.answer("hello", null, Map.of()))
                .isInstanceOfSatisfying(SupportProviderException.class,
                        e -> assertThat(e.status()).isEqualTo(HttpStatus.GATEWAY_TIMEOUT));
        server.verify();
    }

    @Test void summarizesHttpErrorWithoutLoggingProviderMessages(org.springframework.boot.test.system.CapturedOutput output) {
        server.expect(requestTo(url)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":{\"code\":400,\"status\":\"INVALID_ARGUMENT\",\"message\":\"private-test-value\"}}"));
        assertThatThrownBy(() -> provider.answer("private-customer-text", null, Map.of()))
                .isInstanceOf(SupportProviderException.class);
        assertThat(output.getAll()).contains("status=400", "INVALID_ARGUMENT", "rootCause=")
                .doesNotContain("private-test-value", "private-customer-text", "test-key");
        server.verify();
    }

    @Test void handlesMalformedJson() {
        server.expect(requestTo(url)).andRespond(withSuccess("{invalid", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> provider.answer("hello", null, Map.of()))
                .isInstanceOfSatisfying(SupportProviderException.class,
                        e -> assertThat(e.status()).isEqualTo(HttpStatus.BAD_GATEWAY));
        server.verify();
    }

    @Test void handlesMissingConfigurationWithoutCallingProvider() {
        var local = new GeminiAiProvider(builder.build(), mapper, "", "test-flash", "https://example.invalid");
        assertThatThrownBy(() -> local.answer("hello", null, Map.of()))
                .isInstanceOfSatisfying(SupportProviderException.class,
                        e -> assertThat(e.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        server.verify();
    }

    @Test void handlesEmptyAndInvalidResponse() {
        server.expect(requestTo(url)).andRespond(withSuccess("{\"candidates\":[]}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> provider.answer("hello", null, Map.of()))
                .isInstanceOfSatisfying(SupportProviderException.class,
                        e -> assertThat(e.status()).isEqualTo(HttpStatus.BAD_GATEWAY));
        server.verify();
    }
}