package com.tomato.dispatch.controller;


import com.tomato.dispatch.service.*;
import com.tomato.dispatch.dto.*;
import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.response.ApiResponse;
import com.tomato.dispatch.dto.RiderOfferResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/riders/{id}/offers")
@PreAuthorize("hasRole('RIDER')")
@SecurityRequirement(name="bearerAuth")
public class DispatchController {
    private final DispatchService dispatch;
    public DispatchController(DispatchService dispatch) { this.dispatch=dispatch; }

    public record Offer(UUID offer_id, UUID order_id) {}
    public record Offers(List<Offer> offers) {}
    @GetMapping @Operation(summary="List your rider offers", description="Use the rider profile ID from /api/riders/me.")
    public Offers offers(@AuthenticationPrincipal TomatoPrincipal p,@PathVariable UUID id) {
        return new Offers(dispatch.offers(p,id).stream().filter(o -> o.status().equals("PENDING"))
                .map(o -> new Offer(o.id(),o.orderId())).toList());
    }
    @PostMapping("/{offerId}/accept") @Operation(summary="Accept an active offer")
    public ApiResponse<RiderOfferResponse> accept(@AuthenticationPrincipal TomatoPrincipal p,@PathVariable UUID id,@PathVariable UUID offerId) {
        return ApiResponse.success(dispatch.respond(p,id,offerId,true));
    }
    @PostMapping("/{offerId}/reject") @Operation(summary="Reject an active offer")
    public ApiResponse<RiderOfferResponse> reject(@AuthenticationPrincipal TomatoPrincipal p,@PathVariable UUID id,@PathVariable UUID offerId) {
        return ApiResponse.success(dispatch.respond(p,id,offerId,false));
    }
}
