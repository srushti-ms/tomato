package com.tomato.support.service;

import com.tomato.support.dto.SupportDtos.OrderContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class DeliveryDelayClassifierTests {
    private final DeliveryDelayClassifier classifier = new DeliveryDelayClassifier();

    private OrderContext order(String status, String payment, boolean rider) {
        return new OrderContext(UUID.randomUUID(), status, payment, Instant.EPOCH, "Kitchen",
                List.of(), BigDecimal.TEN, rider, null, null);
    }

    @Test void identifiesWaitingStageWithoutClaimingCause() {
        assertThat(classifier.assess(order("PLACED","PENDING",false)).stage()).isEqualTo(DeliveryDelayClassifier.Stage.PAYMENT);
        assertThat(classifier.assess(order("ACCEPTED","PAID",false)).stage()).isEqualTo(DeliveryDelayClassifier.Stage.PREPARATION);
        assertThat(classifier.assess(order("READY","PAID",false)).stage()).isEqualTo(DeliveryDelayClassifier.Stage.RIDER_ASSIGNMENT);
        assertThat(classifier.assess(order("READY","PAID",true)).stage()).isEqualTo(DeliveryDelayClassifier.Stage.PICKUP);
        assertThat(classifier.assess(order("PICKED_UP","PAID",true)).stage()).isEqualTo(DeliveryDelayClassifier.Stage.DELIVERY);
        assertThat(classifier.assess(order("DELIVERED","PAID",true)).stage()).isEqualTo(DeliveryDelayClassifier.Stage.INSUFFICIENT_DATA);
        assertThat(classifier.assess(null).causeConfirmed()).isFalse();
    }
}
