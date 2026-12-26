package com.tomato.evaluation;

import com.tomato.auth.security.JwtService;
import com.tomato.auth.service.AuthService;
import com.tomato.auth.dto.RegisterRequest;
import com.tomato.user.entity.Role;
import com.tomato.user.repository.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** The evaluator feature is disabled by default: app.evaluator.enabled is absent here. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class EvaluationDisabledIT {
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
    }
    static final String BODY = """
        {"riders":1,"restaurants":1,"customers":1,"near":{"lat":12.9716,"lng":77.5946},"rider_capacity":2}
        """;

    @Autowired MockMvc mvc;
    @Autowired AuthService auth;
    @Autowired JwtService jwt;
    @Autowired UserRepository users;

    @Test void disabledFeatureAnswersNotFoundAnonymouslyAndAuthenticated() throws Exception {
        mvc.perform(post("/api/eval/actors").contentType(MediaType.APPLICATION_JSON).content(BODY))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.message").value("Resource not found"))
            .andExpect(jsonPath("$.path").value("/api/eval/actors"));
        var customer=auth.register(new RegisterRequest(UUID.randomUUID()+"@example.invalid","SecurePass123!",
                Role.CUSTOMER.name(),null,null,null,null,null));
        String token=jwt.generate(users.findById(customer.id()).orElseThrow());
        mvc.perform(post("/api/eval/actors").contentType(MediaType.APPLICATION_JSON).content(BODY)
                .header("Authorization","Bearer "+token))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.message").value("Resource not found"));
    }

    @Test void disabledFeatureStillProtectsEveryOtherEndpoint() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        // JWT validation is not weakened on the anonymous path either.
        mvc.perform(post("/api/eval/actors").contentType(MediaType.APPLICATION_JSON).content(BODY)
                .header("Authorization","Bearer invalid"))
            .andExpect(status().isUnauthorized());
    }
}
