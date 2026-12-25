package com.tomato.tracking.service;

import com.tomato.order.entity.OrderStatus;
import com.tomato.tracking.dto.TrackingFrame;
import com.tomato.tracking.dto.TrackingSnapshot;
import com.tomato.tracking.entity.TrackingEvent;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Internal stream transport. Only call after the caller has established order ownership. */
@Service
public class TrackingStreamService {
    private final TrackingReplayService replay;
    private final ScheduledThreadPoolExecutor workers = new ScheduledThreadPoolExecutor(4);

    public TrackingStreamService(TrackingReplayService replay) {
        this.replay = replay;
        workers.setRemoveOnCancelPolicy(true);
    }

    public SseEmitter open(UUID orderId, String lastEventId) {
        var initial = replay.initial(orderId, lastEventId);
        var emitter = new SseEmitter(TimeUnit.MINUTES.toMillis(5));
        var closed = new AtomicBoolean();
        var task = new AtomicReference<ScheduledFuture<?>>();
        Runnable cleanup = () -> {
            closed.set(true);
            var future = task.get();
            if (future != null) future.cancel(false);
        };
        emitter.onCompletion(cleanup);
        emitter.onTimeout(() -> { cleanup.run(); emitter.complete(); });
        emitter.onError(error -> cleanup.run());
        var cursor = new AtomicReference<UUID>();
        try {
            if (initial.isEmpty() && lastEventId != null) cursor.set(UUID.fromString(lastEventId));
            if (initial.isEmpty() && replay.isTerminalAtCursor(orderId, cursor.get())) {
                cleanup.run();
                emitter.complete();
                return emitter;
            }
            for (var frame : initial) {
                send(emitter, frame);
                cursor.set(frame.id());
                if (terminal(frame)) {
                    cleanup.run();
                    emitter.complete();
                    return emitter;
                }
            }
        } catch (IOException | RuntimeException e) {
            cleanup.run();
            emitter.completeWithError(e);
            return emitter;
        }
        var heartbeat = new AtomicReference<>(System.nanoTime());
        var future = workers.scheduleWithFixedDelay(() -> {
            if (closed.get()) return;
            try {
                for (var frame : replay.replay(orderId, cursor.get())) {
                    send(emitter, frame);
                    cursor.set(frame.id());
                    if (terminal(frame)) {
                        cleanup.run();
                        emitter.complete();
                        return;
                    }
                }
                long now = System.nanoTime();
                if (now - heartbeat.get() >= TimeUnit.SECONDS.toNanos(15)) {
                    emitter.send(SseEmitter.event().comment("heartbeat"));
                    heartbeat.set(now);
                }
            } catch (IOException | RuntimeException e) {
                cleanup.run();
                emitter.completeWithError(e);
            }
        }, 1, 1, TimeUnit.SECONDS);
        task.set(future);
        if (closed.get()) future.cancel(false);
        return emitter;
    }

    private void send(SseEmitter emitter, TrackingFrame frame) throws IOException {
        var event = SseEmitter.event().name(frame.event()).data(frame.data());
        if (frame.id() != null) event.id(frame.id().toString());
        emitter.send(event);
    }

    private boolean terminal(TrackingFrame frame) {
        if (frame.data() instanceof TrackingSnapshot s)
            return s.status() == OrderStatus.DELIVERED || s.status() == OrderStatus.CANCELLED;
        if (frame.data() instanceof TrackingEvent e && e.type() == com.tomato.tracking.entity.TrackingEventType.ORDER_STATUS_UPDATED) {
            String status = e.payload().path("status").asText();
            return status.equals("DELIVERED") || status.equals("CANCELLED");
        }
        return false;
    }

    @PreDestroy public void shutdown() { workers.shutdownNow(); }
}
