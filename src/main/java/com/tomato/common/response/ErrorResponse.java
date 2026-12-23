package com.tomato.common.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ErrorResponse(boolean success, String message, Instant timestamp, String path,
                            List<ValidationError> validationErrors) {
    public record ValidationError(String field, String message) {}
}
