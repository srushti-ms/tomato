package com.tomato.common.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.config.HttpLimitProperties;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.assertThat;

class RateLimitFilterTests {
    final HttpLimitProperties limits = new HttpLimitProperties(Map.of(), Map.of(
            "/api/auth/register", 3, "/api/auth/login", 3,
            "/api/payments/webhook", 3, "/api/eval/actors", 3), 60000);

    // A controllable stand-in for the shared limiter; the real Redis interaction is
    // covered by RedisRateLimiterTests and the integration suites.
    static final class StubLimiter extends RedisRateLimiter {
        boolean decision = true;
        RuntimeException failure;

        StubLimiter() { super(null, null); }

        @Override
        public boolean allow(String path, String client) {
            if (failure != null) throw failure;
            return decision;
        }
    }

    final StubLimiter limiter = new StubLimiter();
    final RateLimitFilter filter = new RateLimitFilter(limits, limiter,
            new HttpLimitErrorWriter(new ObjectMapper().findAndRegisterModules()));

    MockHttpServletRequest post(String uri) {
        var request = new MockHttpServletRequest("POST", uri);
        request.setRemoteAddr("10.1.2.3");
        request.setRequestURI(uri);
        return request;
    }

    @Test void throttledRequestsReceive429WithEnvelopeAndRetryAfter() throws Exception {
        limiter.decision = false;
        var request = post("/api/auth/register");
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isEqualTo("60");
        assertThat(response.getContentType()).isEqualTo("application/json");
        assertThat(response.getContentAsString()).contains("\"success\":false",
                "\"message\":\"Too many requests\"", "\"path\":\"/api/auth/register\"");
        assertThat(chain.getRequest()).isNull();
    }

    @Test void allowedRequestsProceed() throws Exception {
        limiter.decision = true;
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();
        filter.doFilter(post("/api/auth/login"), response, chain);
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test void redisOutagesFailClosedForAccountCreationAndFailOpenForLoginAndWebhooks() throws Exception {
        limiter.failure = new RedisConnectionFailureException("down");
        for (String uri : new String[]{"/api/auth/register", "/api/eval/actors"}) {
            var response = new MockHttpServletResponse();
            var chain = new MockFilterChain();
            filter.doFilter(post(uri), response, chain);
            assertThat(response.getStatus()).isEqualTo(503);
            assertThat(response.getContentAsString()).contains("\"success\":false",
                    "\"message\":\"A required service is temporarily unavailable\"", "\"" + uri + "\"");
            assertThat(chain.getRequest()).isNull();
        }
        limiter.failure = new DataAccessResourceFailureException("down");
        for (String uri : new String[]{"/api/auth/login", "/api/payments/webhook"}) {
            var response = new MockHttpServletResponse();
            var chain = new MockFilterChain();
            filter.doFilter(post(uri), response, chain);
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(chain.getRequest()).isNotNull();
        }
    }

    @Test void nonPostRequestsBypassTheLimiterEntirely() throws Exception {
        var request = new MockHttpServletRequest("GET", "/api/auth/register");
        request.setRequestURI("/api/auth/register");
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        assertThat(chain.getRequest()).isNotNull();
    }
}
