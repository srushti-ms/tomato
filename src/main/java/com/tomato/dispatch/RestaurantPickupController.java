package com.tomato.dispatch;

import com.tomato.auth.TomatoPrincipal;
import com.tomato.common.response.ApiResponse;
import com.tomato.rider.RiderGeoStore;
import com.tomato.rider.RiderDtos.LocationRequest;
import com.tomato.user.RestaurantProfileRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import com.tomato.common.exception.ApiException;

@RestController
@SecurityRequirement(name="bearerAuth")
public class RestaurantPickupController {
    private final RestaurantProfileRepository restaurants;
    public RestaurantPickupController(RestaurantProfileRepository restaurants) { this.restaurants=restaurants; }
    @PatchMapping("/api/restaurants/me/location") @PreAuthorize("hasRole('RESTAURANT')") @Transactional
    @Operation(summary="Set your restaurant pickup coordinates")
    public ApiResponse<LocationRequest> update(@AuthenticationPrincipal TomatoPrincipal p,@Valid @RequestBody LocationRequest request) {
        RiderGeoStore.validate(request.latitude(),request.longitude());
        var restaurant=restaurants.lockByUserId(p.userId()).orElseThrow(() -> ApiException.notFound("Restaurant not found"));
        restaurant.updatePickupLocation(request.latitude(),request.longitude());
        return ApiResponse.success(request);
    }
}
