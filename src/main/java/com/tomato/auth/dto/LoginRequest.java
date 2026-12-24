package com.tomato.auth.dto;

import com.tomato.auth.dto.*;
import com.tomato.auth.security.EmailNormalizer;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
public record LoginRequest(@NotBlank @Email @Size(max=254) String email,
    @NotBlank @Size(max=72) @Schema(accessMode=Schema.AccessMode.WRITE_ONLY) String password) {
    public LoginRequest { email = EmailNormalizer.normalize(email); }
}
