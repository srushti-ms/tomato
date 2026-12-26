package com.tomato.common.http;

import com.tomato.config.HttpLimitProperties;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class RedisRateLimiterTests {
    final HttpLimitProperties limits = new HttpLimitProperties(Map.of(), Map.of("/api/auth/register", 5), 60000);
    final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    final RedisRateLimiter limiter = new RedisRateLimiter(redis, limits);

    void decision(Long value) {
        doReturn(value).when(redis).execute(any(RedisScript.class), anyList(), eq("5"), eq("60000"));
    }

    @Test void consultsTheSharedCounterWithPathAndClientKey() {
        decision(1L);
        assertThat(limiter.allow("/api/auth/register", "10.0.0.7")).isTrue();
        decision(0L);
        assertThat(limiter.allow("/api/auth/register", "10.0.0.7")).isFalse();
        decision(null);
        assertThat(limiter.allow("/api/auth/register", "10.0.0.7")).isFalse();
        assertThat(limiter.allow("/api/orders", "10.0.0.7")).isTrue();
        verify(redis, org.mockito.Mockito.times(3)).execute(any(RedisScript.class), anyList(), eq("5"), eq("60000"));
    }

    @Test void keysContainThePathAndClientAddress() {
        assertThat(RedisRateLimiter.key("/api/eval/actors", "127.0.0.1"))
                .isEqualTo("tomato:ratelimit:/api/eval/actors:127.0.0.1");
        assertThat(RedisRateLimiter.key("/api/auth/login", UUID.randomUUID().toString()))
                .startsWith("tomato:ratelimit:/api/auth/login:");
    }
}
