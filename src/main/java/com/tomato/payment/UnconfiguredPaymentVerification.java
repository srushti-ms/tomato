package com.tomato.payment;

import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class UnconfiguredPaymentVerification implements PaymentVerification {
    @Override public boolean isPaid(UUID orderId) { return false; }
}
