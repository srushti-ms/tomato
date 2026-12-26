package com.tomato.support.service;

import com.tomato.support.dto.SupportDtos.OrderContext;

/** Identifies the current waiting stage without claiming an unobserved cause. */
public final class DeliveryDelayClassifier {
    public enum Stage { PAYMENT, RESTAURANT_ACCEPTANCE, PREPARATION, RIDER_ASSIGNMENT,
        PICKUP, DELIVERY, INSUFFICIENT_DATA }

    public record Assessment(Stage stage, String evidence, boolean causeConfirmed) {}

    public Assessment assess(OrderContext order) {
        if (order == null || order.status() == null) return unknown();
        if (!"PAID".equals(order.paymentStatus()) && "PLACED".equals(order.status()))
            return new Assessment(Stage.PAYMENT, "Payment is not yet confirmed.", false);
        return switch (order.status()) {
            case "PLACED" -> new Assessment(Stage.RESTAURANT_ACCEPTANCE,
                    "The restaurant has not accepted the order yet.", false);
            case "ACCEPTED" -> new Assessment(Stage.PREPARATION,
                    "The restaurant has accepted the order and has not marked it ready.", false);
            case "READY" -> order.riderAssigned()
                    ? new Assessment(Stage.PICKUP, "A rider is assigned and pickup is not yet confirmed.", false)
                    : new Assessment(Stage.RIDER_ASSIGNMENT, "The order is ready and no rider is assigned yet.", false);
            case "PICKED_UP" -> new Assessment(Stage.DELIVERY, "The order has been picked up and delivery is not yet confirmed.", false);
            default -> unknown();
        };
    }

    private Assessment unknown() {
        return new Assessment(Stage.INSUFFICIENT_DATA, "A specific reason for a delay is not available.", false);
    }
}
