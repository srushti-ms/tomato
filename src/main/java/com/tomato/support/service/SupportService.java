package com.tomato.support.service;

import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.exception.ApiException;
import com.tomato.order.dto.OrderDtos.OrderResponse;
import com.tomato.order.service.OrderService;
import com.tomato.support.ai.AiProvider;
import com.tomato.support.ai.AiProvider.Topic;
import com.tomato.support.ai.SupportProviderException;
import com.tomato.support.dto.SupportDtos.ChatRequest;
import com.tomato.support.dto.SupportDtos.ChatResponse;
import com.tomato.support.dto.SupportDtos.Item;
import com.tomato.support.dto.SupportDtos.OrderContext;
import com.tomato.tracking.dto.TrackingSnapshot;
import com.tomato.tracking.service.TrackingReplayService;
import com.tomato.user.entity.Role;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class SupportService {
    private static final String HELP = "Tomato lets you browse restaurant menus, place orders, pay and track delivery in the app.";
    private static final String NO_HISTORY = "You have no previous orders yet.";
    private static final Pattern RAW_INSTANT = Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}");
    private static final Pattern RAW_IDENTIFIER = Pattern.compile("\\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\b");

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
        boolean orderIdsRequested = SupportMessageFormatter.wantsOrderIds(request.message());
        var selection = resolver.resolve(request.message(), request.orderId());
        switch (selection.intent()) {
            case CLARIFY -> throw ApiException.badRequest("Please provide the order ID and what you would like to know.");
            case OUT_OF_SCOPE -> {
                return new ChatResponse("I can help with Tomato food delivery and order questions.", null);
            }
            case GENERAL_SUPPORT -> {
                return new ChatResponse(generate(request.message(), null, null,
                        List.of("Tomato"), Map.of(Topic.HELP, HELP), false), null);
            }
            case ORDER_HISTORY -> {
                var history = orders.history(principal, 0, 5).content();
                if (history.isEmpty()) return new ChatResponse(NO_HISTORY, null);
                var historyFacts = historyFacts(history, orderIdsRequested);
                var relevant = new EnumMap<Topic, String>(Topic.class);
                relevant.put(Topic.HISTORY, historyFacts.fact());
                var required = historyFacts.required();
                return new ChatResponse(generate(request.message(), null, null, required, relevant, orderIdsRequested), null);
            }
            default -> {}
        }
        UUID id = request.orderId();
        if (selection.intent() == SupportIntentResolver.Intent.PREVIOUS_ORDER) {
            var recent = orders.history(principal, 0, 1).content();
            if (recent.isEmpty()) return new ChatResponse(NO_HISTORY, null);
            id = recent.getFirst().id();
        }
        var order = orders.get(principal, id);
        var frames = tracking.initial(id, null);
        var snapshot = !frames.isEmpty() && frames.getFirst().data() instanceof TrackingSnapshot s ? s : null;
        if (snapshot == null || snapshot.restaurant() == null)
            throw new SupportProviderException(HttpStatus.SERVICE_UNAVAILABLE, "Order context is unavailable.");
        var context = context(order, snapshot);
        var all = facts(context, orderIdsRequested);
        var relevant = new EnumMap<Topic, String>(Topic.class);
        var required = new ArrayList<String>();
        for (Topic topic : selection.topics()) if (all.containsKey(topic)) {
            relevant.put(topic, all.get(topic));
            required.addAll(all.required(topic));
        }
        if (relevant.isEmpty()) throw new SupportProviderException(HttpStatus.SERVICE_UNAVAILABLE, "Order context is unavailable.");
        return new ChatResponse(generate(request.message(), id, context, required, relevant, orderIdsRequested), id);
    }

    /**
     * The model only phrases the answer; every factual value comes from the verified facts.
     * Provider failures and ungrounded model output fall back to the facts themselves, so the
     * customer still receives verified order data instead of an error page.
     */
    private String generate(String message, UUID id, OrderContext context, List<String> required,
            Map<Topic, String> relevant, boolean orderIdsRequested) {
        String fallback = String.join(" ", relevant.values());
        String answer = null;
        try {
            answer = provider.map(ai -> ai.answer(message, context, relevant)).orElse(null);
        } catch (SupportProviderException failure) {
            answer = null;
        }
        if (answer == null || !grounded(answer, required, orderIdsRequested)) return fallback;
        return answer;
    }

    private record Facts(EnumMap<Topic, java.util.List<String>> requirements, EnumMap<Topic, String> sentences) {
        String get(Topic topic) { return sentences().get(topic); }
        boolean containsKey(Topic topic) { return sentences().containsKey(topic); }
        java.util.List<String> required(Topic topic) {
            return requirements().getOrDefault(topic, List.of());
        }
    }

    private Facts facts(OrderContext order, boolean orderIdsRequested) {
        var sentences = new EnumMap<Topic, String>(Topic.class);
        var requirements = new EnumMap<Topic, java.util.List<String>>(Topic.class);
        var status = SupportMessageFormatter.statusWord(order.status());
        var payment = SupportMessageFormatter.paymentWord(order.paymentStatus());
        var amount = SupportMessageFormatter.rupees(order.total());
        var items = SupportMessageFormatter.items(order.items());
        var itemsText = items.isBlank() ? "no listed items" : items;
        put(sentences, requirements, Topic.STATUS, statusSentence(order.status()), status.equals("order placed") ? "placed" : status);
        put(sentences, requirements, Topic.PAYMENT, paymentSentence(order.paymentStatus()), payment);
        put(sentences, requirements, Topic.AMOUNT, amountSentence(order, payment, amount), amount);
        put(sentences, requirements, Topic.RESTAURANT, "Your order is from " + order.restaurant() + ".", order.restaurant());
        put(sentences, requirements, Topic.ITEMS, items.isBlank() ? "Your order does not list any items."
                : "Your order contains " + items + ".", itemNames(order.items()));
        put(sentences, requirements, Topic.COUNT, "You ordered " + itemCount(order.items()) + " items in total.",
                String.valueOf(itemCount(order.items())));
        put(sentences, requirements, Topic.RIDER, riderSentence(order), "rider");
        put(sentences, requirements, Topic.ETA, order.estimatedDeliveryAt() == null
                ? "An exact delivery ETA is not available."
                : "The estimated delivery time is " + SupportMessageFormatter.readable(order.estimatedDeliveryAt()) + ".",
                order.estimatedDeliveryAt() == null ? "ETA" : SupportMessageFormatter.readable(order.estimatedDeliveryAt()));
        var assessment = new DeliveryDelayClassifier().assess(order);
        put(sentences, requirements, Topic.DELAY, assessment.evidence() + " The cause of any delay is unconfirmed.", "delay");
        put(sentences, requirements, Topic.CANCELLATION, "PLACED".equals(order.status())
                ? "You can still cancel this order while it is placed."
                : "Orders can only be cancelled while they are still placed.", "cancel");
        put(sentences, requirements, Topic.CREATED, order.createdAt() == null
                ? "The exact time you placed this order is not available."
                : "You placed this order on " + SupportMessageFormatter.readable(order.createdAt()) + ".",
                order.createdAt() == null ? "placed" : SupportMessageFormatter.readable(order.createdAt()));
        var summary = "Your most recent order was " + itemsText + " from " + order.restaurant()
                + ", totalling " + amount + ". It is " + status + " and the payment is " + payment + ".";
        if (orderIdsRequested) summary += " Its order ID is " + order.orderId() + ".";
        put(sentences, requirements, Topic.SUMMARY, summary, summaryRequirements(order, amount, status));
        return new Facts(requirements, sentences);
    }

    private record HistoryFact(String fact, List<String> required) {}

    private HistoryFact historyFacts(List<OrderResponse> history, boolean orderIdsRequested) {
        var required = new ArrayList<String>();
        var listing = new StringBuilder();
        if (history.size() == 1) {
            var order = history.getFirst();
            String sentence = "You have placed one recent order: " + historyEntry(order) + ".";
            if (orderIdsRequested) sentence += " Its order ID is " + order.id() + ".";
            listing.append(sentence);
            required.addAll(historyRequirements(order));
        } else {
            listing.append("You have placed ").append(history.size()).append(" recent orders.");
            for (int i = 0; i < history.size(); i++) {
                var order = history.get(i);
                String entry = historyEntry(order) + (orderIdsRequested ? ", order ID " + order.id() : "");
                listing.append(' ').append(i + 1).append(") ").append(entry).append('.');
                required.addAll(historyRequirements(order));
            }
        }
        return new HistoryFact(listing.toString(), required);
    }

    private String historyEntry(OrderResponse order) {
        var items = SupportMessageFormatter.items(order.items().stream()
                .map(line -> new Item(line.name(), line.quantity())).toList());
        var itemsText = items.isBlank() ? "no listed items" : items;
        return itemsText + ", totalling " + SupportMessageFormatter.rupees(order.total())
                + ", " + SupportMessageFormatter.statusWord(order.status().name())
                + ", placed on " + SupportMessageFormatter.readable(order.createdAt());
    }

    private List<String> historyRequirements(OrderResponse order) {
        return List.of(SupportMessageFormatter.rupees(order.total()),
                SupportMessageFormatter.statusWord(order.status().name()));
    }

    private List<String> summaryRequirements(OrderContext order, String amount, String status) {
        var required = new ArrayList<String>(List.of(amount, status));
        required.addAll(itemNames(order.items()));
        return required;
    }

    private String statusSentence(String status) {
        return switch (status == null ? "" : status) {
            case "PLACED" -> "Your order has been placed and is awaiting restaurant acceptance.";
            case "ACCEPTED", "CONFIRMED" -> "Your order has been confirmed by the restaurant.";
            case "PREPARING" -> "Your order is being prepared by the restaurant.";
            case "READY" -> "Your order is ready for pickup.";
            case "ASSIGNED" -> "A rider has been assigned to your order.";
            case "PICKED_UP" -> "Your order has been picked up by the rider.";
            case "DELIVERED" -> "Your order has been delivered successfully.";
            case "CANCELLED" -> "Your order was cancelled.";
            default -> "Your order is currently " + SupportMessageFormatter.statusWord(status) + ".";
        };
    }

    private String paymentSentence(String paymentStatus) {
        var payment = SupportMessageFormatter.paymentWord(paymentStatus);
        return "PAID".equals(paymentStatus)
                ? "Your payment is complete."
                : "Your payment is currently " + payment + ".";
    }

    private String amountSentence(OrderContext order, String payment, String amount) {
        return "PAID".equals(order.paymentStatus())
                ? "You paid " + amount + " for this order."
                : "The order total is " + amount + " and the payment is currently " + payment + ".";
    }

    private String riderSentence(OrderContext order) {
        if (!order.riderAssigned()) return "A rider has not been assigned yet.";
        if (order.locationUpdatedAt() == null) return "A rider has been assigned to your order.";
        return "A rider has been assigned to your order, with their latest location update received at "
                + SupportMessageFormatter.readable(order.locationUpdatedAt()) + ".";
    }

    private static void put(EnumMap<Topic, String> sentences, EnumMap<Topic, List<String>> requirements,
            Topic topic, String sentence, List<String> required) {
        sentences.put(topic, sentence);
        requirements.put(topic, required);
    }

    private static void put(EnumMap<Topic, String> sentences, EnumMap<Topic, List<String>> requirements,
            Topic topic, String sentence, String required) {
        put(sentences, requirements, topic, sentence, List.of(required));
    }

    private static List<String> itemNames(List<Item> items) {
        if (items == null) return List.of();
        return items.stream().map(Item::name).toList();
    }

    private static int itemCount(List<Item> items) {
        return items == null ? 0 : items.stream().mapToInt(Item::quantity).sum();
    }

    private OrderContext context(OrderResponse order, TrackingSnapshot snapshot) {
        return new OrderContext(order.id(), order.status().name(), order.paymentStatus().name(), order.createdAt(),
                snapshot.restaurant().name(),
                order.items().stream().map(i -> new Item(i.name(), i.quantity())).toList(),
                order.total(), snapshot.rider() != null, snapshot.estimatedDeliveryAt(),
                snapshot.riderLocation() == null ? null : snapshot.riderLocation().updatedAt());
    }

    /**
     * Grounding check: every required verified value must appear verbatim, and raw ISO
     * timestamps or identifiers must never reach the customer unless identifiers were
     * explicitly requested.
     */
    private boolean grounded(String answer, List<String> required, boolean orderIdsRequested) {
        if (answer.isBlank() || answer.length() > 6000) return false;
        for (String token : required) if (!token.isBlank() && !answer.contains(token)) return false;
        if (RAW_INSTANT.matcher(answer).find()) return false;
        if (!orderIdsRequested && RAW_IDENTIFIER.matcher(answer).find()) return false;
        return true;
    }
}
