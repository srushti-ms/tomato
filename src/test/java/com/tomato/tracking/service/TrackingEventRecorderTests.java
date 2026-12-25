package com.tomato.tracking.service;

import com.tomato.order.entity.OrderStatus;
import com.tomato.tracking.entity.TrackingEventType;
import com.tomato.tracking.repository.TrackingEventRepository;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;

class TrackingEventRecorderTests {
    private final TrackingEventRepository repository = mock(TrackingEventRepository.class);
    private final TrackingEtaService eta = mock(TrackingEtaService.class);
    private final TrackingEventRecorder recorder = new TrackingEventRecorder(repository, eta);
    private final UUID order = UUID.randomUUID(), rider = UUID.randomUUID();

    @Test void recordsStableKeysAndStructuredPayloads() {
        recorder.status(order, OrderStatus.READY);
        recorder.assigned(order, rider);
        Instant time = Instant.parse("2026-01-01T00:00:00Z");
        recorder.location(order, rider, 12.0, 77.0, time);
        verify(repository).append(order, TrackingEventType.ORDER_STATUS_UPDATED, "status:READY", Map.of("status", "READY"));
        verify(repository).append(order, TrackingEventType.RIDER_ASSIGNED, "assigned:" + rider, Map.of("riderId", rider));
        verify(repository).append(order, TrackingEventType.RIDER_LOCATION_UPDATED, "location:" + rider + ":" + time.toEpochMilli(),
                Map.of("riderId", rider, "latitude", 12.0, "longitude", 77.0, "updatedAt", time));
        verify(eta).refresh(order, "status:READY", null, null);
        verify(eta).refresh(order, "assigned:" + rider, null, null);
        verify(eta, never()).refresh(eq(order), startsWith("location:"), eq(rider), any());
    }
}
