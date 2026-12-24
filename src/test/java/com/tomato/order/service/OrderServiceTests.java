package com.tomato.order.service;
import com.tomato.order.dto.OrderDtos;
import com.tomato.menu.repository.MenuItemRepository;
import com.tomato.order.entity.FoodOrder;
import com.tomato.order.entity.IdempotencyRecord;
import com.tomato.order.entity.OrderStatus;
import com.tomato.order.repository.FoodOrderRepository;
import com.tomato.order.repository.IdempotencyRepository;
import com.tomato.restaurant.service.RestaurantService;

import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.exception.ApiException;
import com.tomato.menu.dto.*;
import com.tomato.menu.entity.*;
import com.tomato.menu.repository.*;
import com.tomato.menu.service.*;
import com.tomato.order.dto.OrderDtos.*;
import com.tomato.payment.service.PaymentVerification;
import com.tomato.user.entity.*;
import com.tomato.user.repository.*;
import com.tomato.user.dto.*;
import com.tomato.restaurant.entity.*;
import com.tomato.rider.entity.*;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class OrderServiceTests {
    final UUID customerId=UUID.randomUUID(), restaurantId=UUID.randomUUID(), itemId=UUID.randomUUID();
    final UserRepository users=mock(UserRepository.class);
    final RestaurantService restaurants=mock(RestaurantService.class);
    final MenuService menu=mock(MenuService.class);
    final FoodOrderRepository orders=mock(FoodOrderRepository.class);
    final IdempotencyRepository keys=mock(IdempotencyRepository.class);
    final PaymentVerification payments=mock(PaymentVerification.class);
    final RiderOrderAuthorization riders=mock(RiderOrderAuthorization.class);
    final OrderService service=new OrderService(users,restaurants,menu,orders,keys,payments,riders,
            mock(com.tomato.dispatch.service.DispatchService.class), mock(com.tomato.tracking.service.TrackingEventRecorder.class));
    final User customer=mock(User.class);
    final RestaurantProfile restaurant=mock(RestaurantProfile.class);
    final MenuItem item=mock(MenuItem.class);
    final TomatoPrincipal principal=new TomatoPrincipal(customerId,"customer@example.com",Role.CUSTOMER);

    @BeforeEach void setUp() {
        when(customer.getId()).thenReturn(customerId); when(customer.getRole()).thenReturn(Role.CUSTOMER);
        when(restaurant.getId()).thenReturn(restaurantId); when(restaurant.isActive()).thenReturn(true);
        when(item.getId()).thenReturn(itemId); when(item.getRestaurant()).thenReturn(restaurant);
        when(item.isAvailable()).thenReturn(true); when(item.getName()).thenReturn("Dosa");
        when(item.getPrice()).thenReturn(new BigDecimal("12.50"));
        when(users.lockById(customerId)).thenReturn(Optional.of(customer));
        when(restaurants.requireActive(restaurantId)).thenReturn(restaurant);
        when(menu.availableForOrder(eq(restaurantId),any())).thenAnswer(inv -> item.isAvailable() && item.getRestaurant().getId().equals(restaurantId) ? Map.of(itemId,item) : Map.of());
        when(orders.saveAndFlush(any())).thenAnswer(i -> {
            FoodOrder o=i.getArgument(0);
            if(o.getId()==null) ReflectionTestUtils.setField(o,"id",UUID.randomUUID());
            return o;
        });
        when(keys.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    }
    CreateRequest request(int quantity) { return new CreateRequest(restaurantId,List.of(new LineRequest(itemId,quantity))); }
    void expectStatus(org.assertj.core.api.ThrowableAssert.ThrowingCallable action, HttpStatus status) {
        assertThatThrownBy(action).isInstanceOfSatisfying(ApiException.class,e -> assertThat(e.status()).isEqualTo(status));
    }
    @Test void calculatesTotalAndSnapshotsPriceAndName() {
        var response=service.place(principal,request(3),null);
        assertThat(response.total()).isEqualByComparingTo("37.50");
        assertThat(response.status()).isEqualTo(OrderStatus.PLACED);
        assertThat(response.items().getFirst().unitPrice()).isEqualByComparingTo("12.50");
        assertThat(response.items().getFirst().name()).isEqualTo("Dosa");
        when(item.getPrice()).thenReturn(new BigDecimal("99.00"));
        when(item.getName()).thenReturn("New name");
        var order=org.mockito.ArgumentCaptor.forClass(FoodOrder.class);
        verify(orders).saveAndFlush(order.capture());
        assertThat(OrderDtos.OrderResponse.from(order.getValue()).items().getFirst().unitPrice()).isEqualByComparingTo("12.50");
        assertThat(OrderDtos.OrderResponse.from(order.getValue()).items().getFirst().name()).isEqualTo("Dosa");
    }
    @Test void multipleItemsUseServerPrices() {
        MenuItem second=mock(MenuItem.class);
        UUID secondId=UUID.randomUUID();
        when(second.getId()).thenReturn(secondId); when(second.getRestaurant()).thenReturn(restaurant);
        when(second.isAvailable()).thenReturn(true); when(second.getName()).thenReturn("Idli");
        when(second.getPrice()).thenReturn(new BigDecimal("5.25"));
        when(menu.availableForOrder(eq(restaurantId),any())).thenReturn(Map.of(itemId,item,secondId,second));
        var result=service.place(principal,new CreateRequest(restaurantId,
            List.of(new LineRequest(itemId,2),new LineRequest(secondId,3))),null);
        assertThat(result.total()).isEqualByComparingTo("40.75");
        assertThat(result.items()).hasSize(2);
    }
    @Test void unavailableAndCrossRestaurantItemsAreRejected() {
        when(item.isAvailable()).thenReturn(false);
        expectStatus(() -> service.place(principal,request(1),null),HttpStatus.BAD_REQUEST);
        when(item.isAvailable()).thenReturn(true);
        RestaurantProfile other=mock(RestaurantProfile.class);
        when(other.getId()).thenReturn(UUID.randomUUID()); when(item.getRestaurant()).thenReturn(other);
        expectStatus(() -> service.place(principal,request(1),null),HttpStatus.BAD_REQUEST);
        verify(orders,never()).saveAndFlush(any());
    }
    @Test void missingItemAndInactiveRestaurantAreRejected() {
        when(menu.availableForOrder(eq(restaurantId),any())).thenReturn(Map.of());
        expectStatus(() -> service.place(principal,request(1),null),HttpStatus.BAD_REQUEST);
        when(restaurants.requireActive(restaurantId)).thenThrow(ApiException.notFound("Active restaurant not found"));
        expectStatus(() -> service.place(principal,request(1),null),HttpStatus.NOT_FOUND);
    }
    @Test void idempotentRetryReturnsOriginalAndChangedPayloadConflicts() {
        var first=service.place(principal,request(2),"retry-key");
        var captor=org.mockito.ArgumentCaptor.forClass(IdempotencyRecord.class);
        verify(keys).saveAndFlush(captor.capture());
        when(keys.findByCustomer_IdAndRequestKey(customerId,"retry-key")).thenReturn(Optional.of(captor.getValue()));
        var retry=service.place(principal,request(2),"retry-key");
        assertThat(retry.id()).isEqualTo(first.id());
        expectStatus(() -> service.place(principal,request(3),"retry-key"),HttpStatus.CONFLICT);
        verify(orders,times(1)).saveAndFlush(any());
    }
    @Test void rejectsDuplicateLinesAndInvalidKey() {
        var duplicate=new CreateRequest(restaurantId,List.of(new LineRequest(itemId,1),new LineRequest(itemId,1)));
        expectStatus(() -> service.place(principal,duplicate,null),HttpStatus.BAD_REQUEST);
        expectStatus(() -> service.place(principal,request(1),"bad key"),HttpStatus.BAD_REQUEST);
    }
    @Test void unpaidAcceptanceIsBlockedAndInvalidTransitionsConflict() {
        var order=new FoodOrder(customer,restaurant);
        UUID orderId=UUID.randomUUID(); ReflectionTestUtils.setField(order,"id",orderId);
        UUID ownerId=UUID.randomUUID();
        var owner=new TomatoPrincipal(ownerId,"restaurant@example.com",Role.RESTAURANT);
        when(orders.lockById(orderId)).thenReturn(Optional.of(order));
        when(restaurants.findOwned(ownerId)).thenReturn(Optional.of(restaurant));
        expectStatus(() -> service.transition(owner,orderId,OrderStatus.ACCEPTED),HttpStatus.CONFLICT);
        expectStatus(() -> service.transition(owner,orderId,OrderStatus.READY),HttpStatus.CONFLICT);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PLACED);
    }
    @Test void verifiedPaymentAllowsOnlyValidRestaurantTransitions() {
        var order=new FoodOrder(customer,restaurant);
        UUID orderId=UUID.randomUUID(), ownerId=UUID.randomUUID();
        ReflectionTestUtils.setField(order,"id",orderId);
        var owner=new TomatoPrincipal(ownerId,"restaurant@example.com",Role.RESTAURANT);
        var actor=mock(User.class);
        when(actor.getRole()).thenReturn(Role.RESTAURANT);
        when(users.findById(ownerId)).thenReturn(Optional.of(actor));
        when(orders.lockById(orderId)).thenReturn(Optional.of(order));
        when(restaurants.findOwned(ownerId)).thenReturn(Optional.of(restaurant));
        when(payments.isPaid(orderId)).thenReturn(true);
        assertThat(service.transition(owner,orderId,OrderStatus.ACCEPTED).status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(service.transition(owner,orderId,OrderStatus.READY).status()).isEqualTo(OrderStatus.READY);
        expectStatus(() -> service.transition(owner,orderId,OrderStatus.PICKED_UP),HttpStatus.FORBIDDEN);
        verify(payments,times(1)).isPaid(orderId);
    }
    @Test void unassignedRiderCannotAccessOrUpdateOrder() {
        var order=new FoodOrder(customer,restaurant);
        UUID orderId=UUID.randomUUID();
        var rider=new TomatoPrincipal(UUID.randomUUID(),"rider@example.com",Role.RIDER);
        when(orders.findById(orderId)).thenReturn(Optional.of(order));
        when(orders.lockById(orderId)).thenReturn(Optional.of(order));
        expectStatus(() -> service.get(rider,orderId),HttpStatus.NOT_FOUND);
        expectStatus(() -> service.transition(rider,orderId,OrderStatus.PICKED_UP),HttpStatus.NOT_FOUND);
    }
    @Test void customerCannotReadAnotherCustomersOrder() {
        var order=new FoodOrder(customer,restaurant);
        UUID id=UUID.randomUUID(); when(orders.findById(id)).thenReturn(Optional.of(order));
        var stranger=new TomatoPrincipal(UUID.randomUUID(),"other@example.com",Role.CUSTOMER);
        expectStatus(() -> service.get(stranger,id),HttpStatus.NOT_FOUND);
    }
    @Test void stateMachineRejectsSkipsAndTerminalChanges() {
        assertThat(OrderStatus.PLACED.permits(OrderStatus.ACCEPTED)).isTrue();
        assertThat(OrderStatus.ACCEPTED.permits(OrderStatus.READY)).isTrue();
        assertThat(OrderStatus.READY.permits(OrderStatus.PICKED_UP)).isTrue();
        assertThat(OrderStatus.PICKED_UP.permits(OrderStatus.DELIVERED)).isTrue();
        assertThat(OrderStatus.PLACED.permits(OrderStatus.DELIVERED)).isFalse();
        assertThat(OrderStatus.DELIVERED.permits(OrderStatus.CANCELLED)).isFalse();
    }
}
