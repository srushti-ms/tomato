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
    public TrackingEventRecorder(TrackingEventRepository events) { this.events = events; }

    public void status(UUID orderId, OrderStatus status) {
        events.append(orderId, TrackingEventType.ORDER_STATUS_UPDATED, "status:" + status.name(), Map.of("status", status.name()));
    }

    public void assigned(UUID orderId, UUID riderId) {
        events.append(orderId, TrackingEventType.RIDER_ASSIGNED, "assigned:" + riderId, Map.of("riderId", riderId));
    }

    public void location(UUID orderId, UUID riderId, double latitude, double longitude, Instant updatedAt) {
        events.append(orderId, TrackingEventType.RIDER_LOCATION_UPDATED, "location:" + riderId + ":" + updatedAt.toEpochMilli(),
                Map.of("riderId", riderId, "latitude", latitude, "longitude", longitude, "updatedAt", updatedAt));
    }

    public void eta(UUID orderId, String revisionKey, Instant estimatedDeliveryAt) {
        events.append(orderId, TrackingEventType.ETA_UPDATED, "eta:" + revisionKey, Map.of("estimatedDeliveryAt", estimatedDeliveryAt));
    }
}
