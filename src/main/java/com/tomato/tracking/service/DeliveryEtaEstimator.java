package com.tomato.tracking.service;

import com.tomato.order.entity.OrderStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Straight-line estimate using configured speed and allowances. */
@Component
public class DeliveryEtaEstimator {
    public record Coordinates(Double latitude, Double longitude) {
        boolean valid() {
            return latitude != null && longitude != null && Double.isFinite(latitude)
                    && Double.isFinite(longitude) && latitude >= -90 && latitude <= 90
                    && longitude >= -180 && longitude <= 180;
        }
    }

    private final double speedKmh;
    private final Duration preparation;
    private final Duration deliveryAllowance;

    public DeliveryEtaEstimator(@Value("${tomato.tracking.speed-kmh:25}") double speedKmh,
            @Value("${tomato.tracking.preparation-minutes:15}") long preparationMinutes,
            @Value("${tomato.tracking.delivery-allowance-minutes:5}") long deliveryMinutes) {
        if (!Double.isFinite(speedKmh) || speedKmh <= 0 || preparationMinutes < 0 || deliveryMinutes < 0)
            throw new IllegalArgumentException("Invalid tracking ETA configuration");
        this.speedKmh = speedKmh;
        this.preparation = Duration.ofMinutes(preparationMinutes);
        this.deliveryAllowance = Duration.ofMinutes(deliveryMinutes);
    }

    public Optional<Instant> estimate(OrderStatus status, Coordinates restaurant, Coordinates rider,
            Coordinates destination, Instant now) {
        if (status == null || now == null || status == OrderStatus.CANCELLED) return Optional.empty();
        if (status == OrderStatus.DELIVERED) return Optional.empty();
        if (!valid(destination)) return Optional.empty();
        double kilometers;
        Duration allowance = deliveryAllowance;
        if (status == OrderStatus.PICKED_UP) {
            if (!valid(rider)) return Optional.empty();
            kilometers = distance(rider, destination);
        } else {
            if (!valid(restaurant)) return Optional.empty();
            kilometers = distance(restaurant, destination);
            if (rider != null && rider.valid()) kilometers += distance(rider, restaurant);
            else return Optional.empty();
            if (status == OrderStatus.PLACED || status == OrderStatus.ACCEPTED) allowance = allowance.plus(preparation);
        }
        long travelSeconds = (long) Math.ceil(kilometers / speedKmh * 3600);
        return Optional.of(now.plus(allowance).plusSeconds(travelSeconds));
    }

    private boolean valid(Coordinates coordinates) { return coordinates != null && coordinates.valid(); }

    private double distance(Coordinates a, Coordinates b) {
        return RiderGeoStore.distanceKm(a.latitude(), a.longitude(), b.latitude(), b.longitude());
    }
}
