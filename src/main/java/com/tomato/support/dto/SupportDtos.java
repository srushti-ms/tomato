package com.tomato.support.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class SupportDtos {
    private SupportDtos() {}
    public record ChatRequest(@NotBlank @Size(max = 1000) String message, UUID orderId) {}
    public record ChatResponse(String answer, UUID orderId) {}
    public record Item(String name, int quantity) {}
    public record OrderContext(UUID orderId, String status, String paymentStatus, Instant createdAt,
            String restaurant, List<Item> items, BigDecimal total, boolean riderAssigned, Instant estimatedDeliveryAt, Instant locationUpdatedAt) {}
}