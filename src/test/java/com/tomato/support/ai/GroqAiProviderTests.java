package com.tomato.support.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.SocketTimeoutException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class GroqAiProviderTests {
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final ObjectMapper mapper = new ObjectMapper();
    private final GroqAiProvider provider = new GroqAiProvider(builder.build(), mapper,
            "test-key", "test/model", "https://example.invalid/openai/v1/");
    private final String url = "https://example.invalid/openai/v1/chat/completions";

    @Test void sendsChatCompletionAndParsesAnswer() throws Exception {
        String content = mapper.writeValueAsString(Map.of("answer", "Your order status is READY."));
        String response = mapper.writeValueAsString(Map.of("choices", java.util.List.of(
                Map.of("message", Map.of("content", content)))));
        server.expect(requestTo(url))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andExpect(jsonPath("$.model").value("test/model"))
                .andExpect(jsonPath("$.messages[0].role").value("system"))
                .andExpect(jsonPath("$.messages[1].role").value("user"))
                .andExpect(jsonPath("$.response_format.type").value("json_object"))
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));
        assertThat(provider.answer("status", null, Map.of(AiProvider.Topic.STATUS, "Your order status is READY.")))
                .isEqualTo("Your order status is READY.");
        server.verify();
    }

    @Test void groundedSupportAnswerWorksThroughGroq() throws Exception {
        String answer="Tomato lets you browse restaurant menus, place orders, pay and track delivery in the app.";
        String response=mapper.writeValueAsString(Map.of("choices",java.util.List.of(
                Map.of("message",Map.of("content",mapper.writeValueAsString(Map.of("answer",answer)))))));
        server.expect(requestTo(url)).andRespond(withSuccess(response,MediaType.APPLICATION_JSON));
        var support=new com.tomato.support.service.SupportService(
                org.mockito.Mockito.mock(com.tomato.order.service.OrderService.class),
                org.mockito.Mockito.mock(com.tomato.tracking.service.TrackingReplayService.class),
                java.util.Optional.of(provider));
        var customer=new com.tomato.auth.security.TomatoPrincipal(java.util.UUID.randomUUID(),
                "test@example.invalid",com.tomato.user.entity.Role.CUSTOMER);
        assertThat(support.chat(customer,new com.tomato.support.dto.SupportDtos.ChatRequest("Hello",null)).answer())
                .isEqualTo(answer);
        server.verify();
    }
    @Test void mapsHttpFailures() {
        for (HttpStatus status : new HttpStatus[]{HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN,
                HttpStatus.TOO_MANY_REQUESTS, HttpStatus.INTERNAL_SERVER_ERROR, HttpStatus.SERVICE_UNAVAILABLE}) {
            var localBuilder = RestClient.builder();
            var mock = MockRestServiceServer.bindTo(localBuilder).build();
            var local = new GroqAiProvider(localBuilder.build(), mapper, "test-key", "test/model", "https://example.invalid/openai/v1");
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

    @Test void rejectsMalformedAndEmptyResponses() {
        for (String response : new String[]{"", "{invalid", "{\"choices\":[]}",
                "{\"choices\":[{\"message\":{\"content\":\"\"}}]}",
                "{\"choices\":[{\"message\":{\"content\":\"not json\"}}]}"}) {
            var localBuilder = RestClient.builder();
            var mock = MockRestServiceServer.bindTo(localBuilder).build();
            var local = new GroqAiProvider(localBuilder.build(), mapper, "test-key", "test/model", "https://example.invalid/openai/v1");
            mock.expect(requestTo(url)).andRespond(withSuccess(response, MediaType.APPLICATION_JSON));
            assertThatThrownBy(() -> local.answer("hello", null, Map.of()))
                    .isInstanceOfSatisfying(SupportProviderException.class,
                            e -> assertThat(e.status()).isEqualTo(HttpStatus.BAD_GATEWAY));
            mock.verify();
        }
    }
}