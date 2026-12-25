package com.tomato.tracking.dto;

import java.util.UUID;

/** Transport-neutral representation of a snapshot or a journal entry. */
public record TrackingFrame(UUID id, String event, Object data) {}
