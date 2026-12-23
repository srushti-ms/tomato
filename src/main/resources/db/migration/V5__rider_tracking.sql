ALTER TABLE rider_profiles ADD COLUMN last_location_at TIMESTAMPTZ;
ALTER TABLE rider_profiles ADD COLUMN online_since TIMESTAMPTZ;
ALTER TABLE orders ADD COLUMN assigned_rider_id UUID REFERENCES rider_profiles(id);
CREATE INDEX orders_active_rider_idx ON orders(assigned_rider_id)
    WHERE status IN ('PLACED','ACCEPTED','READY','PICKED_UP');
CREATE INDEX rider_profiles_online_location_idx ON rider_profiles(last_location_at, online_since) WHERE available;

-- Serialize future assignments and availability/capacity changes on the rider row.
CREATE FUNCTION enforce_rider_capacity() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE rider_capacity integer; rider_available boolean; active_count bigint;
BEGIN
    IF NEW.assigned_rider_id IS NULL OR NEW.status NOT IN ('PLACED','ACCEPTED','READY','PICKED_UP') THEN
        RETURN NEW;
    END IF;
    IF TG_OP = 'UPDATE' THEN
        IF OLD.assigned_rider_id IS NOT DISTINCT FROM NEW.assigned_rider_id
           AND OLD.status IN ('PLACED','ACCEPTED','READY','PICKED_UP') THEN
            RETURN NEW;
        END IF;
    END IF;
    SELECT capacity, available INTO rider_capacity, rider_available
        FROM rider_profiles WHERE id=NEW.assigned_rider_id FOR UPDATE;
    IF NOT FOUND OR NOT rider_available THEN
        RAISE EXCEPTION 'Rider unavailable' USING ERRCODE='23514';
    END IF;
    SELECT count(*) INTO active_count FROM orders
        WHERE assigned_rider_id=NEW.assigned_rider_id AND id <> NEW.id
          AND status IN ('PLACED','ACCEPTED','READY','PICKED_UP');
    IF active_count >= rider_capacity THEN
        RAISE EXCEPTION 'Rider capacity exceeded' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER orders_rider_capacity BEFORE INSERT OR UPDATE OF assigned_rider_id, status ON orders
    FOR EACH ROW EXECUTE FUNCTION enforce_rider_capacity();

CREATE FUNCTION enforce_rider_capacity_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.capacity < OLD.capacity AND (SELECT count(*) FROM orders
        WHERE assigned_rider_id=NEW.id AND status IN ('PLACED','ACCEPTED','READY','PICKED_UP')) > NEW.capacity THEN
        RAISE EXCEPTION 'Capacity below active order count' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER rider_capacity_change BEFORE UPDATE OF capacity ON rider_profiles
    FOR EACH ROW EXECUTE FUNCTION enforce_rider_capacity_change();
