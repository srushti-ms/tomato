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
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class SupportService {
    private static final String HELP = "Tomato lets you browse restaurant menus, place orders, pay and track delivery in the app.";
    private final OrderService orders;
    private final TrackingReplayService tracking;
    private final Optional<AiProvider> provider;
    private final SupportIntentResolver resolver = new SupportIntentResolver();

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
        var selection = resolver.resolve(request.message(), request.orderId());
        switch (selection.intent()) {
            case CLARIFY -> throw ApiException.badRequest("Please provide the order ID and what you would like to know.");
            case OUT_OF_SCOPE -> {
                return new ChatResponse("I can help with Tomato food delivery and order questions.", null);
            }
            case GENERAL_SUPPORT -> {
                return generate(request.message(), null, null, Map.of(Topic.HELP, HELP));
            }
            case ORDER_HISTORY -> {
                var history = orders.history(principal, 0, 5).content();
                if (history.isEmpty()) return new ChatResponse("You have no previous orders yet.", null);
                String summary = "Your recent orders are " + history.stream().map(o -> o.id() + " ("
                        + o.status() + ", total " + o.total().toPlainString() + ", created " + o.createdAt() + ")")
                        .collect(Collectors.joining("; ")) + ".";
                return generate(request.message(), null, null, Map.of(Topic.HISTORY, summary));
            }
            default -> {}
        }
        UUID id = request.orderId();
        if (selection.intent() == SupportIntentResolver.Intent.PREVIOUS_ORDER) {
            var recent = orders.history(principal, 0, 1).content();
            if (recent.isEmpty()) return new ChatResponse("You have no previous orders yet.", null);
            id = recent.getFirst().id();
        }
        var order = orders.get(principal, id);
        var frames = tracking.initial(id, null);
        var snapshot = !frames.isEmpty() && frames.getFirst().data() instanceof TrackingSnapshot s ? s : null;
        if (snapshot == null || snapshot.restaurant() == null)
            throw new SupportProviderException(HttpStatus.SERVICE_UNAVAILABLE, "Order context is unavailable.");
        var context = new OrderContext(order.id(), order.status().name(), order.paymentStatus().name(),
                order.createdAt(), snapshot.restaurant().name(),
                order.items().stream().map(i -> new Item(i.name(), i.quantity())).toList(),
                order.total(), snapshot.rider() != null, snapshot.estimatedDeliveryAt(),
                snapshot.riderLocation() == null ? null : snapshot.riderLocation().updatedAt());
        var all = facts(context);
        var relevant = new EnumMap<Topic, String>(Topic.class);
        for (Topic topic : selection.topics()) if (all.containsKey(topic)) relevant.put(topic, all.get(topic));
        if (relevant.isEmpty()) throw new SupportProviderException(HttpStatus.SERVICE_UNAVAILABLE, "Order context is unavailable.");
        return generate(request.message(), id, context, relevant);
    }

    private ChatResponse generate(String message, UUID id, OrderContext context, Map<Topic, String> facts) {
        var ai = provider.orElseThrow(() -> new SupportProviderException(HttpStatus.SERVICE_UNAVAILABLE,
                "AI support is currently unavailable."));
        String answer = ai.answer(message, context, facts);
        if (!isGrounded(answer, facts))
            throw new SupportProviderException(HttpStatus.BAD_GATEWAY, "AI support returned an invalid response.");
        return new ChatResponse(answer, id);
    }

    private Map<Topic, String> facts(OrderContext c) {
        var facts = new EnumMap<Topic, String>(Topic.class);
        String status = switch (c.status()) {
            case "PLACED" -> "Your order has been placed and is awaiting restaurant acceptance.";
            case "ACCEPTED" -> "The restaurant has accepted your order.";
            case "READY" -> "Your order is ready for pickup.";
            case "PICKED_UP" -> "The rider has picked up your order.";
            case "DELIVERED" -> "Your order has been delivered successfully.";
            case "CANCELLED" -> "Your order was cancelled.";
            default -> "Your order status is " + c.status() + ".";
        };
        facts.put(Topic.STATUS, status);
        facts.put(Topic.PAYMENT, "Your payment status is " + c.paymentStatus() + ".");
        facts.put(Topic.AMOUNT, c.paymentStatus().equals("PAID")
                ? "You paid " + c.total().toPlainString() + " for this order."
                : "The order total is " + c.total().toPlainString() + " and payment status is " + c.paymentStatus() + ".");
        facts.put(Topic.RESTAURANT, "Your restaurant is " + c.restaurant() + ".");
        String items = c.items().stream().map(i -> i.quantity() + " × " + i.name()).collect(Collectors.joining(", "));
        int count = c.items().stream().mapToInt(Item::quantity).sum();
        facts.put(Topic.COUNT, "You ordered " + count + " items.");
        facts.put(Topic.ITEMS, "Your order contains " + items + ".");
        facts.put(Topic.RIDER, !c.riderAssigned() ? "A rider has not been assigned yet."
                : c.locationUpdatedAt() == null ? "A rider is assigned, but their location is unavailable."
                : "A rider is assigned. Their latest location was received at " + c.locationUpdatedAt() + ".");
        facts.put(Topic.ETA, c.estimatedDeliveryAt() == null ? "An exact delivery ETA is not available."
                : "The estimated delivery time is " + c.estimatedDeliveryAt() + ".");
        var assessment = new DeliveryDelayClassifier().assess(c);
        facts.put(Topic.DELAY, assessment.evidence() + " The cause of any delay is unconfirmed.");
        facts.put(Topic.CANCELLATION, c.status().equals("PLACED")
                ? "You can request cancellation while the order is PLACED using the order status API."
                : "Customer cancellation is available only while the order is PLACED.");
        facts.put(Topic.CREATED, "Your order was created at " + c.createdAt() + ".");
        facts.put(Topic.SUMMARY, "Your most recent order was " + items + " from " + c.restaurant()
                + ", totaling " + c.total().toPlainString() + ". Status: " + c.status()
                + "; payment: " + c.paymentStatus() + "; created: " + c.createdAt() + "; order ID: " + c.orderId() + ".");
        return facts;
    }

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