package com.tomato.tracking.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.order.entity.FoodOrder;
import com.tomato.order.entity.OrderStatus;
import com.tomato.order.repository.FoodOrderRepository;
import com.tomato.restaurant.entity.RestaurantProfile;
import com.tomato.tracking.entity.TrackingEvent;
import com.tomato.tracking.entity.TrackingEventType;
import com.tomato.tracking.repository.TrackingEventRepository;
import com.tomato.user.entity.User;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class TrackingReplayServiceTests {
    private final TrackingEventRepository events = mock(TrackingEventRepository.class);
    private final FoodOrderRepository orders = mock(FoodOrderRepository.class);
    private final RiderGeoStore locations = mock(RiderGeoStore.class);
    private final TrackingReplayService service = new TrackingReplayService(events, orders, locations,
            new DeliveryEtaEstimator(25, 15, 5), Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
    private final UUID orderId = UUID.randomUUID(), cursor = UUID.randomUUID();

    @Test void replaysInJournalOrder() {
        var payload = new ObjectMapper().createObjectNode().put("status", "READY");
        var first = new TrackingEvent(UUID.randomUUID(), orderId, 2, TrackingEventType.ORDER_STATUS_UPDATED, Instant.EPOCH, payload);
        var second = new TrackingEvent(UUID.randomUUID(), orderId, 3, TrackingEventType.ORDER_STATUS_UPDATED, Instant.EPOCH, payload);
        when(events.after(orderId, cursor, 100)).thenReturn(List.of(first, second));
        assertThat(service.initial(orderId, cursor.toString())).extracting(f -> f.id()).containsExactly(first.id(), second.id());
    }

    @Test void unknownAndMalformedCursorsReturnSnapshotWithWatermark() {
        var order = mock(FoodOrder.class);
        var restaurant = mock(RestaurantProfile.class);
        var customer = mock(User.class);
        when(orders.findById(orderId)).thenReturn(Optional.of(order));
        when(order.getRestaurant()).thenReturn(restaurant);
        when(order.getCustomer()).thenReturn(customer);
        when(order.getStatus()).thenReturn(OrderStatus.DELIVERED);
        var latest = new TrackingEvent(UUID.randomUUID(), orderId, 1, TrackingEventType.ORDER_STATUS_UPDATED,
                Instant.EPOCH, new ObjectMapper().createObjectNode());
        when(events.latest(orderId)).thenReturn(Optional.of(latest));
        when(events.after(orderId, cursor, 100)).thenThrow(new TrackingEventRepository.UnknownTrackingEventException());
        for (String value : new String[]{null, "invalid", cursor.toString()}) {
            var frame = service.initial(orderId, value).getFirst();
            assertThat(frame.event()).isEqualTo("TRACKING_SNAPSHOT");
            assertThat(frame.id()).isEqualTo(latest.id());
        }
        assertThat(service.isTerminalAtCursor(orderId, latest.id())).isTrue();
        assertThat(service.isTerminalAtCursor(orderId, cursor)).isFalse();
    }
}
