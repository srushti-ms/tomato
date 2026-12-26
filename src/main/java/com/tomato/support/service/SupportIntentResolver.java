package com.tomato.support.service;

import com.tomato.support.ai.AiProvider.Topic;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Chooses a bounded backend query and relevant facts before calling the model. */
final class SupportIntentResolver {
    enum Intent { SPECIFIC_ORDER, PREVIOUS_ORDER, ORDER_HISTORY, GENERAL_SUPPORT, OUT_OF_SCOPE, CLARIFY }
    record Selection(Intent intent, Set<Topic> topics) {}

    Selection resolve(String message, UUID orderId) {
        String q = message.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").strip();
        boolean order = has(q, "order", "orders", "ordered");
        boolean payment = has(q, "pay", "paid", "payment", "refunded", "refund");
        boolean rider = has(q, "rider", "delivery", "deliver", "pickup", "picked", "tracking", "eta", "delayed", "delay", "late");
        boolean cancel = has(q, "cancel", "cancellation", "cancelled");
        boolean restaurant = has(q, "restaurant", "kitchen");
        boolean items = has(q, "items", "item", "quantity", "quantities", "food", "bought");
        if (order && (phrase(q, "order history") || phrase(q, "past orders") || phrase(q, "previous orders")))
            return new Selection(Intent.ORDER_HISTORY, Set.of(Topic.HISTORY));
        if ((order || has(q, "time")) && (has(q, "previous", "last", "latest") || phrase(q, "most recent")))
            return new Selection(Intent.PREVIOUS_ORDER, Set.of(Topic.SUMMARY));
        if (phrase(q, "how does food delivery work") || phrase(q, "how does tomato work")
                || phrase(q, "what is tomato"))
            return new Selection(Intent.GENERAL_SUPPORT, Set.of(Topic.HELP));
        var topics = EnumSet.noneOf(Topic.class);
        if (has(q, "delivered")) topics.add(Topic.STATUS);
        if (phrase(q, "what did i order")) topics.add(Topic.ITEMS);
        if (payment) {
            topics.add(Topic.PAYMENT);
            if (phrase(q, "how much") || has(q, "amount", "cost", "total")) topics.add(Topic.AMOUNT);
        }
        if (rider) {
            topics.add(Topic.RIDER);
            if (has(q, "eta", "delayed", "delay", "late", "when", "arrival", "arrive")) topics.add(Topic.ETA);
            if (has(q, "delayed", "delay", "late")) topics.add(Topic.DELAY);
            if (has(q, "delivered", "deliver", "picked")) topics.add(Topic.STATUS);
        }
        if (cancel) topics.add(Topic.CANCELLATION);
        if (restaurant) topics.add(Topic.RESTAURANT);
        if (items) topics.add(has(q, "many", "count", "quantity", "quantities") ? Topic.COUNT : Topic.ITEMS);
        if (has(q, "status", "accepted", "ready", "placed")) topics.add(Topic.STATUS);
        if (has(q, "total", "cost", "price") || phrase(q, "how much")) topics.add(Topic.AMOUNT);
        if (has(q, "when") && order && !rider) topics.add(Topic.CREATED);
        if (topics.isEmpty() && order && has(q, "where")) {
            topics.add(Topic.STATUS);
            topics.add(Topic.RIDER);
            topics.add(Topic.ETA);
        }
        if (!topics.isEmpty()) {
            if (orderId == null) return new Selection(Intent.CLARIFY, Set.copyOf(topics));
            return new Selection(Intent.SPECIFIC_ORDER, Set.copyOf(topics));
        }
        if (order) return new Selection(Intent.CLARIFY, Set.of());
        if (has(q, "hi", "hello", "hey") || phrase(q, "how does tomato")
                || phrase(q, "what is tomato") || phrase(q, "use tomato")
                || phrase(q, "food delivery work") || phrase(q, "get help"))
            return new Selection(Intent.GENERAL_SUPPORT, Set.of(Topic.HELP));
        return new Selection(Intent.OUT_OF_SCOPE, Set.of());
    }

    private static boolean has(String q, String... words) {
        String padded = " " + q + " ";
        for (String word : words) if (padded.contains(" " + word + " ")) return true;
        return false;
    }
    private static boolean phrase(String q, String phrase) { return (" " + q + " ").contains(" " + phrase + " "); }
}