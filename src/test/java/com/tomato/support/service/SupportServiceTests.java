package com.tomato.support.service;

import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.exception.ApiException;
import com.tomato.order.entity.OrderPaymentStatus;
import com.tomato.order.entity.OrderStatus;
import com.tomato.order.dto.OrderDtos.OrderResponse;
import com.tomato.order.service.OrderService;
import com.tomato.support.ai.AiProvider;
import com.tomato.support.ai.AiProvider.Topic;
import com.tomato.support.dto.SupportDtos.ChatRequest;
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

    @Test void usesAuthoritativeFactsAndReportsUnavailableEtaAndRider() {
        var order = new OrderResponse(id, customer.userId(), UUID.randomUUID(), OrderStatus.READY,
                new BigDecimal("5.00"), List.of(), List.of(), Instant.EPOCH, OrderPaymentStatus.PAID);
        var snapshot = new TrackingSnapshot(id, OrderStatus.READY,
                new TrackingSnapshot.Restaurant(UUID.randomUUID(), "Test restaurant", null, null), null, null, null);
        when(orders.get(customer, id)).thenReturn(order);
        when(tracking.initial(id, null)).thenReturn(List.of(new TrackingFrame(null, "TRACKING_SNAPSHOT", snapshot)));
        when(ai.answer(anyString(), any(), any())).thenAnswer(inv -> { var facts = (java.util.Map<Topic,String>) inv.getArgument(2); return facts.get(Topic.STATUS) + " " + facts.get(Topic.PAYMENT) + " " + facts.get(Topic.RIDER) + " " + facts.get(Topic.ETA); });
        var answer = service.chat(customer, new ChatRequest("Where is my order?", id));
        assertThat(answer.answer()).contains("READY", "PAID", "not been assigned", "ETA is not available");
        verify(ai).answer(eq("Where is my order?"), argThat(c -> !c.riderAssigned() && c.estimatedDeliveryAt() == null), anyMap());
    }

    @Test void requiresOrderIdForOrderQuestions() {
        assertThatThrownBy(() -> service.chat(customer, new ChatRequest("Where is my order?", null)))
                .isInstanceOf(ApiException.class);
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

    @Test void rejectsInventedFacts() {
        when(ai.answer(eq("Hello"), isNull(), anyMap())).thenReturn("Your order will arrive in five minutes.");
        assertThatThrownBy(() -> service.chat(customer, new ChatRequest("Hello", null)))
                .isInstanceOf(com.tomato.support.ai.SupportProviderException.class);
    }

    @Test void propagatesForbiddenOrderAccess() {
        when(orders.get(customer, id)).thenThrow(ApiException.forbidden("Forbidden"));
        assertThatThrownBy(() -> service.chat(customer, new ChatRequest("Where is my order?", id)))
                .isInstanceOf(ApiException.class);
        verifyNoInteractions(ai, tracking);
    }

    @Test void generalHelpNeedsNoOrderLookup() {
        when(ai.answer(eq("Hello"), isNull(), anyMap())).thenReturn("Tomato lets you browse restaurant menus, place orders, pay and track delivery in the app.");
        assertThat(service.chat(customer, new ChatRequest("Hello", null)).answer()).contains("Tomato");
        verifyNoInteractions(orders, tracking);
    }
}