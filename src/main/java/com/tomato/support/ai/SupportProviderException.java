package com.tomato.support.ai;

import org.springframework.http.HttpStatus;

public class SupportProviderException extends RuntimeException {
    private final HttpStatus status;
    private final boolean retryable;
    public SupportProviderException(HttpStatus status, String message) {
        super(message);
        this.status = status;
        this.retryable = false;
    }
    public SupportProviderException(HttpStatus status, String message, boolean retryable) {
        super(message);
        this.status = status;
        this.retryable = retryable;
    }
    public boolean retryable() { return retryable; }
    public HttpStatus status() { return status; }
}