package com.tomato.rider.service;

import java.util.UUID;

public interface ActiveRiderOrderCounter {
    long activeCount(UUID riderId);
}
