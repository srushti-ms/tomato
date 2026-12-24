package com.tomato.dispatch.entity;

import java.time.Instant;
import java.util.UUID;

public record RiderOffer(UUID id, UUID orderId, UUID riderId, String status, Instant createdAt, Instant expiresAt) {}
