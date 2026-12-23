package com.tomato.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

import static org.assertj.core.api.Assertions.assertThat;

class RedisUrlConfigurationTests {
    @Test
    void redissEnablesTlsWithoutConnecting() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(RedisAutoConfiguration.class))
                .withPropertyValues("spring.data.redis.url=rediss://default:test-password@cache.example.invalid:6379")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var factory = context.getBean(LettuceConnectionFactory.class);
                    assertThat(factory.getClientConfiguration().isUseSsl()).isTrue();
                    assertThat(factory.getStandaloneConfiguration().getHostName()).isEqualTo("cache.example.invalid");
                });
    }
}
