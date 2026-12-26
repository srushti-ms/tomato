package com.tomato.evaluation;

import com.tomato.user.repository.UserRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** A failing persistence layer must fail the whole actor request instead of half of it. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class EvaluationDatabaseFailureIT {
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
        {"riders":1,"restaurants":1,"customers":1,"near":{"lat":12.9716,"lng":77.5946},"rider_capacity":2}
        """;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    com.tomato.support.ai.AiProvider supportAi;
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    UserRepository users;

    @Test void databaseFailureFailsTheWholeRequestWithoutPersistingActors() throws Exception {
        when(users.findByEmail(ArgumentMatchers.anyString())).thenReturn(Optional.empty());
        when(users.saveAndFlush(ArgumentMatchers.any()))
                .thenThrow(new DataAccessResourceFailureException("db unavailable"));
        mvc.perform(post("/api/eval/actors").contentType(MediaType.APPLICATION_JSON).content(BODY))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.message").value("Evaluation actors could not be initialized"));
        assertThat(jdbc.queryForObject("select count(*) from users where email like 'eval-%'",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from rider_profiles p join users u on u.id=p.user_id where u.email like 'eval-%'",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from restaurant_profiles p join users u on u.id=p.user_id where u.email like 'eval-%'",
                Integer.class)).isZero();
    }
}
