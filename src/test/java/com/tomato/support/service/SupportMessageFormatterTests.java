package com.tomato.support.service;

import com.tomato.support.dto.SupportDtos.Item;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class SupportMessageFormatterTests {
    @Test void rupeeFormattingUsesIndianGroupingAndTwoDecimals() {
        assertThat(SupportMessageFormatter.rupees(new BigDecimal("580"))).isEqualTo("₹580.00");
        assertThat(SupportMessageFormatter.rupees(new BigDecimal("580.00"))).isEqualTo("₹580.00");
        assertThat(SupportMessageFormatter.rupees(new BigDecimal("123456.78"))).isEqualTo("₹1,23,456.78");
        assertThat(SupportMessageFormatter.rupees(new BigDecimal("10000000.05"))).isEqualTo("₹1,00,00,000.05");
        assertThat(SupportMessageFormatter.rupees(null)).isEqualTo("₹0.00");
    }

    @Test void instantsRenderReadablyInCustomerTimezone() {
        assertThat(SupportMessageFormatter.readable(Instant.parse("2026-12-25T10:41:59Z")))
                .isEqualTo("25 December 2026 at 4:11 PM IST");
        assertThat(SupportMessageFormatter.readable(Instant.parse("2026-12-26T18:29:00Z")))
                .isEqualTo("26 December 2026 at 11:59 PM IST");
        assertThat(SupportMessageFormatter.readable(null)).isEmpty();
    }

    @Test void statusesAndPaymentsTranslateToCustomerWording() {
        assertThat(SupportMessageFormatter.statusWord("PLACED")).isEqualTo("order placed");
        assertThat(SupportMessageFormatter.statusWord("CONFIRMED")).isEqualTo("confirmed");
        assertThat(SupportMessageFormatter.statusWord("ACCEPTED")).isEqualTo("confirmed");
        assertThat(SupportMessageFormatter.statusWord("PREPARING")).isEqualTo("being prepared");
        assertThat(SupportMessageFormatter.statusWord("READY")).isEqualTo("ready for pickup");
        assertThat(SupportMessageFormatter.statusWord("ASSIGNED")).isEqualTo("rider assigned");
        assertThat(SupportMessageFormatter.statusWord("PICKED_UP")).isEqualTo("picked up by rider");
        assertThat(SupportMessageFormatter.statusWord("DELIVERED")).isEqualTo("delivered");
        assertThat(SupportMessageFormatter.statusWord("CANCELLED")).isEqualTo("cancelled");
        assertThat(SupportMessageFormatter.statusWord("KITCHEN_EVENT")).isEqualTo("kitchen event");
        assertThat(SupportMessageFormatter.statusWord(null)).isEqualTo("being processed");
        assertThat(SupportMessageFormatter.paymentWord("PAID")).isEqualTo("complete");
        assertThat(SupportMessageFormatter.paymentWord("UNPAID")).isEqualTo("not yet made");
        assertThat(SupportMessageFormatter.paymentWord("FAILED")).isEqualTo("failed");
        assertThat(SupportMessageFormatter.paymentWord(null)).isEqualTo("pending");
    }

    @Test void itemListsJoinNaturallyAndHandleNull() {
        assertThat(SupportMessageFormatter.items(List.of(new Item("Dosa", 1)))).isEqualTo("1 × Dosa");
        assertThat(SupportMessageFormatter.items(List.of(new Item("Dosa", 2), new Item("Idli", 1))))
                .isEqualTo("2 × Dosa and 1 × Idli");
        assertThat(SupportMessageFormatter.items(List.of(new Item("Dosa", 2), new Item("Idli", 1), new Item("Vada", 3))))
                .isEqualTo("2 × Dosa, 1 × Idli and 3 × Vada");
        assertThat(SupportMessageFormatter.items(List.of())).isEmpty();
        assertThat(SupportMessageFormatter.items(null)).isEmpty();
    }

    @Test void orderIdentifierRequestsAreDetectedExplicitly() {
        assertThat(SupportMessageFormatter.wantsOrderIds("What is my order id?")).isTrue();
        assertThat(SupportMessageFormatter.wantsOrderIds("Please share my order number")).isTrue();
        assertThat(SupportMessageFormatter.wantsOrderIds("Show the ids of my orders")).isTrue();
        assertThat(SupportMessageFormatter.wantsOrderIds("Show me my order history")).isFalse();
        assertThat(SupportMessageFormatter.wantsOrderIds(null)).isFalse();
    }
}
