package com.tomato.order;

import com.tomato.auth.security.*;
import com.tomato.auth.service.*;
import com.tomato.auth.dto.RegisterRequest;
import com.tomato.common.exception.ApiException;
import com.tomato.menu.dto.*;
import com.tomato.menu.entity.*;
import com.tomato.menu.repository.*;
import com.tomato.menu.service.*;
import com.tomato.menu.dto.MenuDtos.*;
import com.tomato.order.dto.*;
import com.tomato.order.entity.*;
import com.tomato.order.repository.*;
import com.tomato.order.service.*;
import com.tomato.order.dto.OrderDtos.*;
import com.tomato.payment.service.PaymentVerification;
import com.tomato.user.entity.*;
import com.tomato.user.repository.*;
import com.tomato.user.dto.*;
import com.tomato.restaurant.entity.*;
import com.tomato.rider.entity.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.utility.DockerImageName;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class OrderManagementIT {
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
    }
    @Autowired AuthService auth;
    @Autowired MenuService menus;
    @Autowired OrderService orders;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;
    @Autowired FoodOrderRepository orderRepository;
    @Autowired MockMvc mvc;
    @MockitoBean PaymentVerification payments;
    @MockitoBean RiderOrderAuthorization riders;
    TomatoPrincipal customer, restaurant, otherRestaurant, rider;
    UUID restaurantId;
    ItemResponse item;

    TomatoPrincipal register(Role role) {
        var email=UUID.randomUUID()+"@example.com";
        var result=auth.register(new RegisterRequest(email,"SecurePass123!",role.name(),null,null,null,"Test restaurant",null));
        return new TomatoPrincipal(result.id(),result.email(),result.role());
    }
    ItemRequest itemRequest(String name,String price,boolean available) {
        return new ItemRequest(name,"Description",new BigDecimal(price),null,available,"Breakfast");
    }
    @BeforeEach void setUp() {
        customer=register(Role.CUSTOMER); restaurant=register(Role.RESTAURANT);
        otherRestaurant=register(Role.RESTAURANT); rider=register(Role.RIDER);
        item=menus.create(restaurant.userId(),itemRequest("Dosa","12.50",true));
        restaurantId=item.restaurantId();
    }
    CreateRequest request(LineRequest... lines) { return new CreateRequest(restaurantId,List.of(lines)); }
    CreateRequest one() { return request(new LineRequest(item.id(),2)); }
    void expect(org.assertj.core.api.ThrowableAssert.ThrowingCallable call,HttpStatus status) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class,e -> assertThat(e.status()).isEqualTo(status));
    }
    @Test void menuCrudAndOwnership() {
        assertThat(menus.ownMenu(restaurant.userId())).hasSize(1);
        expect(() -> menus.update(otherRestaurant.userId(),item.id(),itemRequest("Other","1.00",true)),HttpStatus.NOT_FOUND);
        var updated=menus.update(restaurant.userId(),item.id(),itemRequest("Idli","15.00",true));
        assertThat(updated.name()).isEqualTo("Idli");
        assertThat(menus.publicMenu(restaurantId)).hasSize(1);
        menus.deactivate(restaurant.userId(),item.id());
        assertThat(menus.publicMenu(restaurantId)).isEmpty();
        assertThat(menus.ownMenu(restaurant.userId())).hasSize(1);
        menus.setActive(restaurantId,false);
        expect(() -> menus.publicMenu(restaurantId),HttpStatus.NOT_FOUND);
    }
    @Test void rolesAreEnforcedAtHttpBoundary() throws Exception {
        String token=jwt.generate(users.findById(customer.userId()).orElseThrow());
        mvc.perform(get("/api/restaurant/menu-items").header("Authorization","Bearer "+token))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/orders")).andExpect(status().isUnauthorized());
    }
    @Test void multipleItemsAndSnapshots() {
        var second=menus.create(restaurant.userId(),itemRequest("Idli","5.25",true));
        var placed=orders.place(customer,request(new LineRequest(item.id(),2),new LineRequest(second.id(),3)),null);
        assertThat(placed.total()).isEqualByComparingTo("40.75");
        menus.update(restaurant.userId(),item.id(),itemRequest("Changed","99.00",true));
        var historical=orders.get(customer,placed.id());
        var snapshot=historical.items().stream().filter(i -> i.menuItemId().equals(item.id())).findFirst().orElseThrow();
        assertThat(snapshot.name()).isEqualTo("Dosa");
        assertThat(snapshot.unitPrice()).isEqualByComparingTo("12.50");
        assertThat(historical.total()).isEqualByComparingTo("40.75");
    }
    @Test void rejectsUnavailableAndCrossRestaurantItems() {
        var foreign=menus.create(otherRestaurant.userId(),itemRequest("Other","2.00",true));
        expect(() -> orders.place(customer,request(new LineRequest(foreign.id(),1)),null),HttpStatus.BAD_REQUEST);
        menus.deactivate(restaurant.userId(),item.id());
        expect(() -> orders.place(customer,one(),null),HttpStatus.BAD_REQUEST);
    }
    @Test void invalidOrdersDoNotConsumeIdempotencyKeys() {
        String key="retry-"+UUID.randomUUID();
        expect(() -> orders.place(customer,request(),key),HttpStatus.BAD_REQUEST);
        expect(() -> orders.place(customer,request(new LineRequest(item.id(),0)),key),HttpStatus.BAD_REQUEST);
        expect(() -> orders.place(customer,request(new LineRequest(item.id(),-1)),key),HttpStatus.BAD_REQUEST);
        expect(() -> orders.place(customer,request(new LineRequest(item.id(),101)),key),HttpStatus.BAD_REQUEST);
        expect(() -> orders.place(customer,request(new LineRequest(item.id(),1),
                new LineRequest(item.id(),1)),key),HttpStatus.BAD_REQUEST);
        expect(() -> orders.place(customer,request(new LineRequest(UUID.randomUUID(),1)),key),HttpStatus.BAD_REQUEST);
        assertThat(orders.history(customer,0,10).totalElements()).isZero();
        var retried=orders.place(customer,one(),key);
        assertThat(orders.place(customer,one(),key).id()).isEqualTo(retried.id());
        var separate=orders.place(customer,one(),key+"-new");
        assertThat(separate.id()).isNotEqualTo(retried.id());
        assertThat(orders.history(customer,0,10).totalElements()).isEqualTo(2);
    }
    @Test void concurrentRetriesAndPayloadMismatch() throws Exception {
        int workers=8;
        var gate=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(workers)) {
            var futures=new ArrayList<Future<UUID>>();
            for(int i=0;i<workers;i++) futures.add(pool.submit(() -> {
                gate.await(); return orders.place(customer,one(),"concurrent-key").id();
            }));
            gate.countDown();
            var ids=new HashSet<UUID>();
            for(var f:futures) ids.add(f.get(30,TimeUnit.SECONDS));
            assertThat(ids).hasSize(1);
            assertThat(orders.history(customer,0,10).totalElements()).isEqualTo(1);
        }
        expect(() -> orders.place(customer,request(new LineRequest(item.id(),3)),"concurrent-key"),HttpStatus.CONFLICT);
    }
    @Test void accessPaginationAndPaymentGate() {
        var placed=orders.place(customer,one(),null);
        var stranger=register(Role.CUSTOMER);
        expect(() -> orders.get(stranger,placed.id()),HttpStatus.NOT_FOUND);
        expect(() -> orders.get(otherRestaurant,placed.id()),HttpStatus.NOT_FOUND);
        assertThat(orders.history(restaurant,0,1).totalElements()).isEqualTo(1);
        assertThat(orders.history(stranger,0,1).totalElements()).isZero();
        expect(() -> orders.transition(restaurant,placed.id(),OrderStatus.ACCEPTED),HttpStatus.CONFLICT);
        when(payments.isPaid(placed.id())).thenReturn(true);
        assertThat(orders.transition(restaurant,placed.id(),OrderStatus.ACCEPTED).status()).isEqualTo(OrderStatus.ACCEPTED);
        expect(() -> orders.transition(restaurant,placed.id(),OrderStatus.DELIVERED),HttpStatus.FORBIDDEN);
        assertThat(orders.transition(restaurant,placed.id(),OrderStatus.READY).status()).isEqualTo(OrderStatus.READY);
        expect(() -> orders.transition(rider,placed.id(),OrderStatus.PICKED_UP),HttpStatus.NOT_FOUND);
        when(riders.isAssigned(rider.userId(),placed.id())).thenReturn(true);
        orders.transition(rider,placed.id(),OrderStatus.PICKED_UP);
        var delivered=orders.transition(rider,placed.id(),OrderStatus.DELIVERED);
        assertThat(delivered.history()).hasSize(5);
        expect(() -> orders.transition(rider,placed.id(),OrderStatus.PICKED_UP),HttpStatus.CONFLICT);
    }
    @Test void cancellationAllowedOnlyBeforeAcceptance() {
        var placed=orders.place(customer,one(),null);
        assertThat(orders.transition(customer,placed.id(),OrderStatus.CANCELLED).status()).isEqualTo(OrderStatus.CANCELLED);
        expect(() -> orders.transition(customer,placed.id(),OrderStatus.CANCELLED),HttpStatus.FORBIDDEN);
    }
}
