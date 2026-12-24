package com.tomato.tracking.dto;

import java.time.Instant;
import java.util.UUID;

public record LocationResponse(UUID riderId, double latitude, double longitude, Instant updatedAt) {}
