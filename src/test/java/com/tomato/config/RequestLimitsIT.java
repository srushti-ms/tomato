package com.tomato.config;

import com.tomato.auth.dto.RegisterRequest;
import com.tomato.auth.service.AuthService;
import com.tomato.menu.dto.MenuDtos.ItemRequest;
import com.tomato.menu.service.MenuService;
import com.tomato.order.dto.OrderDtos.CreateRequest;
import com.tomato.order.dto.OrderDtos.LineRequest;
import com.tomato.order.entity.OrderPaymentStatus;
import com.tomato.order.service.OrderService;
import com.tomato.payment.service.PaymentService;
import com.tomato.user.entity.Role;
import com.tomato.user.repository.UserRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Body-size caps apply to the anonymous endpoints only and never rewrite request bytes. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class RequestLimitsIT {
    @Container static final PostgreSQLContainer<?> postgres=new PostgreSQLContainer<>(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));
    @Container static final GenericContainer<?> redis=new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);
    static final String SECRET=UUID.randomUUID().toString()+UUID.randomUUID();
    static final String WEBHOOK_SECRET=UUID.randomUUID().toString()+UUID.randomUUID();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url",postgres::getJdbcUrl);
        r.add("spring.datasource.username",postgres::getUsername);
        r.add("spring.datasource.password",postgres::getPassword);
        r.add("spring.flyway.url",postgres::getJdbcUrl);
        r.add("spring.flyway.user",postgres::getUsername);
        r.add("spring.flyway.password",postgres::getPassword);
        r.add("spring.data.redis.url",() -> "redis://"+redis.getHost()+":"+redis.getMappedPort(6379));
        r.add("tomato.jwt.secret",() -> SECRET);
        r.add("tomato.payment.webhook-secret",() -> WEBHOOK_SECRET);
        r.add("tomato.admin.email",() -> "");
        r.add("tomato.admin.password",() -> "");
        r.add("tomato.dispatch.worker-enabled",() -> "false");
        r.add("tomato.rider.stale-check-ms",() -> "3600000");
        r.add("app.evaluator.enabled",() -> "true");
        r.add("tomato.http.body-limits[/api/auth/register]",() -> "256");
        r.add("tomato.http.body-limits[/api/auth/login]",() -> "256");
        r.add("tomato.http.body-limits[/api/payments/webhook]",() -> "512");
        r.add("tomato.http.body-limits[/api/eval/actors]",() -> "256");
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AuthService auth;
    @Autowired com.tomato.auth.security.JwtService jwt;
    @Autowired UserRepository users;
    @Autowired MenuService menus;
    @Autowired OrderService orders;
    @Autowired PaymentService payments;
    @Autowired com.fasterxml.jackson.databind.ObjectMapper json;

    String oversized(String prefix) {
        // Well-formed JSON with a padded field keeps the payload valid while pushing it
        // past the configured cap.
        return "{\"email\":\"" + prefix + "@limits.invalid\",\"password\":\"SecurePass123!\","
                + "\"role\":\"CUSTOMER\",\"address\":\"" + "p".repeat(1200) + "\"}";
    }

    @Test void oversizedAnonymousRequestsAreRejectedWithoutSideEffects() throws Exception {
        int usersBefore=jdbc.queryForObject("select count(*) from users",Integer.class);
        int evalBefore=jdbc.queryForObject("select count(*) from users where email like 'eval-%'",Integer.class);
        for (String uri : new String[]{"/api/auth/register", "/api/auth/login", "/api/eval/actors"}) {
            mvc.perform(post(uri).contentType(MediaType.APPLICATION_JSON).content(oversized("oversized")))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Request body is too large"))
                .andExpect(jsonPath("$.path").value(uri));
        }
        mvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON)
                .content(" ".repeat(2000)))
            .andExpect(status().isPayloadTooLarge())
            .andExpect(jsonPath("$.message").value("Request body is too large"));
        assertThat(jdbc.queryForObject("select count(*) from users where email like 'oversized%'",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from users",Integer.class)).isEqualTo(usersBefore);
        assertThat(jdbc.queryForObject("select count(*) from users where email like 'eval-%'",Integer.class)).isEqualTo(evalBefore);
    }

    @Test void validRequestsInsideTheCapsKeepWorkingIncludingSignedWebhooks() throws Exception {
        String email="within-"+UUID.randomUUID()+"@limits.invalid";
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email",email,"password","SecurePass123!","role","CUSTOMER"))))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.data.email").value(email));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email",email,"password","SecurePass123!"))))
            .andExpect(status().isOk());

        mvc.perform(post("/api/eval/actors").contentType(MediaType.APPLICATION_JSON).content(
                "{\"riders\":1,\"restaurants\":1,\"customers\":1,\"near\":{\"lat\":12.9716,\"lng\":77.5946},\"rider_capacity\":2}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.riders.length()").value(1))
            .andExpect(jsonPath("$.data.restaurants.length()").value(1))
            .andExpect(jsonPath("$.data.customers.length()").value(1));
        assertThat(jdbc.queryForObject("select count(*) from users where email like 'eval-%'",Integer.class)).isEqualTo(3);

        var customer=auth.register(new RegisterRequest("pay-owner-"+UUID.randomUUID()+"@limits.invalid",
                "SecurePass123!",Role.CUSTOMER.name(),null,null,null,null,null));
        var restaurant=auth.register(new RegisterRequest("pay-kitchen-"+UUID.randomUUID()+"@limits.invalid",
                "SecurePass123!",Role.RESTAURANT.name(),null,12.9716,77.5946,"Pay Kitchen",null));
        var item=menus.create(restaurant.id(),
                new ItemRequest("Dosa","Description",new BigDecimal("5.00"),null,true,"Breakfast"));
        var customerPrincipal=new com.tomato.auth.security.TomatoPrincipal(customer.id(),customer.email(),Role.CUSTOMER);
        UUID orderId=orders.place(customerPrincipal,
                new CreateRequest(item.restaurantId(),List.of(new LineRequest(item.id(),1))),null).id();
        payments.initiate(customerPrincipal,orderId);
        byte[] body=("{\"id\":\"evt_limits\",\"type\":\"payment.succeeded\",\"data\":{\"order_id\":\""
                +orderId+"\",\"amount\":500}}").getBytes(StandardCharsets.UTF_8);
        var mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
        long timestamp=System.currentTimeMillis()/1000;
        mac.update((timestamp+".").getBytes(StandardCharsets.UTF_8));
        String signature="t="+timestamp+",v1="+java.util.HexFormat.of().formatHex(mac.doFinal(body));
        mvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON)
                .header("X-Signature",signature).content(body))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.paymentStatus").value("PAID"));
        assertThat(orders.get(customerPrincipal,orderId).paymentStatus()).isEqualTo(OrderPaymentStatus.PAID);

        UUID second=orders.place(customerPrincipal,
                new CreateRequest(item.restaurantId(),List.of(new LineRequest(item.id(),1))),null).id();
        payments.initiate(customerPrincipal,second);
        byte[] padded=("{\"id\":\"evt_limits_big\",\"type\":\"payment.succeeded\",\"data\":{\"order_id\":\""
                +second+"\",\"amount\":500}}" + " ".repeat(2000)).getBytes(StandardCharsets.UTF_8);
        mvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON).content(padded))
            .andExpect(status().isPayloadTooLarge());
        assertThat(orders.get(customerPrincipal,second).paymentStatus())
                .isEqualTo(OrderPaymentStatus.PENDING);

        String token=jwt.generate(users.findById(customer.id()).orElseThrow());
        mvc.perform(get("/api/orders").header("Authorization","Bearer "+token))
            .andExpect(status().isOk());
        mvc.perform(post("/api/orders").header("Authorization","Bearer "+token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new CreateRequest(item.restaurantId(),
                        List.of(new LineRequest(item.id(),1)))))
                .header("Idempotency-Key","limits-order-"+UUID.randomUUID()))
            .andExpect(status().isOk());
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }
}
