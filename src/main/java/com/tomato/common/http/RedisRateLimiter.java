package com.tomato.common.http;

import com.tomato.config.HttpLimitProperties;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * Shared fixed-window rate limiter backed by the existing Redis. The counter lives in Redis
 * under a path and client-address key, so every application instance enforces the same
 * budget. Client identity uses the servlet remote address only; forwarding headers are
 * ignored because they are client-controlled.
 */
@Component
public class RedisRateLimiter {
    private static final DefaultRedisScript<Long> ALLOW = new DefaultRedisScript<>("""
            local n = redis.call('INCR', KEYS[1])
            if n == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[2]) end
            if n > tonumber(ARGV[1]) then return 0 end
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;
    private final HttpLimitProperties limits;

    public RedisRateLimiter(StringRedisTemplate redis, HttpLimitProperties limits) {
        this.redis = redis;
        this.limits = limits;
    }

    /** @return true when the request is inside the configured budget for the window. */
    public boolean allow(String path, String client) {
        Integer limit = limits.rateLimit(path);
        if (limit == null) return true;
        Long decision = redis.execute(ALLOW, List.of(key(path, client)),
                String.valueOf(limit), String.valueOf(limits.rateWindowMs()));
        return decision != null && decision == 1L;
    }

    static String key(String path, String client) {
        return "tomato:ratelimit:" + path + ":" + client;
    }
}
