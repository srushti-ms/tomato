package com.tomato.common.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.common.response.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

/** Writes the project's standard error envelope for filter-level rejections. */
@Component
public class HttpLimitErrorWriter {
    private final ObjectMapper mapper;

    public HttpLimitErrorWriter(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public void write(HttpServletRequest request, HttpServletResponse response, int status,
            String message, String retryAfterSeconds) throws IOException {
        if (response.isCommitted()) return;
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        if (retryAfterSeconds != null) response.setHeader("Retry-After", retryAfterSeconds);
        mapper.writeValue(response.getOutputStream(),
                new ErrorResponse(false, message, Instant.now(), request.getRequestURI(), null));
    }
}
