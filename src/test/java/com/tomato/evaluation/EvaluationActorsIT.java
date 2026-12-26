package com.tomato.evaluation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.auth.dto.RegisterRequest;
import com.tomato.auth.service.AuthService;
import com.tomato.menu.dto.MenuDtos.ItemRequest;
import com.tomato.menu.service.MenuService;
import com.tomato.order.dto.OrderDtos.CreateRequest;
import com.tomato.order.dto.OrderDtos.LineRequest;
import com.tomato.order.service.OrderService;
import com.tomato.rider.service.RiderService;
import com.tomato.tracking.service.RiderGeoStore;
import com.tomato.user.entity.Role;
import com.tomato.user.repository.UserRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** app.evaluator.enabled=true turns POST /api/eval/actors into an anonymous actor factory. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class EvaluationActorsIT {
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
    static final double LAT=12.9716, LNG=77.5946;
    static final String BODY = """
        {"riders":3,"restaurants":2,"customers":4,"near":{"lat":%s,"lng":%s},"rider_capacity":2}
        """.formatted(LAT,LNG);

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired AuthService auth;
    @Autowired UserRepository users;
    @Autowired RiderService riders;
    @Autowired RiderGeoStore geo;
    @Autowired MenuService menus;
    @Autowired OrderService orders;
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    com.tomato.support.ai.AiProvider supportAi;

    JsonNode actors() throws Exception {
        MvcResult result=mvc.perform(post("/api/eval/actors").contentType(MediaType.APPLICATION_JSON).content(BODY))
            .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.riders.length()").value(3))
            .andExpect(jsonPath("$.data.restaurants.length()").value(2))
            .andExpect(jsonPath("$.data.customers.length()").value(4))
            .andExpect(jsonPath("$.data.riders[0].capacity").value(2))
            .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).path("data");
    }

    @Test void createsActorsTokensRolesProfilesAndLocations() throws Exception {
        var data=actors();
        List<UUID> riderUserIds=ids(data,"riders"), restaurantUserIds=ids(data,"restaurants"),
                customerUserIds=ids(data,"customers");
        for (var riderId : riderUserIds)
            assertThat(jdbc.queryForObject("select role from users where id=?",Integer.class,riderId)).isEqualTo(3);
        for (var restaurantId : restaurantUserIds)
            assertThat(jdbc.queryForObject("select role from users where id=?",Integer.class,restaurantId)).isEqualTo(2);
        for (var customerId : customerUserIds)
            assertThat(jdbc.queryForObject("select role from users where id=?",Integer.class,customerId)).isEqualTo(1);
        // Rider profile state: capacity, availability, PostgreSQL location and Redis GEO agree.
        var nearby=new ArrayList<UUID>();
        for (var riderId : riderUserIds) {
            var profileId=jdbc.queryForObject("select p.id from rider_profiles p join users u on u.id=p.user_id where u.id=?",
                    UUID.class,riderId);
            assertThat(jdbc.queryForMap("select capacity,available,last_location_at is not null as located from rider_profiles where id=?",
                    profileId)).containsEntry("capacity",2).containsEntry("available",true).containsEntry("located",true);
            var stored=geo.get(profileId).orElseThrow();
            assertThat(stored.latitude()).isEqualTo(LAT);
            assertThat(stored.longitude()).isEqualTo(LNG);
            assertThat(riders.nearby(LAT,LNG,1)).contains(profileId);
            assertThat(jdbc.queryForMap("select latitude,longitude from users where id=?",riderId))
                    .containsEntry("latitude",LAT).containsEntry("longitude",LNG);
            nearby.add(profileId);
        }
        // Restaurant profiles exist, are active and carry the requested pickup location.
        for (var restaurantUserId : restaurantUserIds) {
            assertThat(jdbc.queryForMap("""
                    select active,restaurant_name,p.user_id,latitude,longitude from restaurant_profiles p
                    join users u on u.id=p.user_id where p.user_id=?
                    """,restaurantUserId)).containsEntry("active",true)
                    .containsEntry("latitude",LAT).containsEntry("longitude",LNG);
        }
        // Customers have credentials and no location rows are required for them.
        for (var customerId : customerUserIds)
            assertThat(jdbc.queryForObject("select count(*) from login_info where user_id=?",Integer.class,customerId)).isEqualTo(1);
        // Returned JWTs authenticate with the exact role and user id of each actor.
        authenticate(data.path("riders").get(0),3);
        authenticate(data.path("restaurants").get(0),2);
        authenticate(data.path("customers").get(0),1);
        // Customers can create orders end to end with the seeded restaurant.
        var restaurantPrincipal=auth.register(new RegisterRequest(UUID.randomUUID()+"@example.invalid",
                "SecurePass123!",Role.RESTAURANT.name(),null,LAT,LNG,"Seed Kitchen",null));
        var item=menus.create(restaurantPrincipal.id(),
                new ItemRequest("Dosa","Description",new BigDecimal("5.00"),null,true,"Breakfast"));
        var customerNode=data.path("customers").get(1);
        var placed=orders.place(principal(customerNode),
                new CreateRequest(item.restaurantId(),List.of(new LineRequest(item.id(),1))),null);
        assertThat(placed.status().name()).isEqualTo("PLACED");
        assertThat(jdbc.queryForObject("select count(*) from orders where customer_id=?",Integer.class,
                UUID.fromString(customerNode.get("id").asText()))).isEqualTo(1);
    }

    @Test void rejectsInvalidCountsCoordinatesCapacityAndBodies() throws Exception {
        int existing=jdbc.queryForObject("select count(*) from users where email like 'eval-%'",Integer.class);
        invalid("{\"riders\":-1,\"restaurants\":1,\"customers\":1,\"near\":{\"lat\":12,\"lng\":77},\"rider_capacity\":2}");
        invalid("{\"riders\":501,\"restaurants\":1,\"customers\":1,\"near\":{\"lat\":12,\"lng\":77},\"rider_capacity\":2}");
        invalid("{\"riders\":1,\"restaurants\":51,\"customers\":1,\"near\":{\"lat\":12,\"lng\":77},\"rider_capacity\":2}");
        invalid("{\"riders\":1,\"restaurants\":1,\"customers\":2001,\"near\":{\"lat\":12,\"lng\":77},\"rider_capacity\":2}");
        invalid("{\"riders\":1,\"restaurants\":1,\"customers\":1,\"near\":{\"lat\":91,\"lng\":77},\"rider_capacity\":2}");
        invalid("{\"riders\":1,\"restaurants\":1,\"customers\":1,\"near\":{\"lat\":12,\"lng\":181},\"rider_capacity\":2}");
        invalid("{\"riders\":1,\"restaurants\":1,\"customers\":1,\"near\":{},\"rider_capacity\":2}");
        invalid("{\"riders\":1,\"restaurants\":1,\"customers\":1,\"near\":{\"lat\":12,\"lng\":77},\"rider_capacity\":0}");
        invalid("{\"riders\":1,\"restaurants\":1,\"customers\":1,\"near\":{\"lat\":12,\"lng\":77},\"rider_capacity\":11}");
        invalid("{\"riders\":0,\"restaurants\":0,\"customers\":0,\"near\":{\"lat\":12,\"lng\":77},\"rider_capacity\":2}");
        invalid("{\"riders\":1,\"restaurants\":1,\"near\":{\"lat\":12,\"lng\":77},\"rider_capacity\":2}");
        mvc.perform(post("/api/eval/actors").contentType(MediaType.APPLICATION_JSON).content("{not json"))
            .andExpect(status().isBadRequest());
        // Rejected requests do not persist any actors beyond those created earlier.
        assertThat(jdbc.queryForObject("select count(*) from users where email like 'eval-%'",Integer.class))
                .isEqualTo(existing);
        // Other endpoints stay authenticated even while the evaluator endpoint is open.
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    private void invalid(String body) throws Exception {
        mvc.perform(post("/api/eval/actors").contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.success").value(false));
    }

    private void authenticate(JsonNode actor,int expectedRoleCode) throws Exception {
        String id=actor.get("id").asText(), token=actor.get("token").asText();
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(id))
            .andExpect(jsonPath("$.data.role").value(roleName(expectedRoleCode)));
    }

    private static String roleName(int code) {
        return switch (code) { case 1 -> "CUSTOMER"; case 2 -> "RESTAURANT"; default -> "RIDER"; };
    }

    private com.tomato.auth.security.TomatoPrincipal principal(JsonNode actor) {
        UUID id=UUID.fromString(actor.get("id").asText());
        var user=users.findById(id).orElseThrow();
        return new com.tomato.auth.security.TomatoPrincipal(id,user.getEmail(),user.getRole());
    }

    private static List<UUID> ids(JsonNode data,String field) {
        var result=new ArrayList<UUID>();
        for (JsonNode actor : data.path(field)) result.add(UUID.fromString(actor.get("id").asText()));
        return result;
    }
}
