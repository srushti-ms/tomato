package com.tomato.payment;

import com.tomato.auth.security.*;
import com.tomato.auth.service.*;
import com.tomato.auth.dto.RegisterRequest;
import com.tomato.common.exception.ApiException;
import com.tomato.menu.service.MenuService;
import com.tomato.menu.dto.MenuDtos.ItemRequest;
import com.tomato.order.dto.*;
import com.tomato.order.entity.*;
import com.tomato.order.repository.*;
import com.tomato.order.service.*;
import com.tomato.order.dto.OrderDtos.*;
import com.tomato.payment.dto.*;
import com.tomato.payment.entity.*;
import com.tomato.payment.repository.*;
import com.tomato.payment.service.*;
import com.tomato.payment.dto.PaymentDtos.*;
import com.tomato.user.entity.Role;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.utility.DockerImageName;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class PaymentIntegrationIT {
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
        r.add("tomato.jwt.secret",() -> SECRET);
        r.add("tomato.payment.webhook-secret",() -> SECRET);
        r.add("tomato.admin.email",() -> "");
        r.add("tomato.admin.password",() -> "");
    }
    @Autowired AuthService auth;
    @Autowired JwtService jwt;
    @Autowired com.tomato.user.repository.UserRepository users;
    @Autowired MenuService menus;
    @Autowired OrderService orders;
    @Autowired PaymentService payments;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    TomatoPrincipal customer, restaurant;
    UUID orderId;

    TomatoPrincipal register(Role role) {
        var r=auth.register(new RegisterRequest(UUID.randomUUID()+"@example.invalid","SecurePass123!",role.name(),null,null,null,"Test restaurant",null));
        return new TomatoPrincipal(r.id(),r.email(),r.role());
    }
    @BeforeEach void setup() {
        customer=register(Role.CUSTOMER); restaurant=register(Role.RESTAURANT);
        var item=menus.create(restaurant.userId(),new ItemRequest("Dosa","Description",new BigDecimal("5.00"),null,true,"Breakfast"));
        orderId=orders.place(customer,new CreateRequest(item.restaurantId(),List.of(new LineRequest(item.id(),1))),null).id();
    }
    WebhookPayload event(String id,String type,long amount) {
        return new WebhookPayload(id,type,new WebhookData(orderId,amount));
    }
    void expect(Runnable action,HttpStatus status) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class,e -> assertThat(e.status()).isEqualTo(status));
    }
    String sign(byte[] body,long timestamp) throws Exception {
        var mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
        mac.update((timestamp+".").getBytes(StandardCharsets.UTF_8));
        return "t="+timestamp+",v1="+HexFormat.of().formatHex(mac.doFinal(body));
    }
    String sign(byte[] body) throws Exception { return sign(body,java.time.Instant.now().getEpochSecond()); }
    @Test void initiationAndSuccessThroughHttp() throws Exception {
        String token=jwt.generate(users.findById(customer.userId()).orElseThrow());
        mvc.perform(post("/api/orders/"+orderId+"/payment").header("Authorization","Bearer "+token))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PENDING"))
            .andExpect(jsonPath("$.data.amount").value(500));
        var first=payments.initiate(customer,orderId);
        assertThat(first.reference()).isEqualTo(payments.initiate(customer,orderId).reference());
        byte[] body=("{ \"id\":\"evt_success\", \"type\":\"payment.succeeded\", \"data\":{\"order_id\":\""+orderId+"\",\"amount\":500}}").getBytes(StandardCharsets.UTF_8);
        mvc.perform(post("/api/payments/webhook").contentType("application/json").header("X-Signature",sign(body)).content(body))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("PAID"));
        assertThat(orders.get(customer,orderId).paymentStatus()).isEqualTo(OrderPaymentStatus.PAID);
        assertThat(orders.transition(restaurant,orderId,OrderStatus.ACCEPTED).status()).isEqualTo(OrderStatus.ACCEPTED);
        expect(() -> payments.initiate(customer,orderId),HttpStatus.CONFLICT);
    }
    @Test void failureAllowsRetryThatPreservesAttemptHistoryAndThenSucceeds() {
        expect(() -> orders.transition(restaurant,orderId,OrderStatus.ACCEPTED),HttpStatus.CONFLICT);
        var failedAttempt=payments.initiate(customer,orderId);
        assertThat(payments.process(event("evt_fail","payment.failed",500)).paymentStatus()).isEqualTo(OrderPaymentStatus.FAILED);
        expect(() -> orders.transition(restaurant,orderId,OrderStatus.ACCEPTED),HttpStatus.CONFLICT);
        assertThat(jdbc.queryForList("select status from payments where order_id=? order by created_at",String.class,orderId))
                .containsExactly("FAILED");

        // A failed attempt can be retried with a fresh pending attempt and a new reference.
        var retry=payments.initiate(customer,orderId);
        assertThat(retry.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(retry.reference()).isNotEqualTo(failedAttempt.reference());
        assertThat(payments.initiate(customer,orderId).reference()).isEqualTo(retry.reference());
        assertThat(orders.get(customer,orderId).paymentStatus()).isEqualTo(OrderPaymentStatus.PENDING);
        assertThat(jdbc.queryForList("select status from payments where order_id=? order by created_at",String.class,orderId))
                .containsExactly("FAILED","PENDING");

        // The retried attempt completes and the history of both attempts is retained.
        assertThat(payments.process(event("evt_retry_success","payment.succeeded",500)).paymentStatus())
                .isEqualTo(OrderPaymentStatus.PAID);
        assertThat(jdbc.queryForList("select status from payments where order_id=? order by created_at",String.class,orderId))
                .containsExactly("FAILED","SUCCEEDED");
        assertThat(jdbc.queryForObject("select count(distinct provider_reference) from payments where order_id=?",
                Integer.class,orderId)).isEqualTo(2);
        assertThat(orders.transition(restaurant,orderId,OrderStatus.ACCEPTED).status()).isEqualTo(OrderStatus.ACCEPTED);
        expect(() -> payments.initiate(customer,orderId),HttpStatus.CONFLICT);
    }
    @Test void retriesAreRejectedForIneligibleOrders() {
        orders.transition(customer,orderId,OrderStatus.CANCELLED);
        expect(() -> payments.initiate(customer,orderId),HttpStatus.CONFLICT);
        assertThat(jdbc.queryForObject("select count(*) from payments where order_id=?",Integer.class,orderId)).isZero();
    }
    @Test void staleAndFutureTimestampsAreRejectedOverHttpWhileFreshOnesApply() throws Exception {
        payments.initiate(customer,orderId);
        byte[] body=("{\"id\":\"evt_fresh\",\"type\":\"payment.succeeded\",\"data\":{\"order_id\":\""
                +orderId+"\",\"amount\":500}}").getBytes(StandardCharsets.UTF_8);
        mvc.perform(post("/api/payments/webhook").contentType("application/json")
                .header("X-Signature",sign(body,1234567890)).content(body))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Invalid webhook signature"));
        mvc.perform(post("/api/payments/webhook").contentType("application/json")
                .header("X-Signature",sign(body,java.time.Instant.now().getEpochSecond()+3600)).content(body))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Invalid webhook signature"));
        assertThat(orders.get(customer,orderId).paymentStatus()).isEqualTo(OrderPaymentStatus.PENDING);
        mvc.perform(post("/api/payments/webhook").contentType("application/json")
                .header("X-Signature",sign(body)).content(body))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.paymentStatus").value("PAID"));
    }
    @Test void retryAfterFailureOverHttpPreservesHistoryAndIgnoresLateEvents() throws Exception {
        var first=payments.initiate(customer,orderId);
        byte[] failure=("{\"id\":\"evt_http_fail\",\"type\":\"payment.failed\",\"data\":{\"order_id\":\""
                +orderId+"\",\"amount\":500}}").getBytes(StandardCharsets.UTF_8);
        mvc.perform(post("/api/payments/webhook").contentType("application/json")
                .header("X-Signature",sign(failure)).content(failure))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.paymentStatus").value("FAILED"));
        String token=jwt.generate(users.findById(customer.userId()).orElseThrow());
        var retry=mvc.perform(post("/api/orders/"+orderId+"/payment").header("Authorization","Bearer "+token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("PENDING"))
            .andReturn().getResponse().getContentAsString();
        String retryReference=new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(retry).path("data").path("reference").asText();
        assertThat(retryReference).isNotBlank().isNotEqualTo(first.reference());
        assertThat(jdbc.queryForList("select status from payments where order_id=? order by created_at",String.class,orderId))
                .containsExactly("FAILED","PENDING");
        byte[] success=("{\"id\":\"evt_http_success\",\"type\":\"payment.succeeded\",\"data\":{\"order_id\":\""
                +orderId+"\",\"amount\":500}}").getBytes(StandardCharsets.UTF_8);
        mvc.perform(post("/api/payments/webhook").contentType("application/json")
                .header("X-Signature",sign(success)).content(success))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.paymentStatus").value("PAID"));
        assertThat(jdbc.queryForList("select status from payments where order_id=? order by created_at",String.class,orderId))
                .containsExactly("FAILED","SUCCEEDED");
        mvc.perform(post("/api/orders/"+orderId+"/payment").header("Authorization","Bearer "+token))
            .andExpect(status().isConflict());
        // A late event for the older failed attempt cannot downgrade the paid order.
        assertThat(payments.process(event("evt_http_late","payment.failed",500)).paymentStatus())
                .isEqualTo(OrderPaymentStatus.PAID);
        assertThat(payments.process(event("evt_http_late","payment.failed",500)).duplicate()).isTrue();
    }
    @Test void rejectsBadSignaturesAndAmounts() throws Exception {
        byte[] body=("{\"id\":\"evt_bad\",\"type\":\"payment.succeeded\",\"data\":{\"order_id\":\""+orderId+"\",\"amount\":500}}").getBytes(StandardCharsets.UTF_8);
        for (String sig : List.of("bad","t=1,v1="+"0".repeat(64)))
            mvc.perform(post("/api/payments/webhook").contentType("application/json").header("X-Signature",sig).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/payments/webhook").contentType("application/json").content(body)).andExpect(status().isUnauthorized());
        payments.initiate(customer,orderId);
        expect(() -> payments.process(event("evt_wrong","payment.succeeded",499)),HttpStatus.BAD_REQUEST);
        assertThat(orders.get(customer,orderId).paymentStatus()).isEqualTo(OrderPaymentStatus.PENDING);
    }
    @Test void concurrentDuplicatesAndLateFailure() throws Exception {
        payments.initiate(customer,orderId);
        var payload=event("evt_concurrent","payment.succeeded",500);
        int workers=8;
        var gate=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(workers)) {
            var futures=new ArrayList<Future<WebhookResponse>>();
            for(int i=0;i<workers;i++) futures.add(pool.submit(() -> { gate.await(); return payments.process(payload); }));
            gate.countDown();
            int applied=0;
            for(var f:futures) if(!f.get(30,TimeUnit.SECONDS).duplicate()) applied++;
            assertThat(applied).isEqualTo(1);
        }
        assertThat(jdbc.queryForObject("select count(*) from payments where order_id=?",Integer.class,orderId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from payment_webhook_events where order_id=?",Integer.class,orderId)).isEqualTo(1);
        assertThat(payments.process(event("evt_late","payment.failed",500)).paymentStatus()).isEqualTo(OrderPaymentStatus.PAID);
        assertThat(jdbc.queryForObject("select status from payments where order_id=?",String.class,orderId)).isEqualTo("SUCCEEDED");
        expect(() -> payments.process(event("evt_concurrent","payment.failed",500)),HttpStatus.CONFLICT);
    }
    @Test void rejectsOtherCustomersAndUninitiatedEvents() {
        var stranger=register(Role.CUSTOMER);
        expect(() -> payments.initiate(stranger,orderId),HttpStatus.NOT_FOUND);
        expect(() -> payments.process(event("evt_unpaid","payment.succeeded",500)),HttpStatus.CONFLICT);
    }
}
