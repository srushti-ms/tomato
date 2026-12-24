package com.tomato.menu.dto;



import com.tomato.menu.entity.*;
import com.tomato.menu.dto.*;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.UUID;

public final class MenuDtos {
    private MenuDtos() {}
    public record ItemRequest(
            @NotBlank @Size(max=200) String name,
            @Size(max=1000) String description,
            @NotNull @DecimalMin("0.01") @Digits(integer=10, fraction=2) BigDecimal price,
            @Size(max=2048) @Pattern(regexp="https?://\\S+") String imageUrl,
            Boolean available,
            @NotBlank @Size(max=80) String category) {}
    public record ItemResponse(UUID id, UUID restaurantId, String name, String description, BigDecimal price,
                               String imageUrl, boolean available, String category) {
        public static ItemResponse from(MenuItem item) {
            return new ItemResponse(item.getId(), item.getRestaurant().getId(), item.getName(), item.getDescription(),
                    item.getPrice(), item.getImageUrl(), item.isAvailable(), item.getCategory());
        }
    }
}
