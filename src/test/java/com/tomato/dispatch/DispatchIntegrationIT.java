package com.tomato.dispatch;
import com.tomato.dispatch.dto.RiderOfferResponse;
import com.tomato.tracking.dto.LocationRequest;

import com.tomato.auth.security.*;
import com.tomato.auth.service.*;
import com.tomato.auth.dto.RegisterRequest;
import com.tomato.common.exception.ApiException;
import com.tomato.dispatch.controller.*;
import com.tomato.dispatch.dto.*;
import com.tomato.dispatch.entity.*;
import com.tomato.dispatch.repository.*;
import com.tomato.dispatch.service.*;
import com.tomato.dispatch.entity.RiderOffer;
import com.tomato.menu.service.MenuService;
import com.tomato.menu.dto.MenuDtos.ItemRequest;
import com.tomato.order.dto.*;
import com.tomato.order.entity.*;
import com.tomato.order.repository.*;
import com.tomato.order.service.*;
import com.tomato.order.dto.OrderDtos.*;
import com.tomato.payment.service.PaymentService;
import com.tomato.payment.dto.PaymentDtos.*;
import com.tomato.rider.controller.*;
import com.tomato.rider.dto.*;
import com.tomato.rider.entity.*;
import com.tomato.rider.repository.*;
import com.tomato.rider.service.*;
import com.tomato.tracking.service.*;import com.tomato.user.entity.*;
import com.tomato.user.repository.*;
import com.tomato.user.dto.*;
import com.tomato.restaurant.entity.*;
import com.tomato.rider.entity.*;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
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
class DispatchIntegrationIT {
    @Container static final PostgreSQLContainer<?> postgres=new PostgreSQLContainer<>(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));
    @Container static final GenericContainer<?> redis=new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);
    static final String SECRET=UUID.randomUUID().toString()+UUID.randomUUID();
    static final AtomicInteger AREA=new AtomicInteger();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url",postgres::getJdbcUrl);
        r.add("spring.datasource.username",postgres::getUsername);
        r.add("spring.datasource.password",postgres::getPassword);
        r.add("spring.flyway.url",postgres::getJdbcUrl);
        r.add("spring.flyway.user",postgres::getUsername);
        r.add("spring.flyway.password",postgres::getPassword);
        r.add("spring.data.redis.url",() -> "redis://"+redis.getHost()+":"+redis.getMappedPort(6379));
        r.add("tomato.jwt.secret",() -> SECRET);
        r.add("tomato.admin.email",() -> "");
        r.add("tomato.admin.password",() -> "");
        r.add("tomato.dispatch.worker-enabled",() -> "false");
        r.add("tomato.rider.stale-check-ms",() -> "3600000");
    }
    @Autowired AuthService auth;
    @Autowired JwtService jwt;
    @Autowired UserRepository users;
    @Autowired MenuService menus;
    @Autowired OrderService orders;
    @Autowired PaymentService payments;
    @Autowired RiderService riders;
    @Autowired com.tomato.restaurant.service.RestaurantService restaurants;
    @Autowired org.springframework.transaction.support.TransactionTemplate transactions;
    @Autowired DispatchService dispatch;
    @Autowired DispatchPublisher publisher;
    @Autowired DispatchStream stream;
    @Autowired DispatchStore store;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redisTemplate;
    @Autowired MockMvc mvc;
    TomatoPrincipal register(Role role,Double lat,Double lon) {
        var result=auth.register(new RegisterRequest(UUID.randomUUID()+"@example.invalid","SecurePass123!",role.name(),
            null,lat,lon,"Restaurant",null));
        return new TomatoPrincipal(result.id(),result.email(),result.role());
    }
    record Fixture(double lat,TomatoPrincipal customer,TomatoPrincipal restaurant,UUID restaurantId,UUID itemId) {}
    Fixture fixture() {
        double lat=-65+AREA.getAndIncrement()*15;
        var customer=register(Role.CUSTOMER,null,null);
        var restaurant=register(Role.RESTAURANT,lat,20.0);
        var item=menus.create(restaurant.userId(),new ItemRequest("Dosa","Description",new BigDecimal("5.00"),null,true,"Breakfast"));
        return new Fixture(lat,customer,restaurant,item.restaurantId(),item.id());
    }
    UUID ready(Fixture f) {
        var order=orders.place(f.customer(),new CreateRequest(f.restaurantId(),List.of(new LineRequest(f.itemId(),1))),null);
        payments.initiate(f.customer(),order.id());
        payments.process(new WebhookPayload("evt_"+UUID.randomUUID(),"payment.succeeded",new WebhookData(order.id(),500L)));
        orders.transition(f.restaurant(),order.id(),OrderStatus.ACCEPTED);
        orders.transition(f.restaurant(),order.id(),OrderStatus.READY);
        return order.id();
    }
    record Rider(TomatoPrincipal principal,UUID id) {}
    Rider rider(double lat,double lon) {
        var p=register(Role.RIDER,null,null);
        var id=riders.me(p).id();
        riders.updateLocation(p,id,new LocationRequest(lat,lon));
        return new Rider(p,id);
    }
    void tick() { publisher.publishDue(); stream.poll(dispatch); }
    RiderOfferResponse offer(Rider rider,UUID order) {
        return dispatch.offers(rider.principal(),rider.id()).stream().filter(o -> o.orderId().equals(order)).findFirst().orElseThrow();
    }
    void conflict(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class,
            e -> assertThat(e.status()).isEqualTo(HttpStatus.CONFLICT));
    }
    @Test void nearestRejectionAndExpirationAdvanceWithoutRepeating() throws Exception {
        var f=fixture();
        var near=rider(f.lat()+0.001,20.0);
        var second=rider(f.lat()+0.01,20.0);
        var third=rider(f.lat()+0.02,20.0);
        UUID id=ready(f);
        tick();
        var first=offer(near,id);
        assertThat(Duration.between(first.createdAt(),first.expiresAt())).isEqualTo(Duration.ofMinutes(15));
        String token=jwt.generate(users.findById(near.principal().userId()).orElseThrow());
        mvc.perform(get("/api/riders/"+near.id()+"/offers").header("Authorization","Bearer "+token))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].id").value(first.id().toString()));
        assertThatThrownBy(() -> dispatch.respond(second.principal(),second.id(),first.id(),true)).isInstanceOf(ApiException.class);
        dispatch.respond(near.principal(),near.id(),first.id(),false);
        conflict(() -> dispatch.respond(near.principal(),near.id(),first.id(),true));
        tick();
        var next=offer(second,id);
        jdbc.update("update rider_offers set created_at=statement_timestamp()-interval '901 seconds', expires_at=statement_timestamp()-interval '1 second' where id=?",next.id());
        jdbc.update("update dispatch_jobs set next_attempt_at=clock_timestamp()-interval '1 second' where order_id=?",id);
        conflict(() -> dispatch.respond(second.principal(),second.id(),next.id(),true));
        dispatch.expire(id);
        tick();
        var last=offer(third,id);
        assertThat(store.findOffer(next.id()).orElseThrow().status()).isEqualTo("EXPIRED");
        assertThat(dispatch.respond(third.principal(),third.id(),last.id(),true).status()).isEqualTo("ACCEPTED");
        assertThat(jdbc.queryForObject("select assigned_rider_id from orders where id=?",UUID.class,id)).isEqualTo(third.id());
        conflict(() -> dispatch.respond(third.principal(),third.id(),last.id(),true));
    }
    @Test void durableRetryAndStreamLossRecovery() {
        var f=fixture();
        UUID id=ready(f);
        publisher.publishDue();
        assertThat(store.lockJob(id).orElseThrow().state()).isEqualTo("QUEUED");
        redisTemplate.delete("tomato:dispatch:stream");
        jdbc.update("update dispatch_jobs set next_attempt_at=clock_timestamp()-interval '1 second' where order_id=?",id);
        publisher.publishDue();
        new DispatchStream(redisTemplate).poll(dispatch);
        var job=store.lockJob(id).orElseThrow();
        assertThat(job.state()).isEqualTo("WAITING");
        assertThat(job.retries()).isPositive();
        assertThat(job.due()).isAfter(store.now());
        var late=rider(f.lat()+0.001,20.0);
        jdbc.update("update dispatch_jobs set next_attempt_at=clock_timestamp()-interval '1 second' where order_id=?",id);
        publisher.publishDue();
        new DispatchStream(redisTemplate).poll(dispatch);
        assertThat(offer(late,id).status()).isEqualTo("PENDING");
    }
    @Test void concurrentAcceptanceCannotOverbook() throws Exception {
        var f=fixture();
        var rider=rider(f.lat()+0.001,20.0);
        jdbc.update("update rider_profiles set capacity=1 where id=?",rider.id());
        UUID a=ready(f), b=ready(f);
        tick();
        var oa=offer(rider,a); var ob=offer(rider,b);
        var gate=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)) {
            var results=new ArrayList<Future<Boolean>>();
            for(var o:List.of(oa,ob)) results.add(pool.submit(() -> {
                gate.await();
                try { dispatch.respond(rider.principal(),rider.id(),o.id(),true); return true; }
                catch(ApiException e) { if(e.status()!=HttpStatus.CONFLICT) throw e; return false; }
            }));
            gate.countDown();
            int accepted=0;
            for(var result:results) if(result.get(30,TimeUnit.SECONDS)) accepted++;
            assertThat(accepted).isEqualTo(1);
        }
        assertThat(riders.me(rider.principal()).activeOrders()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from rider_offers where order_id in (?,?) and status='ACCEPTED'",Integer.class,a,b)).isEqualTo(1);
    }
    @Test void offlineRiderCannotAcceptAndCancellationClosesOffer() {
        var f=fixture();
        var rider=rider(f.lat()+0.001,20.0);
        UUID id=ready(f);
        tick();
        var offer=offer(rider,id);
        riders.availability(rider.principal(),false);
        conflict(() -> dispatch.respond(rider.principal(),rider.id(),offer.id(),true));
        jdbc.update("update users set role=4 where id=?",f.customer().userId());
        var admin=new TomatoPrincipal(f.customer().userId(),f.customer().email(),Role.ADMIN);
        orders.transition(admin,id,OrderStatus.CANCELLED);
        assertThat(store.findOffer(offer.id()).orElseThrow().status()).isEqualTo("CANCELLED");
    }
    @Test void abandonedPendingMessageIsReclaimed() {
        // Initialize the consumer group before simulating a crashed worker.
        stream.poll(dispatch);
        var f=fixture();
        var rider=rider(f.lat()+0.001,20.0);
        UUID id=ready(f);
        publisher.publishDue();
        var ops=redisTemplate.<String,String>opsForStream();
        var messages=ops.read(org.springframework.data.redis.connection.stream.Consumer.from("tomato-dispatch","crashed-worker"),
            org.springframework.data.redis.connection.stream.StreamOffset.create("tomato:dispatch:stream",
                org.springframework.data.redis.connection.stream.ReadOffset.lastConsumed()));
        assertThat(messages).isNotEmpty();
        var record=messages.stream().filter(m -> id.toString().equals(m.getValue().get("orderId"))).findFirst().orElseThrow();
        var options=org.springframework.data.redis.connection.RedisStreamCommands.XClaimOptions
            .minIdle(Duration.ZERO).ids(record.getId()).idle(Duration.ofSeconds(31));
        ops.claim("tomato:dispatch:stream","tomato-dispatch","crashed-worker",options);
        new DispatchStream(redisTemplate).poll(dispatch);
        assertThat(offer(rider,id).status()).isEqualTo("PENDING");
    }
    @Test void restaurantCoordinatesPersistAndDriveDispatch() {
        var f=fixture();
        assertThat(jdbc.queryForObject("select latitude from users where id=?",Double.class,f.restaurant().userId()))
            .isEqualTo(f.lat());
        assertThat(jdbc.queryForObject("select longitude from users where id=?",Double.class,f.restaurant().userId()))
            .isEqualTo(20.0);
        double moved=f.lat()+2;
        restaurants.updatePickupLocation(f.restaurant().userId(),
            new com.tomato.restaurant.dto.PickupLocationRequest(moved,20.0));
        assertThat(jdbc.queryForObject("select latitude from users where id=?",Double.class,f.restaurant().userId()))
            .isEqualTo(moved);
        transactions.executeWithoutResult(status -> {
            var profile=restaurants.findOwned(f.restaurant().userId()).orElseThrow();
            assertThat(profile.getId()).isEqualTo(f.restaurantId());
            assertThat(profile.getPickupLatitude()).isEqualTo(moved);
        });
        var outside=rider(f.lat(),20.0);
        var inside=rider(moved+0.001,20.0);
        UUID id=ready(f);
        tick();
        var offer=offer(inside,id);
        assertThat(Duration.between(offer.createdAt(),offer.expiresAt())).isEqualTo(Duration.ofMinutes(15));
        assertThat(store.offers(outside.id())).noneMatch(o -> o.orderId().equals(id));
        assertThat(jdbc.queryForObject("select expires_at = created_at + interval '15 minutes' from rider_offers where id=?",
            Boolean.class,offer.id())).isTrue();
        assertThatThrownBy(() -> jdbc.update("update rider_offers set expires_at=created_at+interval '30 seconds' where id=?",offer.id()))
            .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test void concurrentProcessingCreatesOnlyOneOffer() throws Exception {
        var f=fixture();
        var rider=rider(f.lat()+0.001,20.0);
        UUID id=ready(f);
        publisher.publishDue();
        var gate=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)) {
            var tasks=new ArrayList<Future<?>>();
            for(int i=0;i<2;i++) tasks.add(pool.submit(() -> {
                gate.await();
                dispatch.process(id);
                return null;
            }));
            gate.countDown();
            for(var task:tasks) task.get(30,TimeUnit.SECONDS);
        }
        assertThat(jdbc.queryForObject("select count(*) from rider_offers where order_id=?",Integer.class,id)).isEqualTo(1);
        assertThat(offer(rider,id).status()).isEqualTo("PENDING");
    }

    @Test void unpaidOrdersAreNotQueued() {
        var f=fixture();
        var order=orders.place(f.customer(),new CreateRequest(f.restaurantId(),List.of(new LineRequest(f.itemId(),1))),null);
        assertThat(jdbc.queryForObject("select count(*) from dispatch_jobs where order_id=?",Integer.class,order.id())).isZero();
        assertThatThrownBy(() -> jdbc.update("update orders set assigned_rider_id=? where id=?",
            rider(f.lat()+0.001,20.0).id(),order.id())).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
}

