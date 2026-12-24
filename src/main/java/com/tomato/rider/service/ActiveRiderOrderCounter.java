package com.tomato.rider.service;

import java.util.UUID;
import java.util.List;

public interface ActiveRiderOrderCounter {
    long activeCount(UUID riderId);
    List<UUID> activeOrderIds(UUID riderId);
}
