package com.tomato.order;

import java.util.UUID;

/** Assignment is introduced in a later phase. Deny access until an assignment can be verified. */
public interface RiderOrderAuthorization {
    boolean isAssigned(UUID riderId, UUID orderId);
}
