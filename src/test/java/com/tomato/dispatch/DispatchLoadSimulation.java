package com.tomato.dispatch;

import com.tomato.auth.dto.RegisterRequest;
import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.auth.service.AuthService;
import com.tomato.dispatch.service.*;
import com.tomato.menu.dto.MenuDtos.ItemRequest;
import com.tomato.menu.service.MenuService;
import com.tomato.order.dto.OrderDtos.*;
import com.tomato.order.entity.OrderStatus;
import com.tomato.order.service.OrderService;
import com.tomato.payment.dto.PaymentDtos.*;
import com.tomato.payment.service.PaymentService;
import com.tomato.rider.service.RiderService;
import com.tomato.tracking.dto.LocationRequest;
import com.tomato.user.entity.Role;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.utility.DockerImageName;
import static org.assertj.core.api.Assertions.*;

/** Run explicitly with -Dit.test=DispatchLoadSimulation. Uses only disposable containers. */
@SpringBootTest
@Testcontainers
class DispatchLoadSimulation {
    @Container static final PostgreSQLContainer<?> pg=new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));
    @Container static final GenericContainer<?> redis=new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url",pg::getJdbcUrl);
        r.add("spring.datasource.username",pg::getUsername);
        r.add("spring.datasource.password",pg::getPassword);
        r.add("spring.flyway.url",pg::getJdbcUrl);
        r.add("spring.flyway.user",pg::getUsername);
        r.add("spring.flyway.password",pg::getPassword);
        r.add("spring.data.redis.url",()->"redis://"+redis.getHost()+":"+redis.getMappedPort(6379));
        r.add("tomato.jwt.secret",()->UUID.randomUUID().toString()+UUID.randomUUID());
        r.add("tomato.admin.email",()->"");
        r.add("tomato.admin.password",()->"");
        r.add("tomato.dispatch.worker-enabled",()->"false");
        r.add("tomato.rider.stale-check-ms",()->"3600000");
    }

    @Autowired AuthService auth;
    @Autowired MenuService menus;
    @Autowired OrderService orders;
    @Autowired PaymentService payments;
    @Autowired RiderService riders;
    @Autowired DispatchService dispatch;
    @Autowired DispatchPublisher publisher;
    @Autowired DispatchStream stream;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redisTemplate;

    TomatoPrincipal register(Role role, Double lat, Double lon) {
        var user=auth.register(new RegisterRequest(UUID.randomUUID()+"@example.invalid","LoadTest123!",
                role.name(),null,lat,lon,"Load Kitchen",null));
        return new TomatoPrincipal(user.id(),user.email(),user.role());
    }
    record Rider(TomatoPrincipal principal, UUID id, double lat) {}
    record Pending(UUID id, UUID order, UUID rider) {}

    @Test void workload() throws Exception {
        int riderCount=Integer.getInteger("load.riders",100);
        int orderCount=Integer.getInteger("load.orders",300);
        int seconds=Integer.getInteger("load.duration.seconds",120);
        assertThat(riderCount).isPositive();
        assertThat(orderCount).isPositive();
        assertThat(seconds).isPositive();
        double lat=12.9716,lon=77.5946;
        var restaurant=register(Role.RESTAURANT,lat,lon);
        var customer=register(Role.CUSTOMER,null,null);
        var item=menus.create(restaurant.userId(),new ItemRequest("Dosa","Load test",
                new BigDecimal("5.00"),null,true,"Breakfast"));
        var fleet=new ArrayList<Rider>();
        for(int i=0;i<riderCount;i++) {
            double riderLat=lat+0.00001*i;
            var principal=register(Role.RIDER,null,null);
            UUID id=riders.me(principal).id();
            riders.updateLocation(principal,id,new LocationRequest(riderLat,lon));
            fleet.add(new Rider(principal,id,riderLat));
        }
        var byRider=new HashMap<UUID,Rider>();
        fleet.forEach(r->byRider.put(r.id(),r));
        var readyAt=new ConcurrentHashMap<UUID,Long>();
        var latency=new ConcurrentLinkedQueue<Long>();
        var errors=new ConcurrentLinkedQueue<String>();
        var peak=new AtomicInteger();
        var executor=Executors.newScheduledThreadPool(2);
        var worker=executor.scheduleWithFixedDelay(()->{
            try {
                publisher.publishDue();
                stream.poll(dispatch);
                var pending=jdbc.query("select id,order_id,rider_id from rider_offers where status='PENDING'",
                        (rs,n)->new Pending(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getObject(3,UUID.class)));
                for(var offer:pending) {
                    Long start=readyAt.get(offer.order());
                    if(start==null) continue;
                    var rider=byRider.get(offer.rider());
                    dispatch.respond(rider.principal(),rider.id(),offer.id(),true);
                    latency.add(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start));
                    int active=Math.toIntExact(riders.me(rider.principal()).activeOrders());
                    peak.accumulateAndGet(active,Math::max);
                    orders.transition(rider.principal(),offer.order(),OrderStatus.PICKED_UP);
                    orders.transition(rider.principal(),offer.order(),OrderStatus.DELIVERED);
                }
            } catch(RuntimeException e) { errors.add(e.getClass().getSimpleName()); }
        },0,250,TimeUnit.MILLISECONDS);
        var movement=executor.scheduleWithFixedDelay(new Runnable() {
            int step;
            public void run() {
                try {
                    step++;
                    for(var rider:fleet) riders.updateLocation(rider.principal(),rider.id(),
                            new LocationRequest(rider.lat()+0.00001*(step%5),lon));
                } catch(RuntimeException e) { errors.add(e.getClass().getSimpleName()); }
            }
        },5,5,TimeUnit.SECONDS);
        long start=System.nanoTime();
        try {
            for(int i=0;i<orderCount;i++) {
                long due=start+(long)i*TimeUnit.SECONDS.toNanos(seconds)/orderCount;
                long wait=due-System.nanoTime();
                if(wait>0) TimeUnit.NANOSECONDS.sleep(wait);
                var order=orders.place(customer,new CreateRequest(item.restaurantId(),
                        List.of(new LineRequest(item.id(),1))),"load-"+i);
                payments.initiate(customer,order.id());
                payments.process(new WebhookPayload("load-"+UUID.randomUUID(),"payment.succeeded",
                        new WebhookData(order.id(),500L)));
                orders.transition(restaurant,order.id(),OrderStatus.ACCEPTED);
                readyAt.put(order.id(),System.nanoTime());
                orders.transition(restaurant,order.id(),OrderStatus.READY);
            }
            long submitted=System.nanoTime();
            long deadline=submitted+TimeUnit.SECONDS.toNanos(90);
            while(latency.size()<orderCount && System.nanoTime()<deadline) Thread.sleep(250);
            worker.cancel(false);
            movement.cancel(false);
            executor.shutdown();
            executor.awaitTermination(30,TimeUnit.SECONDS);
            long duplicateAssignments=jdbc.queryForObject(
                    "select count(*) from (select order_id from rider_offers where status='ACCEPTED' group by order_id having count(*)>1) x",Long.class);
            long duplicatePending=jdbc.queryForObject(
                    "select count(*) from (select order_id from rider_offers where status='PENDING' group by order_id having count(*)>1) x",Long.class);
            long unfinished=jdbc.queryForObject("select count(*) from dispatch_jobs where state not in ('ASSIGNED','CANCELLED')",Long.class);
            var pending=redisTemplate.opsForStream().pending("tomato:dispatch:stream","tomato-dispatch",
                    org.springframework.data.domain.Range.unbounded(),100);
            var sorted=latency.stream().sorted().toList();
            long p95=sorted.isEmpty() ? -1 : sorted.get(Math.min(sorted.size()-1,(int)Math.ceil(sorted.size()*0.95)-1));
            System.out.printf("LOAD riders=%d orders=%d submissionMs=%d assigned=%d p95DispatchMs=%d peakActive=%d duplicateAssignments=%d duplicatePending=%d unfinishedJobs=%d pending=%s workerErrors=%d%n",
                    riderCount,orderCount,TimeUnit.NANOSECONDS.toMillis(submitted-start),sorted.size(),p95,peak.get(),
                    duplicateAssignments,duplicatePending,unfinished,pending==null?"unknown":pending.stream().count(),errors.size());
            assertThat(errors).isEmpty();
            assertThat(sorted).hasSize(orderCount);
            assertThat(peak.get()).isLessThanOrEqualTo(2);
            assertThat(duplicateAssignments).isZero();
            assertThat(duplicatePending).isZero();
            assertThat(unfinished).isZero();
            assertThat(pending).isNotNull();
            assertThat(pending.stream().count()).isZero();
        } finally {
            worker.cancel(true);
            movement.cancel(true);
            executor.shutdownNow();
        }
    }
}
