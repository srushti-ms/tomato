package com.tomato.support.service;

import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.exception.ApiException;
import com.tomato.order.service.OrderService;
import com.tomato.support.ai.AiProvider;
import com.tomato.support.ai.AiProvider.Topic;
import com.tomato.support.ai.SupportProviderException;
import com.tomato.support.dto.SupportDtos.*;
import com.tomato.tracking.dto.TrackingSnapshot;
import com.tomato.tracking.service.TrackingReplayService;
import com.tomato.user.entity.Role;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class SupportService {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(SupportService.class);
    private final OrderService orders;
    private final TrackingReplayService tracking;
    private final Optional<AiProvider> provider;
    public SupportService(OrderService orders, TrackingReplayService tracking, Optional<AiProvider> provider) {
        this.orders = orders;
        this.tracking = tracking;
        this.provider = provider;
    }

    public ChatResponse chat(TomatoPrincipal principal, ChatRequest request) {
        if (principal == null) throw ApiException.unauthorized("Unauthorized");
        if (principal.role() != Role.CUSTOMER) throw ApiException.forbidden("Customer role required");
        if (request.message() == null || request.message().isBlank() || request.message().length() > 1000)
            throw ApiException.badRequest("A message of up to 1000 characters is required");
        OrderContext context = null;
        if (request.orderId() != null) {
            var order = orders.get(principal, request.orderId());
            var frames = tracking.initial(request.orderId(), null);
            var snapshot = !frames.isEmpty() && frames.getFirst().data() instanceof TrackingSnapshot s ? s : null;
            if (snapshot == null || snapshot.restaurant() == null)
                throw new SupportProviderException(HttpStatus.SERVICE_UNAVAILABLE, "Order context is unavailable.");
            context = new OrderContext(order.id(), order.status().name(), order.paymentStatus().name(),
                    order.createdAt(), snapshot.restaurant().name(),
                    order.items().stream().map(i -> new Item(i.name(), i.quantity())).toList(),
                    order.total(), snapshot.rider() != null, snapshot.estimatedDeliveryAt(),
                    snapshot.riderLocation() == null ? null : snapshot.riderLocation().updatedAt());
        } else if (!generalQuestion(request.message())) {
            throw ApiException.badRequest("An order ID is required for this question");
        }
        var ai = provider.orElseThrow(() -> { log.warn("Support AI provider is not configured"); return new SupportProviderException(HttpStatus.SERVICE_UNAVAILABLE,
                "AI support is currently unavailable."); });
        var facts = facts(context);
        String answer = ai.answer(request.message(), context, facts);
        if (!isGrounded(answer, facts))
            throw new SupportProviderException(HttpStatus.BAD_GATEWAY, "AI support returned an invalid response.");
        return new ChatResponse(answer, request.orderId());
    }

    private static final String HELP = "Tomato lets you browse restaurant menus, place orders, pay and track delivery in the app.";
    private boolean generalQuestion(String message) {
        String normalized = message.toLowerCase(Locale.ROOT).strip().replaceAll("[.!?]+$", "").strip();
        return java.util.Set.of("hi", "hello", "hey", "how does tomato work", "what is tomato",
                "how do i use tomato", "how can i get help").contains(normalized);
    }

    private Map<Topic, String> facts(OrderContext c) {
        var facts = new EnumMap<Topic, String>(Topic.class);
        facts.put(Topic.HELP, HELP);
        if (c == null) return facts;
        String explanation = switch (c.status()) {
            case "PLACED" -> "The restaurant has not accepted it yet.";
            case "ACCEPTED" -> "The restaurant has accepted it.";
            case "READY" -> "The restaurant has marked it ready for pickup.";
            case "PICKED_UP" -> "The rider has picked it up.";
            case "DELIVERED" -> "Delivery is complete.";
            case "CANCELLED" -> "The order was cancelled.";
            default -> "";
        };
        facts.put(Topic.STATUS, ("Your order status is " + c.status() + ". " + explanation).strip());
        facts.put(Topic.PAYMENT, "Your payment status is " + c.paymentStatus() + ".");
        facts.put(Topic.RESTAURANT, "Your restaurant is " + c.restaurant() + ".");
        facts.put(Topic.ITEMS, "Your order contains " + c.items().stream()
                .map(i -> i.quantity() + " × " + i.name()).collect(java.util.stream.Collectors.joining(", "))
                + ". The total is " + c.total().toPlainString() + ".");
        facts.put(Topic.RIDER, !c.riderAssigned() ? "A rider has not been assigned yet."
                : c.locationUpdatedAt() == null ? "A rider is assigned, but their location is unavailable."
                : "A rider is assigned. Their latest location was received at " + c.locationUpdatedAt() + ".");
        facts.put(Topic.ETA, c.estimatedDeliveryAt() == null ? "An exact delivery ETA is not available."
                : "The estimated delivery time is " + c.estimatedDeliveryAt() + ".");
        facts.put(Topic.CANCELLATION, c.status().equals("PLACED")
                ? "You can request cancellation while the order is PLACED using the order status API."
                : "Customer cancellation is available only while the order is PLACED.");
        facts.put(Topic.CREATED, "Your order was created at " + c.createdAt() + ".");
        return facts;
    }

    // Accept only complete, distinct backend fact sentences, even if the model ignores instructions.
    private boolean isGrounded(String answer, Map<Topic, String> facts) {
        if (answer == null || answer.isBlank()) return false;
        String remaining = answer;
        var used = new HashSet<String>();
        while (!remaining.isEmpty()) {
            String current = remaining;
            String match = facts.values().stream().filter(s -> !used.contains(s))
                    .filter(s -> current.equals(s) || current.startsWith(s + " ")).findFirst().orElse(null);
            if (match == null) return false;
            used.add(match);
            remaining = remaining.length() == match.length() ? "" : remaining.substring(match.length() + 1);
        }
        return true;
    }
}