package com.tomato.common.http;

import com.tomato.config.HttpLimitProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.dao.DataAccessException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Rate limiting for publicly reachable endpoints. Redis is the shared counter store, so the
 * budget spans every application instance.
 *
 * Redis outage policy, chosen per endpoint and enforced here:
 * - fail-closed on /api/auth/register and /api/eval/actors: anonymous account creation is
 *   not availability-critical and must not run while its abuse budget cannot be enforced;
 *   the client receives the standard 503 envelope.
 * - fail-open on /api/auth/login and /api/payments/webhook: locking every customer out of
 *   authentication, or dropping provider payment events during a cache outage, is worse
 *   than a bounded window without limits; webhook callers are already authenticated by an
 *   HMAC signature over the exact body.
 */
public class RateLimitFilter extends OncePerRequestFilter {
    private static final Set<String> FAIL_CLOSED = Set.of("/api/auth/register", "/api/eval/actors");

    private final HttpLimitProperties limits;
    private final RedisRateLimiter limiter;
    private final HttpLimitErrorWriter errors;

    public RateLimitFilter(HttpLimitProperties limits, RedisRateLimiter limiter, HttpLimitErrorWriter errors) {
        this.limits = limits;
        this.limiter = limiter;
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        if (!"POST".equals(request.getMethod()) || limits.rateLimit(path) == null) {
            chain.doFilter(request, response);
            return;
        }
        try {
            if (!limiter.allow(path, request.getRemoteAddr())) {
                errors.write(request, response, 429, "Too many requests",
                        String.valueOf(Math.max(1, limits.rateWindowMs() / 1000)));
                return;
            }
        } catch (DataAccessException outage) {
            if (FAIL_CLOSED.contains(path)) {
                errors.write(request, response, 503, "A required service is temporarily unavailable", null);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
