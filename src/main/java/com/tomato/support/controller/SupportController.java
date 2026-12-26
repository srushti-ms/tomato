package com.tomato.support.controller;

import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.response.ApiResponse;
import com.tomato.common.response.ErrorResponse;
import com.tomato.support.ai.SupportProviderException;
import com.tomato.support.dto.SupportDtos.ChatRequest;
import com.tomato.support.dto.SupportDtos.ChatResponse;
import com.tomato.support.service.SupportService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Instant;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/support")
public class SupportController {
    private final SupportService support;
    public SupportController(SupportService support) { this.support = support; }

    // "/chat" is the public endpoint shipped with the support feature; "/ask" is the
    // alias introduced later. Both remain available to existing clients.
    @PostMapping({"/chat", "/ask"})
    @PreAuthorize("hasRole('CUSTOMER')")
    public ApiResponse<ChatResponse> chat(@AuthenticationPrincipal TomatoPrincipal principal,
            @Valid @RequestBody ChatRequest request) {
        return ApiResponse.success(support.chat(principal, request));
    }

    @ExceptionHandler(SupportProviderException.class)
    public ResponseEntity<ErrorResponse> providerError(SupportProviderException error, HttpServletRequest request) {
        return ResponseEntity.status(error.status()).body(
                new ErrorResponse(false, error.getMessage(), Instant.now(), request.getRequestURI(), null));
    }
}