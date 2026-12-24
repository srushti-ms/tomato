package com.tomato.tracking.service;

import com.tomato.order.entity.OrderStatus;
import com.tomato.tracking.service.DeliveryEtaEstimator.Coordinates;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class DeliveryEtaEstimatorTests {
    private final DeliveryEtaEstimator estimator = new DeliveryEtaEstimator(25, 15, 5);
    private final Instant now = Instant.parse("2026-01-01T12:00:00Z");
    private final Coordinates origin = new Coordinates(12.0, 77.0);
    private final Coordinates destination = new Coordinates(12.1, 77.1);

    @Test void preparationAndDeliveryAllowancesDependOnStatus() {
        var placed = estimator.estimate(OrderStatus.PLACED, origin, origin, destination, now).orElseThrow();
        var ready = estimator.estimate(OrderStatus.READY, origin, origin, destination, now).orElseThrow();
        assertThat(placed).isEqualTo(ready.plusSeconds(900));
    }

    @Test void missingOrInvalidCoordinatesDoNotProduceAnEstimate() {
        assertThat(estimator.estimate(OrderStatus.READY, origin, null, destination, now)).isEmpty();
        assertThat(estimator.estimate(OrderStatus.READY, null, origin, destination, now)).isEmpty();
        assertThat(estimator.estimate(OrderStatus.PICKED_UP, origin, new Coordinates(Double.NaN, 0.0), destination, now)).isEmpty();
    }

    @Test void movementChangesEstimateAndTerminalStatesHaveNone() {
        var initial = estimator.estimate(OrderStatus.PICKED_UP, origin, origin, destination, now).orElseThrow();
        var moved = estimator.estimate(OrderStatus.PICKED_UP, origin, destination, destination, now).orElseThrow();
        assertThat(moved).isBefore(initial);
        assertThat(estimator.estimate(OrderStatus.DELIVERED, origin, origin, destination, now)).isEmpty();
        assertThat(estimator.estimate(OrderStatus.CANCELLED, origin, origin, destination, now)).isEmpty();
    }

    @Test void rejectsInvalidConfiguration() {
        assertThatIllegalArgumentException().isThrownBy(() -> new DeliveryEtaEstimator(0, 15, 5));
        assertThatIllegalArgumentException().isThrownBy(() -> new DeliveryEtaEstimator(25, -1, 5));
    }
}
