package com.tomato.payment.service;





import com.tomato.payment.service.*;
import com.tomato.payment.repository.*;
import com.tomato.payment.entity.*;
import com.tomato.payment.dto.*;
import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.exception.ApiException;
import com.tomato.order.dto.*;
import com.tomato.order.entity.*;
import com.tomato.order.repository.*;
import com.tomato.order.service.*;
import com.tomato.payment.dto.PaymentDtos.*;
import com.tomato.user.entity.Role;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {
    private final FoodOrderRepository orders;
    private final PaymentRepository payments;
    private final PaymentWebhookEventRepository events;

    public PaymentService(FoodOrderRepository orders, PaymentRepository payments, PaymentWebhookEventRepository events) {
        this.orders=orders; this.payments=payments; this.events=events;
    }

    @Transactional
    public PaymentResponse initiate(TomatoPrincipal principal, UUID orderId) {
        if (principal.role() != Role.CUSTOMER) throw ApiException.forbidden("Customer role required");
        var order=orders.lockById(orderId).orElseThrow(() -> ApiException.notFound("Order not found"));
        if (!order.getCustomer().getId().equals(principal.userId())) throw ApiException.notFound("Order not found");
        if (order.getStatus() != OrderStatus.PLACED || order.getPaymentStatus() == OrderPaymentStatus.PAID)
            throw ApiException.conflict("Order cannot be paid");
        if (order.getPaymentStatus() == OrderPaymentStatus.PENDING) {
            var pending=payments.findByOrder_IdAndStatus(orderId, PaymentStatus.PENDING)
                    .orElseThrow(() -> ApiException.conflict("Payment is unavailable"));
            return response(pending, orderId);
        }
        // UNPAID starts the first attempt; FAILED starts a retry. The pending row plus the
        // partial unique index keep exactly one active attempt per order, and the failed
        // attempt row is retained as history.
        if (order.getPaymentStatus() != OrderPaymentStatus.UNPAID
                && order.getPaymentStatus() != OrderPaymentStatus.FAILED)
            throw ApiException.conflict("Payment attempt has already completed");
        var payment=payments.saveAndFlush(new Payment(order, amountMinor(order)));
        if (order.getPaymentStatus() == OrderPaymentStatus.UNPAID) order.markPaymentPending();
        else order.markPaymentRetry();
        return response(payment, orderId);
    }

    // Called only after signature verification and payload validation.
    @Transactional
    public WebhookResponse process(WebhookPayload payload) {
        var data=payload.data();
        var order=orders.lockById(data.orderId()).orElseThrow(() -> ApiException.notFound("Order not found"));
        if (data.amount() != amountMinor(order)) throw ApiException.badRequest("Payment amount does not match order");
        boolean paid=order.getPaymentStatus() == OrderPaymentStatus.PAID;
        int inserted=events.claim(payload.id(), data.orderId(), payload.type(), data.amount(),
                paid ? "IGNORED_ALREADY_PAID" : "APPLIED");
        if (inserted == 0) {
            var existing=events.findById(payload.id()).orElseThrow(() -> ApiException.conflict("Event unavailable"));
            if (!existing.matches(data.orderId(), payload.type(), data.amount()))
                throw ApiException.conflict("Event ID already used for a different payload");
            return new WebhookResponse(payload.id(), data.orderId(), order.getPaymentStatus(), true);
        }
        if (!paid) {
            if (order.getStatus() != OrderStatus.PLACED || order.getPaymentStatus() != OrderPaymentStatus.PENDING)
                throw ApiException.conflict("Order has no pending payment");
            var payment=payments.findByOrder_IdAndStatus(data.orderId(), PaymentStatus.PENDING)
                    .orElseThrow(() -> ApiException.conflict("Payment is unavailable"));
            if (payment.getAmountMinor() != amountMinor(order)) throw ApiException.conflict("Payment amount does not match order");
            boolean success="payment.succeeded".equals(payload.type());
            payment.complete(success);
            if (success) order.markPaymentPaid(); else order.markPaymentFailed();
        }
        return new WebhookResponse(payload.id(), data.orderId(), order.getPaymentStatus(), false);
    }

    private static long amountMinor(FoodOrder order) { return order.getTotal().movePointRight(2).longValueExact(); }
    private static PaymentResponse response(Payment p, UUID orderId) {
        return new PaymentResponse(p.getId(), orderId, p.getReference(), p.getStatus(), p.getAmountMinor());
    }
}
