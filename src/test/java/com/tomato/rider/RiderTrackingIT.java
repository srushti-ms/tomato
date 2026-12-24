package com.tomato.rider;
import com.tomato.tracking.dto.LocationRequest;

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
import com.tomato.rider.controller.*;
import com.tomato.rider.dto.*;
import com.tomato.rider.entity.*;
import com.tomato.rider.repository.*;
import com.tomato.rider.service.*;
import com.tomato.tracking.service.*;
import com.tomato.rider.dto.RiderDtos.*;
import com.tomato.user.entity.*;
import com.tomato.user.repository.*;
import com.tomato.user.dto.*;
import com.tomato.restaurant.entity.*;
import com.tomato.rider.entity.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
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
class RiderTrackingIT {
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
        r.add("tomato.admin.email",() -> "");
        r.add("tomato.admin.password",() -> "");
        r.add("tomato.rider.stale-check-ms",() -> "3600000");
    }
    @Autowired AuthService auth;
    @Autowired JwtService jwt;
    @Autowired UserRepository users;
    @Autowired RiderService riders;
    @Autowired RiderGeoStore geo;
    @Autowired MenuService menus;
    @Autowired OrderService orders;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redisTemplate;
    @Autowired MockMvc mvc;
    TomatoPrincipal register(Role role) {
        var result=auth.register(new RegisterRequest(UUID.randomUUID()+"@example.invalid","SecurePass123!",role.name(),
            null,null,null,"Test restaurant",null));
        return new TomatoPrincipal(result.id(),result.email(),result.role());
    }
    @Test void availabilityLocationAndAuthorization() throws Exception {
        var rider=register(Role.RIDER);
        var other=register(Role.RIDER);
        var customer=register(Role.CUSTOMER);
        var id=riders.me(rider).id();
        assertThat(riders.me(rider).capacity()).isEqualTo(2);
        assertThat(riders.availability(rider,false).available()).isFalse();
        assertThat(riders.availability(rider,true).available()).isTrue();
        String token=jwt.generate(users.findById(customer.userId()).orElseThrow());
        mvc.perform(patch("/api/riders/me/availability").header("Authorization","Bearer "+token)
            .contentType("application/json").content("{\"available\":true}")).andExpect(status().isForbidden());
        String riderToken=jwt.generate(users.findById(rider.userId()).orElseThrow());
        mvc.perform(post("/api/riders/"+id+"/location").header("Authorization","Bearer "+riderToken)
            .contentType("application/json").content("{\"latitude\":91,\"longitude\":0}")).andExpect(status().isBadRequest());
        var otherId=riders.me(other).id();
        assertThatThrownBy(() -> riders.updateLocation(rider,otherId,new LocationRequest(1.0,2.0)))
            .isInstanceOfSatisfying(ApiException.class,e -> assertThat(e.status()).isEqualTo(HttpStatus.NOT_FOUND));
        var first=riders.updateLocation(rider,id,new LocationRequest(12.9716,77.5946));
        assertThat(riders.location(rider,id)).isEqualTo(first);
        assertThat(geo.nearby(12.9716,77.5946,1)).contains(id);
        assertThat(riders.nearby(12.9716,77.5946,1)).contains(id);
        var second=riders.updateLocation(rider,id,new LocationRequest(13.0,77.6));
        assertThat(riders.location(rider,id)).isEqualTo(second);
        assertThat(geo.nearby(12.9716,77.5946,1)).doesNotContain(id);
        assertThat(geo.nearby(13.0,77.6,1)).contains(id);
        riders.updateLocation(rider,id,new LocationRequest(89.0,20.0));
        assertThat(geo.nearby(89.0,20.0,1)).contains(id);
        assertThat(riders.availability(rider,false).available()).isFalse();
        assertThat(riders.nearby(89.0,20.0,1)).doesNotContain(id);
    }
    @Test void staleDetectionPersistsAndRepeatsSafely() {
        var rider=register(Role.RIDER);
        var id=riders.me(rider).id();
        riders.availability(rider,true);
        riders.updateLocation(rider,id,new LocationRequest(10.0,20.0));
        jdbc.update("update rider_profiles set last_location_at=now()-interval '61 seconds', online_since=now()-interval '61 seconds' where id=?",id);
        assertThat(riders.markStaleOffline()).isGreaterThanOrEqualTo(1);
        assertThat(riders.me(rider).available()).isFalse();
        assertThat(riders.markStaleOffline()).isZero();
        assertThat(riders.nearby(10,20,1)).doesNotContain(id);
    }
    @Test void capacityAndOfflineGuardUsePersistedAssignments() {
        var rider=register(Role.RIDER);
        var customer=register(Role.CUSTOMER);
        var restaurant=register(Role.RESTAURANT);
        var item=menus.create(restaurant.userId(),new ItemRequest("Dosa","Description",new BigDecimal("5.00"),null,true,"Breakfast"));
        var ids=new ArrayList<UUID>();
        for(int i=0;i<3;i++) ids.add(orders.place(customer,new CreateRequest(item.restaurantId(),List.of(new LineRequest(item.id(),1))),null).id());
        var rid=riders.me(rider).id();
        riders.availability(rider,true);
        // Fixture assignments exercise database constraints without a public assignment API.
        jdbc.update("update orders set status='READY',payment_status='PAID' where id in (?,?,?)",ids.get(0),ids.get(1),ids.get(2));
        jdbc.update("update orders set assigned_rider_id=? where id=?",rid,ids.get(0));
        jdbc.update("update orders set assigned_rider_id=? where id=?",rid,ids.get(1));
        assertThat(riders.me(rider).activeOrders()).isEqualTo(2);
        assertThatThrownBy(() -> jdbc.update("update orders set assigned_rider_id=? where id=?",rid,ids.get(2)))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> riders.availability(rider,false)).isInstanceOfSatisfying(ApiException.class,
            e -> assertThat(e.status()).isEqualTo(HttpStatus.CONFLICT));
        assertThatThrownBy(() -> jdbc.update("update rider_profiles set capacity=1 where id=?",rid))
            .isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("update orders set status='CANCELLED' where id in (?,?)",ids.get(0),ids.get(1));
        riders.availability(rider,false);
        assertThatThrownBy(() -> jdbc.update("update orders set assigned_rider_id=? where id=?",rid,ids.get(2)))
            .isInstanceOf(DataIntegrityViolationException.class);
    }
}
