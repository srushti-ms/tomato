package com.tomato.menu.controller;



import com.tomato.menu.service.*;
import com.tomato.menu.dto.*;
import com.tomato.auth.security.TomatoPrincipal;
import com.tomato.common.response.ApiResponse;
import com.tomato.menu.dto.MenuDtos.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@SecurityRequirement(name="bearerAuth")
public class MenuController {
    private final MenuService menus;
    public MenuController(MenuService menus) { this.menus = menus; }

    @PostMapping("/api/restaurant/menu-items") @PreAuthorize("hasRole('RESTAURANT')")
    @Operation(summary="Add a menu item")
    public ApiResponse<ItemResponse> create(@AuthenticationPrincipal TomatoPrincipal p, @Valid @RequestBody ItemRequest r) {
        return ApiResponse.success(menus.create(p.userId(), r));
    }
    @PutMapping("/api/restaurant/menu-items/{id}") @PreAuthorize("hasRole('RESTAURANT')")
    @Operation(summary="Replace a menu item owned by this restaurant")
    public ApiResponse<ItemResponse> update(@AuthenticationPrincipal TomatoPrincipal p, @PathVariable UUID id,
                                             @Valid @RequestBody ItemRequest r) {
        return ApiResponse.success(menus.update(p.userId(), id, r));
    }
    @DeleteMapping("/api/restaurant/menu-items/{id}") @PreAuthorize("hasRole('RESTAURANT')")
    @Operation(summary="Deactivate an owned menu item")
    public ApiResponse<Void> deactivate(@AuthenticationPrincipal TomatoPrincipal p, @PathVariable UUID id) {
        menus.deactivate(p.userId(), id); return ApiResponse.success(null);
    }
    @GetMapping("/api/restaurant/menu-items") @PreAuthorize("hasRole('RESTAURANT')")
    @Operation(summary="View your restaurant menu, including unavailable items")
    public ApiResponse<List<ItemResponse>> own(@AuthenticationPrincipal TomatoPrincipal p) {
        return ApiResponse.success(menus.ownMenu(p.userId()));
    }
    @GetMapping("/api/restaurants/{id}/menu") @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary="View available items at an active restaurant")
    public ApiResponse<List<ItemResponse>> menu(@PathVariable UUID id) {
        return ApiResponse.success(menus.publicMenu(id));
    }
    @PatchMapping("/api/restaurants/{id}/active") @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary="Set restaurant activation status")
    public ApiResponse<Void> active(@PathVariable UUID id, @RequestParam boolean active) {
        menus.setActive(id, active); return ApiResponse.success(null);
    }
}
