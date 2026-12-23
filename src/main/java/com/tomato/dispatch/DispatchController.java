package com.tomato.dispatch;

import com.tomato.auth.TomatoPrincipal;
import com.tomato.common.response.ApiResponse;
import com.tomato.dispatch.DispatchStore.Offer;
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
    @GetMapping @Operation(summary="List your rider offers", description="Use the rider profile ID from /api/riders/me.")
    public ApiResponse<List<Offer>> offers(@AuthenticationPrincipal TomatoPrincipal p,@PathVariable UUID id) {
        return ApiResponse.success(dispatch.offers(p,id));
    }
    @PostMapping("/{offerId}/accept") @Operation(summary="Accept an active offer")
    public ApiResponse<Offer> accept(@AuthenticationPrincipal TomatoPrincipal p,@PathVariable UUID id,@PathVariable UUID offerId) {
        return ApiResponse.success(dispatch.respond(p,id,offerId,true));
    }
    @PostMapping("/{offerId}/reject") @Operation(summary="Reject an active offer")
    public ApiResponse<Offer> reject(@AuthenticationPrincipal TomatoPrincipal p,@PathVariable UUID id,@PathVariable UUID offerId) {
        return ApiResponse.success(dispatch.respond(p,id,offerId,false));
    }
}
