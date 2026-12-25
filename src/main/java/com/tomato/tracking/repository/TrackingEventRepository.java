package com.tomato.tracking.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.tracking.entity.TrackingEvent;
import com.tomato.tracking.entity.TrackingEventType;
import com.tomato.tracking.service.RiderGeoStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.Instant;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class TrackingEventRepository {
    public static class UnknownTrackingEventException extends RuntimeException {
        public UnknownTrackingEventException() { super("Tracking event not found for order"); }
    }
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public TrackingEventRepository(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** Appends in the caller's business transaction. Empty means the event was already recorded or unchanged. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<TrackingEvent> append(UUID orderId, TrackingEventType type, String key, Map<String, ?> payload) {
        jdbc.update("insert into tracking_event_heads(order_id) values (?) on conflict do nothing", orderId);
        // This row serializes writers for this order until the enclosing transaction commits.
        jdbc.queryForObject("select last_sequence from tracking_event_heads where order_id=? for update", Long.class, orderId);
        var existing = findByKey(orderId, key);
        if (existing.isPresent()) return existing;
        if (type == TrackingEventType.RIDER_LOCATION_UPDATED) {
            // Recheck after taking the journal lock so a concurrent terminal transition wins.
            Boolean active = jdbc.queryForObject("select exists(select 1 from orders where id=? and assigned_rider_id=? and status in ('READY','PICKED_UP'))",
                    Boolean.class, orderId, UUID.fromString(payload.get("riderId").toString()));
            if (!Boolean.TRUE.equals(active)) return Optional.empty();
            var previous = jdbc.query("select * from tracking_events where order_id=? and event_type='RIDER_LOCATION_UPDATED' order by sequence desc limit 1",
                    this::map, orderId).stream().findFirst();
            if (previous.isPresent()) {
                var p = previous.get().payload();
                double distance = RiderGeoStore.distanceKm(p.path("latitude").asDouble(), p.path("longitude").asDouble(),
                        ((Number) payload.get("latitude")).doubleValue(), ((Number) payload.get("longitude")).doubleValue());
                if (distance < 0.025 && p.path("riderId").asText().equals(payload.get("riderId").toString()))
                    return Optional.empty();
            }
        }
        if (type == TrackingEventType.ETA_UPDATED) {
            Boolean active = jdbc.queryForObject("select exists(select 1 from orders where id=? and status not in ('DELIVERED','CANCELLED'))",
                    Boolean.class, orderId);
            if (!Boolean.TRUE.equals(active)) return Optional.empty();
            var previous = jdbc.query("select * from tracking_events where order_id=? and event_type='ETA_UPDATED' order by sequence desc limit 1",
                    this::map, orderId).stream().findFirst();
            if (previous.isPresent()) {
                Instant oldEta = Instant.parse(previous.get().payload().path("estimatedDeliveryAt").asText());
                Instant newEta = Instant.parse(payload.get("estimatedDeliveryAt").toString());
                if (Duration.between(oldEta, newEta).abs().compareTo(Duration.ofMinutes(2)) < 0)
                    return Optional.empty();
            }
        }
        long sequence = jdbc.queryForObject("update tracking_event_heads set last_sequence=last_sequence+1 where order_id=? returning last_sequence", Long.class, orderId);
        UUID id = UUID.randomUUID();
        String encoded;
        try { encoded = json.writeValueAsString(payload); }
        catch (JsonProcessingException e) { throw new IllegalArgumentException("Invalid tracking payload", e); }
        return Optional.of(jdbc.queryForObject("insert into tracking_events(id,order_id,sequence,event_type,event_key,payload) values (?,?,?,?,?,cast(? as jsonb)) returning *",
                this::map, id, orderId, sequence, type.name(), key, encoded));
    }

    public Optional<TrackingEvent> findById(UUID orderId, UUID eventId) {
        return jdbc.query("select * from tracking_events where order_id=? and id=?", this::map, orderId, eventId).stream().findFirst();
    }

    public Optional<TrackingEvent> latest(UUID orderId) {
        return jdbc.query("select * from tracking_events where order_id=? order by sequence desc limit 1", this::map, orderId)
                .stream().findFirst();
    }

    private Optional<TrackingEvent> findByKey(UUID orderId, String key) {
        return jdbc.query("select * from tracking_events where order_id=? and event_key=?", this::map, orderId, key).stream().findFirst();
    }

    public List<TrackingEvent> after(UUID orderId, UUID eventId, int limit) {
        if (limit < 1 || limit > 1000) throw new IllegalArgumentException("Limit must be between 1 and 1000");
        long sequence = eventId == null ? 0 : findById(orderId, eventId)
                .orElseThrow(UnknownTrackingEventException::new).sequence();
        return jdbc.query("select * from tracking_events where order_id=? and sequence>? order by sequence limit ?",
                this::map, orderId, sequence, limit);
    }

    private TrackingEvent map(ResultSet rs, int row) throws SQLException {
        try {
            JsonNode payload = json.readTree(rs.getString("payload"));
            return new TrackingEvent(rs.getObject("id", UUID.class), rs.getObject("order_id", UUID.class),
                    rs.getLong("sequence"), TrackingEventType.valueOf(rs.getString("event_type")),
                    rs.getObject("occurred_at", OffsetDateTime.class).toInstant(), payload);
        } catch (JsonProcessingException e) { throw new SQLException("Invalid tracking payload", e); }
    }
}
