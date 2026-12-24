package com.tomato.payment.service;





import com.tomato.payment.service.*;
import com.tomato.payment.repository.*;
import com.tomato.payment.entity.*;
import com.tomato.payment.dto.*;
import java.util.UUID;

/** Phase 4 supplies a trusted server-side payment verification implementation. */
public interface PaymentVerification {
    boolean isPaid(UUID orderId);
}
