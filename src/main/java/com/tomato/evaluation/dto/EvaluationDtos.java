package com.tomato.evaluation.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

public final class EvaluationDtos {
    private EvaluationDtos() {}

    public record ActorRequest(
            @NotNull @Min(0) @Max(500) Integer riders,
            @NotNull @Min(0) @Max(50) Integer restaurants,
            @NotNull @Min(0) @Max(2000) Integer customers,
            @NotNull @Valid Near near,
            @NotNull @Min(1) @Max(10) @JsonProperty("rider_capacity") Integer riderCapacity) {
        public record Near(@NotNull @DecimalMin("-90") @DecimalMax("90") Double lat,
                           @NotNull @DecimalMin("-180") @DecimalMax("180") Double lng) {}
    }

    public record ActorResponse(List<RiderActor> riders, List<Actor> restaurants, List<Actor> customers) {}

    public record RiderActor(UUID id, String token, int capacity) {}

    public record Actor(UUID id, String token) {}
}
