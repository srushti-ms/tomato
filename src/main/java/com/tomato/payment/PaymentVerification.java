package com.tomato.payment;

import java.util.UUID;

/** Phase 4 supplies a trusted server-side payment verification implementation. */
public interface PaymentVerification {
    boolean isPaid(UUID orderId);
}
