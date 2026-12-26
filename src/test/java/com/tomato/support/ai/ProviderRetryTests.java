package com.tomato.support.ai;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import static org.assertj.core.api.Assertions.*;

class ProviderRetryTests {
    @Test void retriesTransientFailureOnce() {
        var calls = new AtomicInteger();
        assertThat(ProviderRetry.call(() -> {
            if (calls.incrementAndGet() == 1)
                throw new SupportProviderException(HttpStatus.SERVICE_UNAVAILABLE, "Unavailable", true);
            return "answer";
        })).isEqualTo("answer");
        assertThat(calls).hasValue(2);
    }

    @Test void doesNotRetryPermanentFailure() {
        var calls = new AtomicInteger();
        assertThatThrownBy(() -> ProviderRetry.call(() -> {
            calls.incrementAndGet();
            throw new SupportProviderException(HttpStatus.BAD_GATEWAY, "Invalid response");
        })).isInstanceOf(SupportProviderException.class);
        assertThat(calls).hasValue(1);
    }

    @Test void doesNotRetryIndefinitely() {
        var calls = new AtomicInteger();
        assertThatThrownBy(() -> ProviderRetry.call(() -> {
            calls.incrementAndGet();
            throw new SupportProviderException(HttpStatus.SERVICE_UNAVAILABLE, "Unavailable", true);
        })).isInstanceOf(SupportProviderException.class);
        assertThat(calls).hasValue(2);
    }
}
