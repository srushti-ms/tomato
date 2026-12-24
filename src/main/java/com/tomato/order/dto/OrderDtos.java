package com.tomato.order.dto;



import com.tomato.order.entity.*;
import com.tomato.order.dto.*;
import com.tomato.user.entity.Role;
import com.tomato.order.entity.OrderPaymentStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class OrderDtos {
    private OrderDtos() {}
    public record LineRequest(@NotNull UUID menuItemId, @Min(1) @Max(100) int quantity) {}
    public record CreateRequest(@NotNull UUID restaurantId,
            @NotEmpty @Size(max=100) List<@NotNull @Valid LineRequest> items) {}
    public record StatusRequest(@NotNull OrderStatus status) {}
    public record LineResponse(UUID menuItemId, String name, BigDecimal unitPrice, int quantity) {}
    public record HistoryResponse(OrderStatus previousStatus, OrderStatus status, UUID actorId, Role actorRole, Instant timestamp) {}
    public record OrderResponse(UUID id, UUID customerId, UUID restaurantId, OrderStatus status, BigDecimal total,
            List<LineResponse> items, List<HistoryResponse> history, Instant createdAt, OrderPaymentStatus paymentStatus) {
        public static OrderResponse from(FoodOrder o) {
            return new OrderResponse(o.getId(), o.getCustomer().getId(), o.getRestaurant().getId(), o.getStatus(), o.getTotal(),
                o.getItems().stream().map(i -> new LineResponse(i.getMenuItem().getId(), i.getItemName(), i.getUnitPrice(), i.getQuantity())).toList(),
                o.getHistory().stream().map(h -> new HistoryResponse(h.getPreviousStatus(), h.getNewStatus(), h.getActor().getId(),
                        h.getActorRole(), h.getCreatedAt())).toList(), o.getCreatedAt(), o.getPaymentStatus());
        }
    }
    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {}
}
