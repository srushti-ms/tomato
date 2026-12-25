package com.tomato.tracking.service;

import com.tomato.order.entity.FoodOrder;
import com.tomato.order.entity.OrderStatus;
import com.tomato.order.repository.FoodOrderRepository;
import com.tomato.restaurant.entity.RestaurantProfile;
import com.tomato.rider.entity.RiderProfile;
import com.tomato.tracking.entity.TrackingEventType;
import com.tomato.tracking.repository.TrackingEventRepository;
import com.tomato.user.entity.User;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;

class TrackingEtaServiceTests {
    private final FoodOrderRepository orders = mock(FoodOrderRepository.class);
    private final RiderGeoStore locations = mock(RiderGeoStore.class);
    private final TrackingEventRepository events = mock(TrackingEventRepository.class);
    private final Instant now = Instant.parse("2026-01-01T12:00:00Z");
    private final TrackingEtaService service = new TrackingEtaService(orders, locations,
            new DeliveryEtaEstimator(25, 15, 5), events, Clock.fixed(now, ZoneOffset.UTC));
    private final UUID orderId = UUID.randomUUID(), riderId = UUID.randomUUID();

    private void order(OrderStatus status) {
        var order = mock(FoodOrder.class);
        var rider = mock(RiderProfile.class);
        var restaurant = mock(RestaurantProfile.class);
        var customer = mock(User.class);
        when(orders.findById(orderId)).thenReturn(Optional.of(order));
        when(order.getAssignedRider()).thenReturn(rider);
        when(rider.getId()).thenReturn(riderId);
        when(order.getStatus()).thenReturn(status);
        when(order.getRestaurant()).thenReturn(restaurant);
        when(order.getCustomer()).thenReturn(customer);
        when(restaurant.getPickupLatitude()).thenReturn(12.0);
        when(restaurant.getPickupLongitude()).thenReturn(77.0);
        when(customer.getLatitude()).thenReturn(12.1);
        when(customer.getLongitude()).thenReturn(77.1);
    }

    @Test void movementRecordsAnEstimateForTheAssignedRider() {
        order(OrderStatus.PICKED_UP);
        service.refresh(orderId, "movement", riderId, new DeliveryEtaEstimator.Coordinates(12.1, 77.1));
        verify(events).append(orderId, TrackingEventType.ETA_UPDATED, "eta:movement",
                Map.of("estimatedDeliveryAt", now.plusSeconds(300).toString()));
    }

    @Test void unrelatedRiderOrMissingLocationProducesNoEstimate() {
        order(OrderStatus.READY);
        service.refresh(orderId, "other", UUID.randomUUID(), new DeliveryEtaEstimator.Coordinates(12.1, 77.1));
        service.refresh(orderId, "missing", null, null);
        verifyNoInteractions(events);
    }
}
