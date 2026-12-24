package com.tomato.rider.dto;



import com.tomato.rider.entity.*;
import com.tomato.rider.dto.*;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;

public final class RiderDtos {
    private RiderDtos() {}
    public record AvailabilityRequest(@NotNull Boolean available) {}
    public record RiderResponse(UUID id, boolean available, int capacity, long activeOrders, Instant lastLocationAt) {}
}
