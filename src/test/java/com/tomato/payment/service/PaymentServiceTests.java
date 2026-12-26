package com.tomato.payment.service;
import com.tomato.payment.repository.PaymentWebhookEventRepository;
import com.tomato.payment.repository.PaymentRepository;
import com.tomato.payment.entity.PaymentStatus;
import com.tomato.payment.entity.Payment;

import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.exception.ApiException;
import com.tomato.menu.entity.MenuItem;
import com.tomato.order.dto.*;
import com.tomato.order.entity.*;
import com.tomato.order.repository.*;
import com.tomato.order.service.*;
import com.tomato.payment.dto.PaymentDtos.*;
import com.tomato.user.entity.*;
import com.tomato.user.repository.*;
import com.tomato.user.dto.*;
import com.tomato.restaurant.entity.*;
import com.tomato.rider.entity.*;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PaymentServiceTests {
    final UUID orderId=UUID.randomUUID(), customerId=UUID.randomUUID();
    final FoodOrderRepository orders=mock(FoodOrderRepository.class);
    final PaymentRepository payments=mock(PaymentRepository.class);
    final PaymentWebhookEventRepository events=mock(PaymentWebhookEventRepository.class);
    final PaymentService service=new PaymentService(orders,payments,events);
    final TomatoPrincipal customer=new TomatoPrincipal(customerId,"customer@example.invalid",Role.CUSTOMER);
    FoodOrder order;

    @BeforeEach void setup() {
        User user=mock(User.class);
        when(user.getId()).thenReturn(customerId);
        order=new FoodOrder(user,mock(RestaurantProfile.class));
        MenuItem item=mock(MenuItem.class);
        when(item.getPrice()).thenReturn(new BigDecimal("5.00"));
        order.addItem(item,1);
        when(orders.lockById(orderId)).thenReturn(Optional.of(order));
        when(payments.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    }

    @Test void initiationIsIdempotent() {
        var first=service.initiate(customer,orderId);
        assertThat(first.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(first.amount()).isEqualTo(500);
        assertThat(order.getPaymentStatus()).isEqualTo(OrderPaymentStatus.PENDING);
        var capture=org.mockito.ArgumentCaptor.forClass(Payment.class);
        verify(payments).saveAndFlush(capture.capture());
        var pending=capture.getValue();
        when(payments.findByOrder_IdAndStatus(orderId,PaymentStatus.PENDING)).thenReturn(Optional.of(pending));
        assertThat(service.initiate(customer,orderId).reference()).isEqualTo(first.reference());
        verify(payments,times(1)).saveAndFlush(any());
    }

    @Test void failedAttemptsCanBeRetriedWhileTheirHistoryIsPreserved() {
        var first=service.initiate(customer,orderId);
        var failed=new Payment(order,500);
        order.markPaymentFailed();
        when(payments.findByOrder_IdAndStatus(orderId,PaymentStatus.PENDING)).thenReturn(Optional.empty());
        var retry=service.initiate(customer,orderId);
        assertThat(retry.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(retry.reference()).isNotEqualTo(first.reference());
        assertThat(order.getPaymentStatus()).isEqualTo(OrderPaymentStatus.PENDING);
        assertThat(failed.getStatus()).isEqualTo(PaymentStatus.FAILED);
        verify(payments,times(2)).saveAndFlush(any());
        // A paid order never allows another attempt, and neither does a non-PLACED order.
        order.markPaymentPaid();
        assertThatThrownBy(() -> service.initiate(customer,orderId))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.status()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test void nonPlacedOrdersCannotStartOrRetryPayments() {
        var placedOrder=order;
        org.mockito.Mockito.when(placedOrder.getStatus()).thenReturn(OrderStatus.CANCELLED);
        assertThatThrownBy(() -> service.initiate(customer,orderId))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.status()).isEqualTo(HttpStatus.CONFLICT));
        verify(payments,never()).saveAndFlush(any());
    }

    @Test void failedEventCompletesPayment() {
        var payment=new Payment(order,500);
        order.markPaymentPending();
        when(payments.findByOrder_IdAndStatus(orderId,PaymentStatus.PENDING)).thenReturn(Optional.of(payment));
        when(events.claim("evt_fail",orderId,"payment.failed",500,"APPLIED")).thenReturn(1);
        var result=service.process(new WebhookPayload("evt_fail","payment.failed",new WebhookData(orderId,500L)));
        assertThat(result.paymentStatus()).isEqualTo(OrderPaymentStatus.FAILED);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
    }

    @Test void rejectsWrongAmountAndIgnoresLateFailure() {
        order.markPaymentPending();
        order.markPaymentPaid();
        var wrong=new WebhookPayload("evt_wrong","payment.failed",new WebhookData(orderId,499L));
        assertThatThrownBy(() -> service.process(wrong)).isInstanceOfSatisfying(ApiException.class,
            e -> assertThat(e.status()).isEqualTo(HttpStatus.BAD_REQUEST));
        when(events.claim("evt_late",orderId,"payment.failed",500,"IGNORED_ALREADY_PAID")).thenReturn(1);
        var result=service.process(new WebhookPayload("evt_late","payment.failed",new WebhookData(orderId,500L)));
        assertThat(result.paymentStatus()).isEqualTo(OrderPaymentStatus.PAID);
        verifyNoInteractions(payments);
    }
}


