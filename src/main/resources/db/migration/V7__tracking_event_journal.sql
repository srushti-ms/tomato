CREATE TABLE tracking_event_heads (
    order_id UUID PRIMARY KEY REFERENCES orders(id),
    last_sequence BIGINT NOT NULL DEFAULT 0 CHECK (last_sequence >= 0)
);

CREATE TABLE tracking_events (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES tracking_event_heads(order_id),
    sequence BIGINT NOT NULL CHECK (sequence > 0),
    event_type VARCHAR(40) NOT NULL CHECK (event_type IN (
        'ORDER_STATUS_UPDATED', 'RIDER_ASSIGNED', 'RIDER_LOCATION_UPDATED', 'ETA_UPDATED')),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    event_key VARCHAR(160) NOT NULL,
    payload JSONB NOT NULL CHECK (jsonb_typeof(payload) = 'object'),
    UNIQUE (order_id, sequence),
    UNIQUE (order_id, event_key)
);
