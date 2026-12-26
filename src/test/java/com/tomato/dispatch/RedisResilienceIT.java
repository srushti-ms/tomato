package com.tomato.dispatch;

import com.tomato.dispatch.service.DispatchStream;
import com.tomato.tracking.service.RiderGeoStore;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

@Testcontainers
class RedisResilienceIT {
    @Container static final GenericContainer<?> redis=new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);

    @Test void geoAndStreamRecoverAfterTemporaryOutage() {
        var factory=new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(redis.getHost(),redis.getMappedPort(6379)),
                LettuceClientConfiguration.builder().commandTimeout(Duration.ofSeconds(1)).build());
        factory.afterPropertiesSet();
        factory.start();
        try {
            var template=new StringRedisTemplate(factory);
            template.afterPropertiesSet();
            var geo=new RiderGeoStore(template);
            var stream=new DispatchStream(template);
            UUID rider=UUID.randomUUID(), order=UUID.randomUUID();
            geo.put(rider,12.0,77.0,Instant.now());
            stream.publish(order);
            assertThat(geo.nearby(12,77,1)).contains(rider);
            var docker=DockerClientFactory.instance().client();
            docker.pauseContainerCmd(redis.getContainerId()).exec();
            try {
                assertThatThrownBy(() -> geo.nearby(12,77,1)).isInstanceOf(DataAccessException.class);
                assertThatThrownBy(() -> stream.publish(order)).isInstanceOf(DataAccessException.class);
            } finally {
                docker.unpauseContainerCmd(redis.getContainerId()).exec();
            }
            await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
                assertThat(geo.nearby(12,77,1)).contains(rider);
                stream.publish(UUID.randomUUID());
            });
        } finally {
            factory.destroy();
        }
    }
}
