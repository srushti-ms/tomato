package com.tomato.config;

import com.tomato.auth.dto.RegisterRequest;
import com.tomato.auth.service.AuthService;
import com.tomato.common.http.RedisRateLimiter;
import com.tomato.user.entity.Role;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Redis-backed anonymous-endpoint budgets are shared across instances and outage-safe. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class RateLimitIT {
    @Container static final PostgreSQLContainer<?> postgres=new PostgreSQLContainer<>(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));
    @Container static final GenericContainer<?> redis=new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);
    static final String SECRET=UUID.randomUUID().toString()+UUID.randomUUID();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url",postgres::getJdbcUrl);
        r.add("spring.datasource.username",postgres::getUsername);
        r.add("spring.datasource.password",postgres::getPassword);
        r.add("spring.flyway.url",postgres::getJdbcUrl);
        r.add("spring.flyway.user",postgres::getUsername);
        r.add("spring.flyway.password",postgres::getPassword);
        r.add("spring.data.redis.url",() -> "redis://"+redis.getHost()+":"+redis.getMappedPort(6379));
        r.add("spring.data.redis.connect-timeout",() -> "200ms");
        r.add("spring.data.redis.timeout",() -> "200ms");
        r.add("tomato.jwt.secret",() -> SECRET);
        r.add("tomato.admin.email",() -> "");
        r.add("tomato.admin.password",() -> "");
        r.add("tomato.dispatch.worker-enabled",() -> "false");
        r.add("tomato.rider.stale-check-ms",() -> "3600000");
        r.add("app.evaluator.enabled",() -> "true");
        r.add("tomato.http.rate-limits[/api/auth/register]",() -> "3");
        r.add("tomato.http.rate-limits[/api/auth/login]",() -> "3");
        r.add("tomato.http.rate-limits[/api/eval/actors]",() -> "3");
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AuthService auth;
    @Autowired HttpLimitProperties limits;

    static RequestPostProcessor from(String remote) {
        return request -> { request.setRemoteAddr(remote); return request; };
    }

    String registerBody(String email) {
        return "{\"email\":\"" + email + "\",\"password\":\"SecurePass123!\",\"role\":\"CUSTOMER\"}";
    }

    @Test void registerThresholdsReturn429AfterTheConfiguredAttempts() throws Exception {
        for (int attempt = 1; attempt <= 3; attempt++)
            mvc.perform(post("/api/auth/register").with(from("10.0.0.1")).contentType(MediaType.APPLICATION_JSON)
                    .content(registerBody("rl-a-" + attempt + "-" + UUID.randomUUID() + "@rate.invalid")))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/auth/register").with(from("10.0.0.1")).contentType(MediaType.APPLICATION_JSON)
                .content(registerBody("rl-a-fourth-" + UUID.randomUUID() + "@rate.invalid")))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.message").value("Too many requests"))
            .andExpect(jsonPath("$.path").value("/api/auth/register"));
        assertThat(jdbc.queryForObject("select count(*) from users where email like 'rl-a-%'",Integer.class)).isEqualTo(3);
    }

    @Test void loginThresholdsReturn429AfterTheConfiguredAttempts() throws Exception {
        auth.register(new RegisterRequest("rl-b-login-" + UUID.randomUUID() + "@rate.invalid",
                "SecurePass123!",Role.CUSTOMER.name(),null,null,null,null,null));
        for (int attempt = 1; attempt <= 3; attempt++)
            mvc.perform(post("/api/auth/login").with(from("10.0.0.2")).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"nobody-" + attempt + "@rate.invalid\",\"password\":\"WrongPass123!\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").with(from("10.0.0.2")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"nobody-fourth@rate.invalid\",\"password\":\"WrongPass123!\"}"))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.message").value("Too many requests"));
    }

    @Test void evaluatorThresholdsReturn429AfterTheConfiguredAttempts() throws Exception {
        for (int attempt = 1; attempt <= 3; attempt++)
            mvc.perform(post("/api/eval/actors").with(from("10.0.0.3")).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"riders\":0,\"restaurants\":0,\"customers\":0,"
                            + "\"near\":{\"lat\":12.9716,\"lng\":77.5946},\"rider_capacity\":2}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/eval/actors").with(from("10.0.0.3")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"riders\":0,\"restaurants\":0,\"customers\":0,"
                        + "\"near\":{\"lat\":12.9716,\"lng\":77.5946},\"rider_capacity\":2}"))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.path").value("/api/eval/actors"));
    }

    @Test void aSecondApplicationInstanceSharesTheSameRedisBudget() throws Exception {
        var factory=new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(redis.getHost(),redis.getMappedPort(6379)),
                LettuceClientConfiguration.builder().commandTimeout(Duration.ofSeconds(2)).build());
        factory.afterPropertiesSet();
        factory.start();
        try {
            var template=new StringRedisTemplate(factory);
            template.afterPropertiesSet();
            var otherInstance=new RedisRateLimiter(template,limits);
            for (int attempt = 1; attempt <= 3; attempt++)
                assertThat(otherInstance.allow("/api/eval/actors","10.0.0.4")).isTrue();
            assertThat(otherInstance.allow("/api/eval/actors","10.0.0.4")).isFalse();
            mvc.perform(post("/api/eval/actors").with(from("10.0.0.4")).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"riders\":1,\"restaurants\":1,\"customers\":1,"
                            + "\"near\":{\"lat\":12.9716,\"lng\":77.5946},\"rider_capacity\":2}"))
                .andExpect(status().isTooManyRequests());
        } finally { factory.destroy(); }
    }

    @Test void redisOutageFailsClosedForAccountCreationAndOpenForLogin() throws Exception {
        var docker=DockerClientFactory.instance().client();
        docker.pauseContainerCmd(redis.getContainerId()).exec();
        try {
            mvc.perform(post("/api/auth/register").with(from("10.0.0.5")).contentType(MediaType.APPLICATION_JSON)
                    .content(registerBody("rl-z-outage-" + UUID.randomUUID() + "@rate.invalid")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("A required service is temporarily unavailable"))
                .andExpect(jsonPath("$.path").value("/api/auth/register"));
            mvc.perform(post("/api/auth/login").with(from("10.0.0.6")).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"anyone@rate.invalid\",\"password\":\"WrongPass123!\"}"))
                .andExpect(status().isUnauthorized());
        } finally {
            docker.unpauseContainerCmd(redis.getContainerId()).exec();
        }
        // Redis reconnection after the outage is retried until the budget works again.
        org.assertj.core.api.Assertions.assertThatCode(() -> {
            for (int attempt = 0; attempt < 10; attempt++) {
                var result=mvc.perform(post("/api/auth/register").with(from("10.0.0.7"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("rl-c-recovered-" + UUID.randomUUID() + "@rate.invalid"))).andReturn();
                if (result.getResponse().getStatus() == 201) return;
                Thread.sleep(500);
            }
            throw new IllegalStateException("registration did not recover after the Redis outage");
        }).doesNotThrowAnyException();
    }
}
