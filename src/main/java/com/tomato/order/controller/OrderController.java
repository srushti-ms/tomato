package com.tomato.order.controller;



import com.tomato.order.service.*;
import com.tomato.order.dto.*;
import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.response.ApiResponse;
import com.tomato.order.dto.OrderDtos.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
@SecurityRequirement(name="bearerAuth")
public class OrderController {
    private final OrderService orders;
    public OrderController(OrderService orders) { this.orders=orders; }

    @PostMapping @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary="Place an order", description="Optional Idempotency-Key makes retries safe. Prices are calculated on the server.")
    public ApiResponse<OrderResponse> place(@AuthenticationPrincipal TomatoPrincipal p,
            @Valid @RequestBody CreateRequest request, @RequestHeader(value="Idempotency-Key", required=false) String key) {
        return ApiResponse.success(orders.place(p, request, key));
    }
    @GetMapping("/{id}")
    @Operation(summary="Get an authorized order")
    public ApiResponse<OrderResponse> get(@AuthenticationPrincipal TomatoPrincipal p, @PathVariable UUID id) {
        return ApiResponse.success(orders.get(p, id));
    }
    @GetMapping
    @Operation(summary="Get paginated order history")
    public ApiResponse<PageResponse<OrderResponse>> history(@AuthenticationPrincipal TomatoPrincipal p,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size) {
        return ApiResponse.success(orders.history(p, page, size));
    }
    @PostMapping("/{id}/status")
    @Operation(summary="Change order status", description="Acceptance requires trusted payment verification. Rider actions require assignment.")
    public ApiResponse<OrderResponse> status(@AuthenticationPrincipal TomatoPrincipal p, @PathVariable UUID id,
            @Valid @RequestBody StatusRequest request) {
        return ApiResponse.success(orders.transition(p, id, request.status()));
    }
}
