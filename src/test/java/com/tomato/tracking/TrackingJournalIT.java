package com.tomato.tracking;

import com.tomato.tracking.entity.TrackingEventType;
import com.tomato.tracking.repository.TrackingEventRepository;
import com.tomato.tracking.service.TrackingEventRecorder;
import com.tomato.tracking.service.RiderGeoStore;
import com.tomato.order.entity.OrderStatus;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@Testcontainers
class TrackingJournalIT {
    @Container static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));
    @Container static final GenericContainer<?> redis = new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);

    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", postgres::getJdbcUrl);
        r.add("spring.datasource.username", postgres::getUsername);
        r.add("spring.datasource.password", postgres::getPassword);
        r.add("spring.flyway.url", postgres::getJdbcUrl);
        r.add("spring.flyway.user", postgres::getUsername);
        r.add("spring.flyway.password", postgres::getPassword);
        r.add("spring.data.redis.url", () -> "redis://" + redis.getHost() + ":" + redis.getMappedPort(6379));
        r.add("tomato.jwt.secret", () -> UUID.randomUUID().toString() + UUID.randomUUID());
        r.add("tomato.admin.email", () -> "");
        r.add("tomato.admin.password", () -> "");
        r.add("tomato.dispatch.worker-enabled", () -> "false");
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired TrackingEventRepository events;
    @Autowired TrackingEventRecorder recorder;
    @Autowired RiderGeoStore geo;

    UUID order() {
        return tx.execute(s -> {
            UUID customer = UUID.randomUUID(), owner = UUID.randomUUID(), restaurant = UUID.randomUUID(), order = UUID.randomUUID();
            for (UUID user : new UUID[]{customer, owner})
                jdbc.update("insert into users(id,email,role,created_at,updated_at) values (?,?,1,now(),now())", user, user + "@example.invalid");
            jdbc.update("insert into restaurant_profiles(id,user_id,restaurant_name) values (?,?,'Test')", restaurant, owner);
            jdbc.update("insert into orders(id,customer_id,restaurant_id,status,total,created_at,updated_at) values (?,?,?,'PLACED',1,now(),now())",
                    order, customer, restaurant);
            return order;
        });
    }

    UUID append(UUID order, String key, String status) {
        return tx.execute(s -> events.append(order, TrackingEventType.ORDER_STATUS_UPDATED, key, Map.of("status", status)).orElseThrow().id());
    }

    @Test void persistsInSequenceAndReplaysAfterAnEvent() {
        UUID order = order(), first = append(order, "status:PLACED", "PLACED");
        UUID second = append(order, "status:ACCEPTED", "ACCEPTED");
        assertThat(events.after(order, null, 10)).extracting(e -> e.id()).containsExactly(first, second);
        assertThat(events.after(order, first, 10)).extracting(e -> e.id()).containsExactly(second);
        assertThat(events.findById(order(), first)).isEmpty();
        assertThatThrownBy(() -> events.after(order(), first, 10))
                .isInstanceOf(TrackingEventRepository.UnknownTrackingEventException.class);
    }

    @Test void rollbackAndRetryLeaveOneCommittedEvent() {
        UUID order = order();
        assertThatThrownBy(() -> tx.execute(s -> {
            events.append(order, TrackingEventType.ORDER_STATUS_UPDATED, "status:READY", Map.of("status", "READY"));
            throw new IllegalStateException("rollback");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(events.after(order, null, 10)).isEmpty();
        UUID id = append(order, "status:READY", "READY");
        assertThat(append(order, "status:READY", "READY")).isEqualTo(id);
        assertThat(events.after(order, null, 10)).singleElement().satisfies(e -> assertThat(e.sequence()).isEqualTo(1));
    }

    @Test void concurrentRetriesShareOneEvent() throws Exception {
        UUID order = order();
        try (var workers = Executors.newFixedThreadPool(4)) {
            var tasks = java.util.stream.IntStream.range(0, 8)
                    .mapToObj(i -> workers.submit(() -> append(order, "status:READY", "READY"))).toList();
            UUID first = tasks.getFirst().get(20, TimeUnit.SECONDS);
            for (var task : tasks) assertThat(task.get(20, TimeUnit.SECONDS)).isEqualTo(first);
        }
        assertThat(events.after(order, null, 10)).hasSize(1);
    }

    @Test void assignmentAndMovementRecordMaterialEtaChanges() {
        UUID order = order(), unrelated = order(), rider = UUID.randomUUID(), user = UUID.randomUUID();
        Instant now = Instant.now();
        tx.executeWithoutResult(s -> {
            jdbc.update("insert into users(id,email,role,created_at,updated_at) values (?,?,1,now(),now())", user, user + "@example.invalid");
            jdbc.update("insert into rider_profiles(id,user_id) values (?,?)", rider, user);
            jdbc.update("update users set latitude=12,longitude=77 where id in (select customer_id from orders where id=? union select r.user_id from restaurant_profiles r join orders o on o.restaurant_id=r.id where o.id=?)", order, order);
            jdbc.update("update orders set status='READY',payment_status='PAID' where id=?", order);
            recorder.status(order, OrderStatus.READY);
        });
        geo.put(rider, 12, 77, now);
        tx.executeWithoutResult(s -> {
            jdbc.update("update orders set assigned_rider_id=? where id=?", rider, order);
            recorder.assigned(order, rider);
        });
        tx.executeWithoutResult(s -> {
            recorder.location(order, rider, 13, 77, now.plusSeconds(1));
            recorder.location(unrelated, rider, 13, 77, now.plusSeconds(1));
            recorder.location(order, rider, 13.00001, 77, now.plusSeconds(2));
        });
        assertThat(events.after(order, null, 100)).extracting(e -> e.type()).containsExactly(
                TrackingEventType.ORDER_STATUS_UPDATED, TrackingEventType.RIDER_ASSIGNED, TrackingEventType.ETA_UPDATED,
                TrackingEventType.RIDER_LOCATION_UPDATED, TrackingEventType.ETA_UPDATED);
        assertThat(events.after(unrelated, null, 100)).isEmpty();
    }

    @Test void etaChangesBelowThresholdAndRollbackAreNotPublished() {
        UUID order = order();
        Instant eta = Instant.now();
        tx.executeWithoutResult(s -> recorder.eta(order, "first", eta));
        tx.executeWithoutResult(s -> recorder.eta(order, "small", eta.plusSeconds(60)));
        assertThatThrownBy(() -> tx.execute(s -> {
            recorder.eta(order, "rollback", eta.plusSeconds(300));
            throw new IllegalStateException("rollback");
        })).isInstanceOf(IllegalStateException.class);
        tx.executeWithoutResult(s -> recorder.eta(order, "retry", eta.plusSeconds(300)));
        assertThat(events.after(order, null, 100)).extracting(e -> e.type())
                .containsExactly(TrackingEventType.ETA_UPDATED, TrackingEventType.ETA_UPDATED);
    }
}
