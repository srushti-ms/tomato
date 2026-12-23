CREATE TABLE dispatch_jobs (
    order_id UUID PRIMARY KEY REFERENCES orders(id),
    state VARCHAR(20) NOT NULL CHECK (state IN ('WAITING','QUEUED','OFFERED','ASSIGNED','CANCELLED')),
    next_attempt_at TIMESTAMPTZ NOT NULL,
    retry_count INTEGER NOT NULL DEFAULT 0 CHECK (retry_count >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX dispatch_jobs_due_idx ON dispatch_jobs(next_attempt_at) WHERE state IN ('WAITING','QUEUED','OFFERED');

CREATE TABLE rider_offers (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders(id),
    rider_id UUID NOT NULL REFERENCES rider_profiles(id),
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING','ACCEPTED','REJECTED','EXPIRED','CANCELLED')),
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    responded_at TIMESTAMPTZ,
    CHECK (expires_at = created_at + INTERVAL '30 seconds'),
    UNIQUE(order_id, rider_id)
);
CREATE UNIQUE INDEX rider_offers_one_pending_idx ON rider_offers(order_id) WHERE status='PENDING';
CREATE UNIQUE INDEX rider_offers_one_accepted_idx ON rider_offers(order_id) WHERE status='ACCEPTED';
CREATE INDEX rider_offers_rider_created_idx ON rider_offers(rider_id, created_at DESC);

INSERT INTO dispatch_jobs(order_id,state,next_attempt_at)
SELECT id,'WAITING',CURRENT_TIMESTAMP FROM orders
WHERE status='READY' AND payment_status='PAID' AND assigned_rider_id IS NULL;

-- Assignments are final for this workflow and require a paid, ready order.
CREATE FUNCTION enforce_dispatch_assignment() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'UPDATE' THEN
        IF OLD.assigned_rider_id IS NOT NULL AND OLD.assigned_rider_id IS DISTINCT FROM NEW.assigned_rider_id THEN
            RAISE EXCEPTION 'Rider assignment cannot be changed' USING ERRCODE='23514';
        END IF;
        IF OLD.assigned_rider_id IS NOT DISTINCT FROM NEW.assigned_rider_id THEN
            RETURN NEW;
        END IF;
    END IF;
    IF NEW.assigned_rider_id IS NOT NULL AND (NEW.status <> 'READY' OR NEW.payment_status <> 'PAID') THEN
        RAISE EXCEPTION 'Order is not eligible for assignment' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER orders_dispatch_assignment BEFORE INSERT OR UPDATE OF assigned_rider_id ON orders
    FOR EACH ROW EXECUTE FUNCTION enforce_dispatch_assignment();
