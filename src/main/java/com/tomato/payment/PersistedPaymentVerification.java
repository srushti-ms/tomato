package com.tomato.payment;

import com.tomato.order.FoodOrderRepository;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class PersistedPaymentVerification implements PaymentVerification {
    private final FoodOrderRepository orders;
    public PersistedPaymentVerification(FoodOrderRepository orders) { this.orders=orders; }
    @Override public boolean isPaid(UUID orderId) {
        return orders.findById(orderId).map(o -> o.getPaymentStatus() == OrderPaymentStatus.PAID).orElse(false);
    }
}
