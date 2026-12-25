package com.tomato.tracking.service;

import com.tomato.common.exception.ApiException;
import com.tomato.order.repository.FoodOrderRepository;
import com.tomato.order.entity.OrderStatus;
import com.tomato.tracking.dto.TrackingFrame;
import com.tomato.tracking.dto.TrackingSnapshot;
import com.tomato.tracking.entity.TrackingEvent;
import com.tomato.tracking.repository.TrackingEventRepository;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Internal replay reader. Callers must establish order ownership before using it. */
@Service
public class TrackingReplayService {
    private final TrackingEventRepository events;
    private final FoodOrderRepository orders;
    private final RiderGeoStore locations;
    private final DeliveryEtaEstimator eta;
    private final Clock clock;

    public TrackingReplayService(TrackingEventRepository events, FoodOrderRepository orders,
            RiderGeoStore locations, DeliveryEtaEstimator eta, Clock clock) {
        this.events = events;
        this.orders = orders;
        this.locations = locations;
        this.eta = eta;
        this.clock = clock;
    }

    /** Reads the snapshot and its journal watermark from one PostgreSQL snapshot. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<TrackingFrame> initial(UUID orderId, String lastEventId) {
        if (lastEventId != null && !lastEventId.isBlank()) {
            try {
                UUID cursor = UUID.fromString(lastEventId);
                return replay(orderId, cursor);
            } catch (IllegalArgumentException | TrackingEventRepository.UnknownTrackingEventException unavailable) {
                // An invalid or foreign cursor cannot be used for this order.
            }
        }
        return List.of(snapshot(orderId));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<TrackingFrame> replay(UUID orderId, UUID cursor) {
        return events.after(orderId, cursor, 100).stream().map(this::frame).toList();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public boolean isTerminalAtCursor(UUID orderId, UUID cursor) {
        var status = orders.findById(orderId).orElseThrow(() -> ApiException.notFound("Order not found")).getStatus();
        return (status == OrderStatus.DELIVERED || status == OrderStatus.CANCELLED)
                && events.latest(orderId).map(TrackingEvent::id).filter(id -> id.equals(cursor)).isPresent();
    }

    private TrackingFrame frame(TrackingEvent event) {
        return new TrackingFrame(event.id(), event.type().name(), event);
    }

    private TrackingFrame snapshot(UUID orderId) {
        var order = orders.findById(orderId).orElseThrow(() -> ApiException.notFound("Order not found"));
        var restaurant = order.getRestaurant();
        var publicRestaurant = new TrackingSnapshot.Restaurant(restaurant.getId(), restaurant.getRestaurantName(),
                restaurant.getPickupLatitude(), restaurant.getPickupLongitude());
        var rider = order.getAssignedRider();
        com.tomato.tracking.dto.LocationResponse location = null;
        if (rider != null) {
            try { location = locations.get(rider.getId()).orElse(null); }
            catch (DataAccessException unavailable) { /* Location is optional in a snapshot. */ }
        }
        var customer = order.getCustomer();
        var estimated = eta.estimate(order.getStatus(),
                new DeliveryEtaEstimator.Coordinates(publicRestaurant.latitude(), publicRestaurant.longitude()),
                location == null ? null : new DeliveryEtaEstimator.Coordinates(location.latitude(), location.longitude()),
                new DeliveryEtaEstimator.Coordinates(customer.getLatitude(), customer.getLongitude()), clock.instant()).orElse(null);
        var snapshot = new TrackingSnapshot(orderId, order.getStatus(), publicRestaurant,
                rider == null ? null : new TrackingSnapshot.Rider(rider.getId()), location, estimated);
        UUID watermark = events.latest(orderId).map(TrackingEvent::id).orElse(null);
        return new TrackingFrame(watermark, "TRACKING_SNAPSHOT", snapshot);
    }
}
