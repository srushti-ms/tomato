package com.tomato.rider.controller;



import com.tomato.rider.service.*;
import com.tomato.rider.dto.*;
import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.response.ApiResponse;
import com.tomato.rider.dto.RiderDtos.*;
import com.tomato.tracking.dto.LocationRequest;
import com.tomato.tracking.dto.LocationResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/riders")
@SecurityRequirement(name="bearerAuth")
public class RiderController {
    private final RiderService riders;
    public RiderController(RiderService riders) { this.riders=riders; }
    @GetMapping("/me") @PreAuthorize("hasRole('RIDER')")
    @Operation(summary="View your rider profile and capacity")
    public ApiResponse<RiderResponse> me(@AuthenticationPrincipal TomatoPrincipal p) {
        return ApiResponse.success(riders.me(p));
    }
    @PatchMapping("/me/availability") @PreAuthorize("hasRole('RIDER')")
    @Operation(summary="Set your availability", description="Going offline is blocked while active orders are assigned.")
    public ApiResponse<RiderResponse> availability(@AuthenticationPrincipal TomatoPrincipal p,
            @Valid @RequestBody AvailabilityRequest request) {
        return ApiResponse.success(riders.availability(p,request.available()));
    }
    @PostMapping("/{id}/location") @PreAuthorize("hasRole('RIDER')")
    @Operation(summary="Update your online rider location", description="Use the rider profile ID from /api/riders/me. Coordinates are validated and stored with full latitude precision.")
    public ApiResponse<LocationResponse> update(@AuthenticationPrincipal TomatoPrincipal p,@PathVariable UUID id,
            @Valid @RequestBody LocationRequest request) {
        return ApiResponse.success(riders.updateLocation(p,id,request));
    }
    @GetMapping("/{id}/location") @PreAuthorize("hasAnyRole('RIDER','ADMIN')")
    @Operation(summary="View a rider location", description="Riders can view their own location. Admins can view any rider location.")
    public ApiResponse<LocationResponse> location(@AuthenticationPrincipal TomatoPrincipal p,@PathVariable UUID id) {
        return ApiResponse.success(riders.location(p,id));
    }
}
