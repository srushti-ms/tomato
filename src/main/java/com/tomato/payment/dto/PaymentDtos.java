package com.tomato.payment.dto;

import com.tomato.order.entity.OrderPaymentStatus;



import com.tomato.payment.entity.*;
import com.tomato.payment.dto.*;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;

public final class PaymentDtos {
    private PaymentDtos() {}
    public record PaymentResponse(UUID id, UUID orderId, String reference, PaymentStatus status, long amount) {}
    public record WebhookData(@JsonProperty("order_id") @NotNull UUID orderId, @NotNull @Positive Long amount) {}
    public record WebhookPayload(@NotBlank @Size(max=200) String id,
        @NotBlank @Pattern(regexp="payment\\.(succeeded|failed)") String type,
        @NotNull @Valid WebhookData data) {}
    public record WebhookResponse(String eventId, UUID orderId, OrderPaymentStatus paymentStatus, boolean duplicate) {}
}
