package com.tomato.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.auth.service.AdminSeeder;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class TomatoInfrastructureIT {
    private static final String PASSWORD = "SecurePass123!";
    private static final String TEST_SECRET = UUID.randomUUID().toString() + UUID.randomUUID();
    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));
    @Container
    static final GenericContainer<?> redis = new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", postgres::getJdbcUrl);
        r.add("spring.datasource.username", postgres::getUsername);
        r.add("spring.datasource.password", postgres::getPassword);
        r.add("spring.data.redis.url", () -> "redis://" + redis.getHost() + ":" + redis.getMappedPort(6379));
        r.add("spring.flyway.url", postgres::getJdbcUrl);
        r.add("spring.flyway.user", postgres::getUsername);
        r.add("spring.flyway.password", postgres::getPassword);
        r.add("tomato.jwt.secret", () -> TEST_SECRET);
        r.add("tomato.admin.email", () -> "seed-admin@example.com");
        r.add("tomato.admin.password", () -> "SeedPassword123!");
    }
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redisTemplate;
    @Autowired PasswordEncoder passwords;
    @Autowired JwtEncoder encoder;
    @Autowired AdminSeeder seeder;

    @Test void contextLoads() {}
    @Test void connectsToPostgresAndRunsFlyway() {
        assertThat(jdbc.queryForObject("SELECT 1", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT success FROM flyway_schema_history WHERE version='2'", Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_available_extensions WHERE name='postgis'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_extension WHERE extname='postgis'", Integer.class)).isEqualTo(1);
    }
    @Test void connectsToRedis() {
        assertThat(redisTemplate.execute((org.springframework.data.redis.core.RedisCallback<String>)
                c -> c.ping())).isEqualTo("PONG");
    }
    private String body(Object value) throws Exception { return json.writeValueAsString(value); }
    private JsonNode register(String email, String role) throws Exception {
        var result = mvc.perform(post("/api/auth/register").contentType("application/json")
                .content(body(Map.of("email",email,"password",PASSWORD,"role",role))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.password").doesNotExist()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("data");
    }
    private String login(String email, String password) throws Exception {
        var result = mvc.perform(post("/api/auth/login").contentType("application/json")
                .content(body(Map.of("email",email,"password",password))))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("data").path("token").asText();
    }
    @Test void customerRegistrationAndPasswordHash() throws Exception {
        var user=register(" Customer@Example.com ","CUSTOMER");
        assertThat(user.path("email").asText()).isEqualTo("customer@example.com");
        assertThat(user.path("role").asText()).isEqualTo("CUSTOMER");
        String hash=jdbc.queryForObject("SELECT l.password_hash FROM login_info l JOIN users u ON l.user_id=u.id WHERE u.email=?",
                String.class,"customer@example.com");
        assertThat(hash).isNotEqualTo(PASSWORD).startsWith("$2");
        assertThat(passwords.matches(PASSWORD,hash)).isTrue();
        assertThat(jdbc.queryForObject("SELECT role FROM users WHERE email='customer@example.com'",Integer.class)).isEqualTo(1);
    }
    @Test void restaurantProfileCreated() throws Exception {
        register("restaurant@example.com","RESTAURANT");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM restaurant_profiles p JOIN users u ON p.user_id=u.id WHERE u.email=?",
                Integer.class,"restaurant@example.com")).isEqualTo(1);
    }
    @Test void riderProfileCreated() throws Exception {
        register("rider@example.com","RIDER");
        assertThat(jdbc.queryForObject("SELECT capacity FROM rider_profiles p JOIN users u ON p.user_id=u.id WHERE u.email=?",
                Integer.class,"rider@example.com")).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT available FROM rider_profiles p JOIN users u ON p.user_id=u.id WHERE u.email=?",
                Boolean.class,"rider@example.com")).isTrue();
    }
    @Test void rejectsAdminAndInvalidInput() throws Exception {
        for (var fields : java.util.List.of(
                Map.of("role","ADMIN"), Map.of("role","UNKNOWN"), Map.of("role","CUSTOMER","latitude",91),
                Map.of("role","CUSTOMER","password","weak"), Map.of("role","CUSTOMER","email","invalid"))) {
            var request=new java.util.HashMap<String,Object>(Map.of("email","invalid-test@example.com","password",PASSWORD));
            request.putAll(fields);
            mvc.perform(post("/api/auth/register").contentType("application/json").content(body(request)))
                    .andExpect(status().is(fields.get("role").equals("ADMIN") ? 403 : 400));
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email='invalid-test@example.com'",Integer.class)).isZero();
    }
    @Test void duplicateEmailRejected() throws Exception {
        register("duplicate@example.com","CUSTOMER");
        mvc.perform(post("/api/auth/register").contentType("application/json")
                .content(body(Map.of("email"," DUPLICATE@example.com ","password",PASSWORD,"role","CUSTOMER"))))
                .andExpect(status().isConflict());
    }
    @Test void loginAndCurrentUser() throws Exception {
        var user=register("login@example.com","CUSTOMER");
        String token=login(" LOGIN@example.com ",PASSWORD);
        assertThat(token.split("\\.")).hasSize(3);
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+token).param("userId",UUID.randomUUID().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(user.path("id").asText()))
                .andExpect(jsonPath("$.data.email").value("login@example.com"))
                .andExpect(jsonPath("$.data.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist());
    }
    @Test void invalidCredentialsAreGeneric() throws Exception {
        register("wrong-password@example.com","CUSTOMER");
        for (String email : java.util.List.of("wrong-password@example.com","absent@example.com")) {
            mvc.perform(post("/api/auth/login").contentType("application/json")
                    .content(body(Map.of("email",email,"password","Incorrect123!"))))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Invalid email or password"));
        }
    }
    @Test void rejectsMissingMalformedAndExpiredTokens() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer garbage")).andExpect(status().isUnauthorized());
        Instant now=Instant.now();
        String id=UUID.randomUUID().toString();
        var claims=JwtClaimsSet.builder().issuer("tomato").subject(id).issuedAt(now.minusSeconds(7200))
                .expiresAt(now.minusSeconds(3600)).claim("userId",id).claim("email","expired@example.com")
                .claim("role","CUSTOMER").build();
        String expired=encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),claims)).getTokenValue();
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+expired)).andExpect(status().isUnauthorized());
    }
    @Test void adminSeedIsIdempotentAndCanLogIn() throws Exception {
        seeder.run(null);
        seeder.run(null);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email='seed-admin@example.com' AND role=4",
                Integer.class)).isEqualTo(1);
        assertThat(login("seed-admin@example.com","SeedPassword123!")).isNotBlank();
    }
    @Test void publicDocumentationAndHealth() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"));
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
