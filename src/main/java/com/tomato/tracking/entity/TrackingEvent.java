package com.tomato.tracking.entity;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;

public record TrackingEvent(UUID id, UUID orderId, long sequence, TrackingEventType type,
                            Instant timestamp, JsonNode payload) {}
