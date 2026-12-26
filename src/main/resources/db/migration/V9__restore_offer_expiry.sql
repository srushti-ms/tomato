-- Keep existing offers valid while enforcing the 30-second duration for new offers.
LOCK TABLE rider_offers IN ACCESS EXCLUSIVE MODE;
DO $$
DECLARE
    cutoff timestamptz;
BEGIN
    SELECT greatest(clock_timestamp(), max(created_at) + interval '1 microsecond')
      INTO cutoff FROM rider_offers;
    ALTER TABLE rider_offers DROP CONSTRAINT rider_offers_expiry_duration_check;
    EXECUTE format(
        'ALTER TABLE rider_offers ADD CONSTRAINT rider_offers_expiry_duration_check
         CHECK (expires_at = created_at + interval ''30 seconds''
             OR (expires_at = created_at + interval ''15 minutes'' AND created_at < %L::timestamptz))',
        cutoff);
END $$;
