package com.tomato.support.service;

import com.tomato.support.dto.SupportDtos.Item;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Deterministic customer-facing formatting of verified order facts. The AI provider may
 * rephrase the wording, but every factual value it can use originates here, so amounts,
 * statuses and times are never produced by the model itself.
 */
final class SupportMessageFormatter {
    private static final ZoneId CUSTOMER_ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter READABLE_INSTANT = DateTimeFormatter
            .ofPattern("d MMMM yyyy 'at' h:mm a 'IST'", Locale.ENGLISH).withZone(CUSTOMER_ZONE);

    private SupportMessageFormatter() {}

    /** Indian Rupee formatting with Indian digit grouping, for example ₹1,23,456.78. */
    static String rupees(BigDecimal amount) {
        BigDecimal value = (amount == null ? BigDecimal.ZERO : amount).setScale(2, java.math.RoundingMode.HALF_UP);
        String plain = value.abs().toPlainString();
        int dot = plain.indexOf('.');
        String integers = dot < 0 ? plain : plain.substring(0, dot);
        String fraction = dot < 0 ? "00" : (plain.substring(dot + 1) + "00").substring(0, 2);
        String grouped = integers;
        if (integers.length() > 3) {
            var builder = new StringBuilder(integers.substring(integers.length() - 3));
            String rest = integers.substring(0, integers.length() - 3);
            for (int end = rest.length(); end > 0; end -= 2) {
                int start = Math.max(0, end - 2);
                builder.insert(0, rest.substring(start, end) + ',');
                if (start == 0) break;
            }
            grouped = builder.charAt(0) == ',' ? builder.substring(1) : builder.toString();
        }
        String sign = value.signum() < 0 ? "-" : "";
        return sign + "₹" + grouped + "." + fraction;
    }

    /** Readable, timezone-aware rendering; raw ISO instants are never shown to customers. */
    static String readable(Instant instant) {
        return instant == null ? "" : READABLE_INSTANT.format(instant);
    }

    /** Customer-friendly status word for every status this backend can report. */
    static String statusWord(String status) {
        if (status == null) return "being processed";
        return switch (status) {
            case "PLACED" -> "order placed";
            case "ACCEPTED", "CONFIRMED" -> "confirmed";
            case "PREPARING" -> "being prepared";
            case "READY" -> "ready for pickup";
            case "ASSIGNED" -> "rider assigned";
            case "PICKED_UP" -> "picked up by rider";
            case "DELIVERED" -> "delivered";
            case "CANCELLED" -> "cancelled";
            default -> humanized(status);
        };
    }

    static String paymentWord(String paymentStatus) {
        if (paymentStatus == null) return "pending";
        return switch (paymentStatus) {
            case "PAID" -> "complete";
            case "UNPAID" -> "not yet made";
            case "FAILED" -> "failed";
            default -> paymentStatus.toLowerCase(Locale.ROOT).replace('_', ' ');
        };
    }

    static String items(List<Item> items) {
        if (items == null || items.isEmpty()) return "";
        var names = items.stream().map(i -> i.quantity() + " × " + i.name()).toList();
        return names.size() == 1 ? names.getFirst()
                : String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.getLast();
    }

    /** Detects an explicit customer request for order identifiers. */
    static boolean wantsOrderIds(String message) {
        String q = " " + (message == null ? "" : message.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").strip()) + " ";
        return q.contains(" order id ") || q.contains(" order ids ") || q.contains(" id of my order ")
                || q.contains(" ids of my orders ") || q.contains(" order number ");
    }

    private static String humanized(String status) {
        String[] words = status.toLowerCase(Locale.ROOT).split("_+");
        return String.join(" ", words);
    }
}
