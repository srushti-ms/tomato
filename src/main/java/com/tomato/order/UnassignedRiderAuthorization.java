package com.tomato.order;

import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class UnassignedRiderAuthorization implements RiderOrderAuthorization {
    @Override public boolean isAssigned(UUID riderId, UUID orderId) { return false; }
}
