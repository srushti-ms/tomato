package com.tomato.payment.controller;



import com.tomato.payment.service.*;
import com.tomato.payment.dto.*;
import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.exception.ApiException;
import com.tomato.common.response.ApiResponse;
import com.tomato.payment.dto.PaymentDtos.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Validator;
import java.io.IOException;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
public class PaymentController {
    private final PaymentService payments;
    private final WebhookSignatureVerifier signatures;
    private final ObjectMapper mapper;
    private final Validator validator;

    public PaymentController(PaymentService payments, WebhookSignatureVerifier signatures, ObjectMapper mapper, Validator validator) {
        this.payments=payments; this.signatures=signatures; this.mapper=mapper; this.validator=validator;
    }

    @PostMapping("/api/orders/{id}/payment")
    @PreAuthorize("hasRole('CUSTOMER')")
    @SecurityRequirement(name="bearerAuth")
    @Operation(summary="Initiate a mock payment", description="Only the order owner can initiate payment. Repeated requests return the pending payment.")
    public ApiResponse<PaymentResponse> initiate(@AuthenticationPrincipal TomatoPrincipal principal, @PathVariable UUID id) {
        return ApiResponse.success(payments.initiate(principal, id));
    }

    @PostMapping(value="/api/payments/webhook", consumes="application/json")
    @Operation(summary="Receive a mock payment event",
        description="Requires X-Signature in the form t=<unix_timestamp>,v1=<hex HMAC-SHA256> over timestamp + '.' + exact request bytes.")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required=true,
        content=@Content(schema=@Schema(implementation=WebhookPayload.class)))
    public ApiResponse<WebhookResponse> webhook(@RequestHeader(value="X-Signature", required=false) String signature,
            @RequestBody byte[] body) {
        signatures.verify(signature, body);
        WebhookPayload payload;
        try {
            payload=mapper.readValue(body, WebhookPayload.class);
        } catch (IOException | IllegalArgumentException e) {
            throw ApiException.badRequest("Invalid webhook payload");
        }
        if (payload == null || !validator.validate(payload).isEmpty()) throw ApiException.badRequest("Invalid webhook payload");
        return ApiResponse.success(payments.process(payload));
    }
}
