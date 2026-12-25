package com.tomato.tracking.dto;

import com.tomato.order.entity.OrderStatus;
import java.time.Instant;
import java.util.UUID;

public record TrackingSnapshot(UUID orderId, OrderStatus status, Restaurant restaurant,
                               Rider rider, LocationResponse riderLocation, Instant estimatedDeliveryAt) {
    public record Restaurant(UUID id, String name, Double latitude, Double longitude) {}
    public record Rider(UUID id) {}
}
