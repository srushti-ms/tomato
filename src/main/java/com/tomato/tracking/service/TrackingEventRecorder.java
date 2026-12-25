package com.tomato.tracking.service;

import com.tomato.order.entity.OrderStatus;
import com.tomato.tracking.entity.TrackingEventType;
import com.tomato.tracking.repository.TrackingEventRepository;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class TrackingEventRecorder {
    private final TrackingEventRepository events;
    private final TrackingEtaService eta;
    public TrackingEventRecorder(TrackingEventRepository events, TrackingEtaService eta) { this.events = events; this.eta = eta; }

    public void status(UUID orderId, OrderStatus status) {
        events.append(orderId, TrackingEventType.ORDER_STATUS_UPDATED, "status:" + status.name(), Map.of("status", status.name()));
        eta.refresh(orderId, "status:" + status.name(), null, null);
    }

    public void assigned(UUID orderId, UUID riderId) {
        events.append(orderId, TrackingEventType.RIDER_ASSIGNED, "assigned:" + riderId, Map.of("riderId", riderId));
        eta.refresh(orderId, "assigned:" + riderId, null, null);
    }

    public void location(UUID orderId, UUID riderId, double latitude, double longitude, Instant updatedAt) {
        String revision = "location:" + riderId + ":" + updatedAt.toEpochMilli();
        if (events.append(orderId, TrackingEventType.RIDER_LOCATION_UPDATED, revision,
                Map.of("riderId", riderId, "latitude", latitude, "longitude", longitude, "updatedAt", updatedAt)).isPresent())
            eta.refresh(orderId, revision, riderId, new DeliveryEtaEstimator.Coordinates(latitude, longitude));
    }

    public void eta(UUID orderId, String revisionKey, Instant estimatedDeliveryAt) {
        events.append(orderId, TrackingEventType.ETA_UPDATED, "eta:" + revisionKey, Map.of("estimatedDeliveryAt", estimatedDeliveryAt));
    }
}
