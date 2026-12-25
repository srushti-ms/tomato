package com.tomato.tracking.service;

import com.tomato.tracking.dto.TrackingFrame;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class TrackingStreamServiceTests {
    @Test void pollsForNewFramesAndCancelsOnCompletion() throws Exception {
        UUID order = UUID.randomUUID(), first = UUID.randomUUID(), second = UUID.randomUUID();
        var replay = mock(TrackingReplayService.class);
        when(replay.initial(order, null)).thenReturn(List.of(new TrackingFrame(first, "TRACKING_SNAPSHOT", "snapshot")));
        when(replay.replay(order, first)).thenReturn(List.of(new TrackingFrame(second, "RIDER_ASSIGNED", "rider")));
        var delivered = new CountDownLatch(2);
        var stream = new TrackingStreamService(replay);
        try (var construction = mockConstruction(SseEmitter.class, (emitter, context) ->
                doAnswer(inv -> { delivered.countDown(); return null; }).when(emitter).send(any(SseEmitter.SseEventBuilder.class)))) {
            stream.open(order, null);
            var emitter = construction.constructed().getFirst();
            assertThat(delivered.await(5, TimeUnit.SECONDS)).isTrue();
            verify(replay, timeout(5000)).replay(order, first);
            var callback = ArgumentCaptor.forClass(Runnable.class);
            verify(emitter).onCompletion(callback.capture());
            callback.getValue().run();
            verify(emitter, atLeast(1)).send(any(SseEmitter.SseEventBuilder.class));
        } finally { stream.shutdown(); }
    }
}
