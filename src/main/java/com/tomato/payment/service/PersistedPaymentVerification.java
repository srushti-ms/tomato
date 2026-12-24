package com.tomato.payment.service;





import com.tomato.payment.service.*;
import com.tomato.payment.repository.*;
import com.tomato.payment.entity.*;
import com.tomato.payment.dto.*;
import com.tomato.order.entity.OrderPaymentStatus;
import com.tomato.order.repository.FoodOrderRepository;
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
