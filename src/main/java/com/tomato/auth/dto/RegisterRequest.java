package com.tomato.auth.dto;

import com.tomato.auth.dto.*;
import com.tomato.auth.security.*;
import com.tomato.auth.service.*;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
public record RegisterRequest(
    @NotBlank @Email @Size(max=254) String email,
    @StrongPassword @Schema(accessMode=Schema.AccessMode.WRITE_ONLY) String password,
    @NotBlank @Pattern(regexp="CUSTOMER|RESTAURANT|RIDER|ADMIN") String role,
    @Size(max=500) String address,
    @DecimalMin("-90") @DecimalMax("90") Double latitude,
    @DecimalMin("-180") @DecimalMax("180") Double longitude,
    @Size(max=200) String restaurantName, @Size(max=1000) String description) {
    public RegisterRequest { email = EmailNormalizer.normalize(email); }
}
