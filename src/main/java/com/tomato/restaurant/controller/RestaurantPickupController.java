package com.tomato.restaurant.controller;



import com.tomato.restaurant.service.RestaurantService;
import com.tomato.restaurant.dto.PickupLocationRequest;
import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.response.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@SecurityRequirement(name="bearerAuth")
public class RestaurantPickupController {
    private final RestaurantService restaurants;
    public RestaurantPickupController(RestaurantService restaurants) { this.restaurants=restaurants; }
    @PatchMapping("/api/restaurants/me/location") @PreAuthorize("hasRole('RESTAURANT')")
    @Operation(summary="Set your restaurant pickup coordinates")
    public ApiResponse<PickupLocationRequest> update(@AuthenticationPrincipal TomatoPrincipal p,@Valid @RequestBody PickupLocationRequest request) {
        return ApiResponse.success(restaurants.updatePickupLocation(p.userId(), request));
    }
}
