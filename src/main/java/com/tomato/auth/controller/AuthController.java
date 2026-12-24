package com.tomato.auth.controller;

import com.tomato.auth.service.*;
import com.tomato.auth.dto.*;
import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.user.dto.UserResponse;
import com.tomato.common.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService auth;
    public AuthController(AuthService auth) { this.auth=auth; }
    @PostMapping("/register")
    @Operation(summary="Register a customer, restaurant or rider")
    @ApiResponses({@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode="201",description="Created"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode="400",description="Invalid request"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode="403",description="Admin registration forbidden"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode="409",description="Email already registered")})
    public ResponseEntity<ApiResponse<com.tomato.user.dto.UserResponse>> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(auth.register(request)));
    }
    @PostMapping("/login")
    @Operation(summary="Log in and receive a JWT")
    @ApiResponses({@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode="200",description="Authenticated"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode="400",description="Invalid request"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode="401",description="Invalid credentials")})
    public ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return ApiResponse.success(auth.login(request));
    }
    @GetMapping("/me")
    @Operation(summary="Get the authenticated user",security=@SecurityRequirement(name="bearerAuth"))
    @ApiResponses({@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode="200",description="Current user"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode="401",description="Missing or invalid token")})
    public ApiResponse<UserResponse> me(@AuthenticationPrincipal TomatoPrincipal principal) {
        return ApiResponse.success(auth.currentUser(principal.userId()));
    }
}

