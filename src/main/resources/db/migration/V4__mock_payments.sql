ALTER TABLE orders ADD COLUMN payment_status VARCHAR(20) NOT NULL DEFAULT 'UNPAID'
    CHECK (payment_status IN ('UNPAID','PENDING','PAID','FAILED'));

CREATE TABLE payments (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL UNIQUE REFERENCES orders(id),
    provider_reference VARCHAR(100) NOT NULL UNIQUE,
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING','SUCCEEDED','FAILED')),
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX payments_order_created_idx ON payments(order_id, created_at);

CREATE TABLE payment_webhook_events (
    event_id VARCHAR(200) PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders(id),
    event_type VARCHAR(30) NOT NULL CHECK (event_type IN ('payment.succeeded','payment.failed')),
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    outcome VARCHAR(30) NOT NULL CHECK (outcome IN ('APPLIED','IGNORED_ALREADY_PAID')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX payment_webhook_order_idx ON payment_webhook_events(order_id, created_at);
