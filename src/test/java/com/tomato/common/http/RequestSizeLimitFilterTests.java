package com.tomato.common.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.common.exception.ApiException;
import com.tomato.config.HttpLimitProperties;
import jakarta.servlet.ServletInputStream;
import java.io.ByteArrayInputStream;import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RequestSizeLimitFilterTests {
    final HttpLimitProperties limits = new HttpLimitProperties(Map.of(
            "/api/auth/register", 256, "/api/auth/login", 256,
            "/api/payments/webhook", 512, "/api/eval/actors", 256), Map.of(), 60000);
    final HttpLimitErrorWriter errors = new HttpLimitErrorWriter(
            new ObjectMapper().findAndRegisterModules());
    final RequestSizeLimitFilter filter = new RequestSizeLimitFilter(limits, errors);

    MockHttpServletRequest post(String uri, byte[] content) {
        var request = new MockHttpServletRequest("POST", uri);
        request.setContent(content);
        request.addHeader("Content-Length", String.valueOf(content.length));
        request.setContentType("application/json");
        request.setRequestURI(uri);
        return request;
    }

    String envelope(MockHttpServletResponse response) throws java.io.UnsupportedEncodingException {
        return response.getContentAsString();
    }

    @Test void oversizedBodiesAreRejectedBeforeReadingWithTheStandardEnvelope() throws Exception {
        for (String uri : new String[]{"/api/auth/register", "/api/auth/login", "/api/payments/webhook", "/api/eval/actors"}) {
            var request = post(uri, new byte[700]);
            var response = new MockHttpServletResponse();
            var chain = new MockFilterChain();
            filter.doFilter(request, response, chain);
            assertThat(response.getStatus()).isEqualTo(413);
            assertThat(response.getContentType()).isEqualTo("application/json");
            assertThat(envelope(response)).contains("\"success\":false", "\"path\":\"" + uri + "\"",
                    "\"message\":\"Request body is too large\"");
            assertThat(chain.getRequest()).isNull();
        }
    }

    @Test void bodiesWithinTheCapAndUnmappedEndpointsPassThrough() throws Exception {
        var request = post("/api/auth/register", "{\"email\":\"a@b.invalid\"}".getBytes(StandardCharsets.UTF_8));
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(chain.getRequest()).isNotNull();

        var unmapped = post("/api/orders", new byte[700]);
        var unmappedResponse = new MockHttpServletResponse();
        var unmappedChain = new MockFilterChain();
        filter.doFilter(unmapped, unmappedResponse, unmappedChain);
        assertThat(unmappedResponse.getStatus()).isEqualTo(200);
        assertThat(unmappedChain.getRequest()).isNotNull();

        var get = new MockHttpServletRequest("GET", "/api/auth/register");
        get.setContent(new byte[700]);
        get.addHeader("Content-Length", "700");
        var getResponse = new MockHttpServletResponse();
        var getChain = new MockFilterChain();
        filter.doFilter(get, getResponse, getChain);
        assertThat(getChain.getRequest()).isNotNull();
    }

    @Test void countingStreamDeliversExactBytesUnderTheCapAndAbortsBeyondIt() throws Exception {
        byte[] body = "abcdefghij".getBytes(StandardCharsets.UTF_8);
        var stream = new RequestSizeLimitFilter.LimitedServletInputStream(
                new ByteArrayInputStream(body), 4);
        var received = new byte[3];
        assertThat(stream.read(received, 0, 3)).isEqualTo(3);
        assertThat(new String(received, StandardCharsets.UTF_8)).isEqualTo("abc");
        assertThat(stream.read()).isEqualTo('d');
        assertThatThrownBy(stream::read).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.status()).isEqualTo(org.springframework.http.HttpStatus.PAYLOAD_TOO_LARGE));
    }

    @Test void zeroCapAbortsTheFirstByte() {
        var stream = new RequestSizeLimitFilter.LimitedServletInputStream(
                new ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8)), 0);
        assertThatThrownBy(stream::read).isInstanceOf(ApiException.class);
    }
}
