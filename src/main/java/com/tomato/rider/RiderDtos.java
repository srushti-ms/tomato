package com.tomato.rider;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;

public final class RiderDtos {
    private RiderDtos() {}
    public record AvailabilityRequest(@NotNull Boolean available) {}
    public record LocationRequest(@NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude,
                                  @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude) {}
    public record RiderResponse(UUID id, boolean available, int capacity, long activeOrders, Instant lastLocationAt) {}
    public record LocationResponse(UUID riderId, double latitude, double longitude, Instant updatedAt) {}
}
