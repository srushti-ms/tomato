package com.tomato.tracking.controller;

import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.order.service.OrderService;
import com.tomato.tracking.service.TrackingStreamService;

import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/orders")
public class TrackingController {

    private final OrderService orderService;
    private final TrackingStreamService trackingStreamService;

    public TrackingController(
            OrderService orderService,
            TrackingStreamService trackingStreamService) {
        this.orderService = orderService;
        this.trackingStreamService = trackingStreamService;
    }

    @GetMapping(
            value = "/{orderId}/track",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE
    )
    @PreAuthorize("isAuthenticated()")
    public SseEmitter trackOrder(
            @AuthenticationPrincipal TomatoPrincipal principal,
            @PathVariable UUID orderId,
            @RequestHeader(
                    value = "Last-Event-ID",
                    required = false
            ) String lastEventId) {

        // Verify the user has permission to access this order.
        // Reuses the existing ownership and role checks.
        orderService.get(principal, orderId);

        // Open the SSE connection only after authorization succeeds.
        return trackingStreamService.open(orderId, lastEventId);
    }
}