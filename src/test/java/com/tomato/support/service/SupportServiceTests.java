package com.tomato.support.service;

import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.exception.ApiException;
import com.tomato.order.entity.OrderPaymentStatus;
import com.tomato.order.entity.OrderStatus;
import com.tomato.order.dto.OrderDtos.OrderResponse;
import com.tomato.order.dto.OrderDtos.PageResponse;
import com.tomato.order.service.OrderService;
import com.tomato.support.ai.AiProvider;
import com.tomato.support.ai.AiProvider.Topic;
import com.tomato.support.ai.SupportProviderException;
import com.tomato.support.dto.SupportDtos.ChatRequest;
import com.tomato.tracking.dto.LocationResponse;
import com.tomato.tracking.dto.TrackingFrame;
import com.tomato.tracking.dto.TrackingSnapshot;
import com.tomato.tracking.service.TrackingReplayService;
import com.tomato.user.entity.Role;
import jakarta.validation.Validation;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SupportServiceTests {
    final OrderService orders = mock(OrderService.class);
    final TrackingReplayService tracking = mock(TrackingReplayService.class);
    final AiProvider ai = mock(AiProvider.class);
    final SupportService service = new SupportService(orders, tracking, Optional.of(ai));
    final TomatoPrincipal customer = new TomatoPrincipal(UUID.randomUUID(), "test@example.invalid", Role.CUSTOMER);
    final UUID id = UUID.randomUUID();

    OrderResponse order(OrderStatus status, BigDecimal total, List<com.tomato.order.dto.OrderDtos.LineResponse> items, Instant createdAt) {
        return new OrderResponse(id, customer.userId(), UUID.randomUUID(), status, total, items, List.of(),
                createdAt, OrderPaymentStatus.PAID);
    }

    TrackingSnapshot snapshot(OrderStatus status, TrackingSnapshot.Rider rider, LocationResponse location, Instant eta) {
        return new TrackingSnapshot(id, status,
                new TrackingSnapshot.Restaurant(UUID.randomUUID(), "Test restaurant", null, null), rider, location, eta);
    }

    void groundedEcho() {
        when(ai.answer(anyString(), any(), any())).thenAnswer(inv ->
                String.join(" ", ((java.util.Map<Topic, String>) inv.getArgument(2)).values()));
    }

    @Test void usesAuthoritativeFactsAndReportsUnavailableEtaAndRider() {
        when(orders.get(customer, id)).thenReturn(order(OrderStatus.READY, new BigDecimal("5.00"), List.of(), Instant.EPOCH));
        when(tracking.initial(id, null)).thenReturn(List.of(new TrackingFrame(null, "TRACKING_SNAPSHOT",
                snapshot(OrderStatus.READY, null, null, null))));
        groundedEcho();
        var answer = service.chat(customer, new ChatRequest("Where is my order and what are its status, payment, rider and ETA?", id));
        assertThat(answer.answer()).contains("ready for pickup", "payment is complete", "not been assigned", "ETA is not available");
        assertThat(answer.answer()).doesNotContain("READY", "PAID", "T00:00");
        verify(ai).answer(eq("Where is my order and what are its status, payment, rider and ETA?"),
                argThat(c -> !c.riderAssigned() && c.estimatedDeliveryAt() == null), anyMap());
    }

    @Test void previousOrderUsesLatestHistoryEvenWhenAnotherIdIsSupplied() {
        var latest = order(OrderStatus.DELIVERED, new BigDecimal("180.00"),
                List.of(new com.tomato.order.dto.OrderDtos.LineResponse(UUID.randomUUID(), "Veg Biryani", new BigDecimal("180.00"), 1)),
                Instant.parse("2026-12-25T10:41:59Z"));
        when(orders.history(customer, 0, 1)).thenReturn(new PageResponse<>(List.of(latest), 0, 1, 1, 1));
        when(orders.get(customer, id)).thenReturn(latest);
        when(tracking.initial(id, null)).thenReturn(List.of(new TrackingFrame(null, "TRACKING_SNAPSHOT",
                snapshot(OrderStatus.DELIVERED, null, null, null))));
        groundedEcho();
        var response = service.chat(customer, new ChatRequest("What was my previous order?", UUID.randomUUID()));
        assertThat(response.orderId()).isEqualTo(id);
        assertThat(response.answer()).contains("Veg Biryani", "₹180.00", "delivered", "payment is complete");
        assertThat(response.answer()).doesNotContain(id.toString(), "DELIVERED", "PAID", "2026-12-25T10:41:59");
        verify(orders).get(customer, id);
    }

    @Test void previousOrderWithoutHistoryIsClear() {
        when(orders.history(customer, 0, 1)).thenReturn(new PageResponse<>(List.of(), 0, 1, 0, 0));
        assertThat(service.chat(customer, new ChatRequest("Show me my last order", null)).answer())
                .contains("no previous orders");
        verifyNoInteractions(ai, tracking);
    }

    @Test void orderHistoryHandlesZeroOneAndMultipleOrdersNaturally() {
        when(orders.history(customer, 0, 5)).thenReturn(new PageResponse<>(List.of(), 0, 5, 0, 0));
        assertThat(service.chat(customer, new ChatRequest("Show me my order history", null)).answer())
                .contains("no previous orders").doesNotContain(id.toString());
        verifyNoInteractions(ai);

        var single = order(OrderStatus.PLACED, new BigDecimal("580.00"),
                List.of(new com.tomato.order.dto.OrderDtos.LineResponse(UUID.randomUUID(), "Dosa", new BigDecimal("580.00"), 1)),
                Instant.parse("2026-12-25T10:41:59Z"));
        when(orders.history(customer, 0, 5)).thenReturn(new PageResponse<>(List.of(single), 0, 5, 1, 1));
        groundedEcho();
        assertThat(service.chat(customer, new ChatRequest("Show me my order history", null)).answer())
                .contains("one recent order", "1 × Dosa", "₹580.00", "order placed",
                        "25 December 2026 at 4:11 PM IST")
                .doesNotContain(single.id().toString(), "PLACED", "2026-12-25T10:41:59");

        var second = order(OrderStatus.DELIVERED, new BigDecimal("123456.78"), List.of(), Instant.EPOCH);
        var third = order(OrderStatus.CANCELLED, new BigDecimal("90.00"), List.of(), Instant.EPOCH);
        when(orders.history(customer, 0, 5)).thenReturn(new PageResponse<>(List.of(single, second, third), 0, 5, 3, 1));
        assertThat(service.chat(customer, new ChatRequest("Show me my order history", null)).answer())
                .contains("3 recent orders", "₹1,23,456.78", "delivered", "cancelled")
                .doesNotContain(single.id().toString(), second.id().toString(), third.id().toString());

        assertThat(service.chat(customer, new ChatRequest("Show me my order history and include my order ids", null)).answer())
                .contains(single.id().toString(), second.id().toString(), third.id().toString());
    }

    @Test void everySupportedOrderStatusIsTranslatedForCustomers() {
        var expectations = new java.util.LinkedHashMap<OrderStatus, String>();
        expectations.put(OrderStatus.PLACED, "placed and is awaiting restaurant acceptance");
        expectations.put(OrderStatus.ACCEPTED, "confirmed by the restaurant");
        expectations.put(OrderStatus.READY, "ready for pickup");
        expectations.put(OrderStatus.PICKED_UP, "picked up by the rider");
        expectations.put(OrderStatus.DELIVERED, "delivered successfully");
        expectations.put(OrderStatus.CANCELLED, "was cancelled");
        groundedEcho();
        expectations.forEach((status, phrase) -> {
            when(orders.get(customer, id)).thenReturn(order(status, new BigDecimal("5.00"), List.of(), Instant.EPOCH));
            when(tracking.initial(id, null)).thenReturn(List.of(new TrackingFrame(null, "TRACKING_SNAPSHOT",
                    snapshot(status, null, null, null))));
            String answer = service.chat(customer, new ChatRequest("What is my order status?", id)).answer();
            assertThat(answer).contains(phrase).doesNotContain(status.name());
        });
    }

    @Test void riderLocationAndEtaUseReadableTimesWithoutInventingData() {
        Instant locationAt = Instant.parse("2026-12-26T07:00:00Z");
        Instant etaAt = Instant.parse("2026-12-26T09:30:00Z");
        when(orders.get(customer, id)).thenReturn(order(OrderStatus.READY, new BigDecimal("5.00"), List.of(), Instant.EPOCH));
        when(tracking.initial(id, null)).thenReturn(List.of(new TrackingFrame(null, "TRACKING_SNAPSHOT",
                snapshot(OrderStatus.READY, new TrackingSnapshot.Rider(UUID.randomUUID()),
                        new LocationResponse(UUID.randomUUID(), 12.97, 77.59, locationAt), etaAt))));
        groundedEcho();
        assertThat(service.chat(customer, new ChatRequest("Where is my order, its rider and ETA?", id)).answer())
                .contains("assigned to your order", "26 December 2026 at 12:30 PM IST",
                        "The estimated delivery time is 26 December 2026 at 3:00 PM IST")
                .doesNotContain("2026-12-26T07:00:00", "2026-12-26T09:30:00");
    }

    @Test void providerFailuresReturnVerifiedFallbackAnswers() {
        when(orders.get(customer, id)).thenReturn(order(OrderStatus.DELIVERED, new BigDecimal("580.00"), List.of(), Instant.EPOCH));
        when(tracking.initial(id, null)).thenReturn(List.of(new TrackingFrame(null, "TRACKING_SNAPSHOT",
                snapshot(OrderStatus.DELIVERED, null, null, null))));
        when(ai.answer(anyString(), any(), any())).thenThrow(new SupportProviderException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "AI support is currently unavailable.", true));
        var response = service.chat(customer, new ChatRequest("What is my order status, payment and how much did I pay?", id));
        assertThat(response.orderId()).isEqualTo(id);
        assertThat(response.answer()).contains("delivered successfully", "You paid ₹580.00 for this order")
                .doesNotContain("unavailable", id.toString());

        var providerless = new SupportService(orders, tracking, Optional.empty());
        assertThat(providerless.chat(customer, new ChatRequest("Is my order delivered?", id)).answer())
                .contains("delivered successfully");
    }

    @Test void ungroundedProviderAnswersFallBackToVerifiedFacts() {
        when(ai.answer(eq("Hello"), isNull(), anyMap())).thenReturn("Your order will arrive in five minutes.");
        assertThat(service.chat(customer, new ChatRequest("Hello", null)).answer())
                .contains("Tomato lets you browse restaurant menus");
        when(ai.answer(eq("Where is my order?"), any(), anyMap()))
                .thenReturn("Your order will arrive in five minutes.");
        when(orders.get(customer, id)).thenReturn(order(OrderStatus.READY, new BigDecimal("5.00"), List.of(), Instant.EPOCH));
        when(tracking.initial(id, null)).thenReturn(List.of(new TrackingFrame(null, "TRACKING_SNAPSHOT",
                snapshot(OrderStatus.READY, null, null, null))));
        assertThat(service.chat(customer, new ChatRequest("Where is my order?", id)).answer())
                .contains("ready for pickup").doesNotContain("five minutes");
    }

    @Test void unrelatedQuestionsDoNotLoadAnOrder() {
        assertThat(service.chat(customer, new ChatRequest("What is the weather in Paris?", id)).answer())
                .contains("food delivery");
        verifyNoInteractions(orders, tracking, ai);
    }

    @Test void simpleStatusQuestionExcludesOtherFacts() {
        when(orders.get(customer, id)).thenReturn(order(OrderStatus.DELIVERED, new BigDecimal("5.00"), List.of(), Instant.EPOCH));
        when(tracking.initial(id, null)).thenReturn(List.of(new TrackingFrame(null, "TRACKING_SNAPSHOT",
                snapshot(OrderStatus.DELIVERED, null, null, null))));
        groundedEcho();
        assertThat(service.chat(customer, new ChatRequest("Is my order delivered?", id)).answer()).contains("delivered successfully");
        verify(ai).answer(anyString(), any(), argThat(m -> m.keySet().equals(java.util.Set.of(Topic.STATUS))));
    }

    @Test void requiresOrderIdForOrderQuestions() {
        assertThatThrownBy(() -> service.chat(customer, new ChatRequest("Where is my order?", null)))
                .isInstanceOf(ApiException.class);
        verifyNoInteractions(ai, orders, tracking);
    }

    @Test void unauthorizedPrincipalsAndNonCustomerRolesAreRejected() {
        assertThatThrownBy(() -> service.chat(null, new ChatRequest("Is my order delivered?", id)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status())
                        .isEqualTo(org.springframework.http.HttpStatus.UNAUTHORIZED));
        var rider = new TomatoPrincipal(UUID.randomUUID(), "rider@example.invalid", Role.RIDER);
        assertThatThrownBy(() -> service.chat(rider, new ChatRequest("Is my order delivered?", id)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status())
                        .isEqualTo(org.springframework.http.HttpStatus.FORBIDDEN));
        verifyNoInteractions(ai, orders, tracking);
    }

    @Test void propagatesOwnershipAndMissingOrderResultsBeforeCallingProvider() {
        when(orders.get(customer, id)).thenThrow(ApiException.notFound("Order not found"));
        assertThatThrownBy(() -> service.chat(customer, new ChatRequest("Order status?", id)))
                .isInstanceOf(ApiException.class);
        verifyNoInteractions(ai, tracking);
    }

    @Test void rejectsBlankAndOversizedMessages() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertThat(validator.validate(new ChatRequest(" ", null))).isNotEmpty();
            assertThat(validator.validate(new ChatRequest("x".repeat(1001), null))).isNotEmpty();
        }
    }

    @Test void propagatesForbiddenOrderAccess() {
        when(orders.get(customer, id)).thenThrow(ApiException.forbidden("Forbidden"));
        assertThatThrownBy(() -> service.chat(customer, new ChatRequest("Where is my order and what are its status, payment, rider and ETA?", id)))
                .isInstanceOf(ApiException.class);
        verifyNoInteractions(ai, tracking);
    }

    @Test void generalHelpNeedsNoOrderLookup() {
        when(ai.answer(eq("Hello"), isNull(), anyMap())).thenReturn("Tomato lets you browse restaurant menus, place orders, pay and track delivery in the app.");
        assertThat(service.chat(customer, new ChatRequest("Hello", null)).answer()).contains("Tomato");
        verifyNoInteractions(orders, tracking);
    }
}
