package com.tomato.tracking.service;

import com.tomato.order.repository.FoodOrderRepository;
import com.tomato.tracking.entity.TrackingEventType;
import com.tomato.tracking.repository.TrackingEventRepository;
import com.tomato.tracking.service.DeliveryEtaEstimator.Coordinates;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/** Recalculates within the business transaction that recorded the triggering event. */
@Service
public class TrackingEtaService {
    private final FoodOrderRepository orders;
    private final RiderGeoStore locations;
    private final DeliveryEtaEstimator estimator;
    private final TrackingEventRepository events;
    private final Clock clock;

    public TrackingEtaService(FoodOrderRepository orders, RiderGeoStore locations, DeliveryEtaEstimator estimator,
            TrackingEventRepository events, Clock clock) {
        this.orders = orders;
        this.locations = locations;
        this.estimator = estimator;
        this.events = events;
        this.clock = clock;
    }

    public void refresh(UUID orderId, String revision, UUID movingRider, Coordinates currentLocation) {
        var order = orders.findById(orderId).orElse(null);
        if (order == null || order.getAssignedRider() == null) return;
        UUID riderId = order.getAssignedRider().getId();
        var now = clock.instant();
        Coordinates rider = null;
        if (movingRider != null) {
            if (!movingRider.equals(riderId)) return;
            rider = currentLocation;
        } else {
            try {
                var location = locations.get(riderId).orElse(null);
                if (location != null && !location.updatedAt().isBefore(now.minus(Duration.ofSeconds(60))))
                    rider = new Coordinates(location.latitude(), location.longitude());
            } catch (DataAccessException unavailable) { return; }
        }
        var restaurant = order.getRestaurant();
        var customer = order.getCustomer();
        estimator.estimate(order.getStatus(), new Coordinates(restaurant.getPickupLatitude(), restaurant.getPickupLongitude()),
                rider, new Coordinates(customer.getLatitude(), customer.getLongitude()), now)
                .ifPresent(eta -> events.append(orderId, TrackingEventType.ETA_UPDATED, "eta:" + revision,
                        Map.of("estimatedDeliveryAt", eta.toString())));
    }
}
