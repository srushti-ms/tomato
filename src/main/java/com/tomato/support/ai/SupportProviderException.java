package com.tomato.support.ai;

import org.springframework.http.HttpStatus;

public class SupportProviderException extends RuntimeException {
    private final HttpStatus status;
    public SupportProviderException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }
    public HttpStatus status() { return status; }
}