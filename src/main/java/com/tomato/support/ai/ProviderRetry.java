package com.tomato.support.ai;

import java.util.function.Supplier;

final class ProviderRetry {
    private ProviderRetry() {}

    static String call(Supplier<String> request) {
        try {
            return request.get();
        } catch (SupportProviderException e) {
            if (!e.retryable()) throw e;
            try {
                Thread.sleep(200);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw e;
            }
            return request.get();
        }
    }
}
