package com.tomato.evaluation;

import com.tomato.tracking.dto.LocationResponse;
import com.tomato.tracking.service.RiderGeoStore;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Redis failures during actor creation must not leave partial actors behind. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class EvaluationFailureIT {
    @Container static final PostgreSQLContainer<?> postgres=new PostgreSQLContainer<>(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));
    @Container static final GenericContainer<?> redis=new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url",postgres::getJdbcUrl);
        r.add("spring.datasource.username",postgres::getUsername);
        r.add("spring.datasource.password",postgres::getPassword);
        r.add("spring.flyway.url",postgres::getJdbcUrl);
        r.add("spring.flyway.user",postgres::getUsername);
        r.add("spring.flyway.password",postgres::getPassword);
        r.add("spring.data.redis.url",() -> "redis://"+redis.getHost()+":"+redis.getMappedPort(6379));
        r.add("tomato.jwt.secret",() -> UUID.randomUUID().toString()+UUID.randomUUID());
        r.add("tomato.admin.email",() -> "");
        r.add("tomato.admin.password",() -> "");
        r.add("tomato.dispatch.worker-enabled",() -> "false");
        r.add("tomato.rider.stale-check-ms",() -> "3600000");
        r.add("app.evaluator.enabled",() -> "true");
    }
    static final String BODY = """
        {"riders":2,"restaurants":1,"customers":1,"near":{"lat":12.9716,"lng":77.5946},"rider_capacity":2}
        """;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    com.tomato.support.ai.AiProvider supportAi;
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    RiderGeoStore geo;

    @Test void redisFailureRollsBackUsersAndCleansGeoMembers() throws Exception {
        var puts=new AtomicInteger();
        when(geo.put(ArgumentMatchers.any(UUID.class),ArgumentMatchers.anyDouble(),ArgumentMatchers.anyDouble(),
                ArgumentMatchers.any(Instant.class))).thenAnswer(inv -> {
            if (puts.incrementAndGet() == 2)
                throw new RedisConnectionFailureException("redis unavailable");
            return new LocationResponse(inv.getArgument(0),inv.getArgument(1,Double.class),
                    inv.getArgument(2,Double.class),inv.getArgument(3,Instant.class));
        });
        MvcResult result=mvc.perform(post("/api/eval/actors").contentType(MediaType.APPLICATION_JSON).content(BODY))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.message").value("Evaluation actors could not be initialized"))
            .andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain("Bearer");
        assertThat(jdbc.queryForObject("select count(*) from users where email like 'eval-%'",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from rider_profiles p join users u on u.id=p.user_id where u.email like 'eval-%'",
                Integer.class)).isZero();
        // Both rider profiles registered before the failure are cleaned from Redis GEO.
        verify(geo, times(2)).removeFromGeo(ArgumentMatchers.any(UUID.class));
    }
}
