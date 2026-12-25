-- Preserve offers created under V6 while enforcing 15 minutes for new offers.
LOCK TABLE rider_offers IN ACCESS EXCLUSIVE MODE;

DO $$
DECLARE
    old_name text;
    old_definition text;
    matches integer;
    cutoff timestamptz;
BEGIN
    PERFORM set_config('IntervalStyle', 'postgres', true);
    SELECT count(*), min(c.conname), min(pg_get_constraintdef(c.oid))
      INTO matches, old_name, old_definition
      FROM pg_constraint c
     WHERE c.conrelid = 'rider_offers'::regclass
       AND c.contype = 'c'
       AND pg_get_expr(c.conbin, c.conrelid) =
           '(expires_at = (created_at + ''00:00:30''::interval))';

    IF matches <> 1 THEN
        RAISE EXCEPTION 'Expected exactly one 30-second rider offer constraint, found %', matches;
    END IF;
    RAISE NOTICE 'Replacing rider_offers constraint %: %', old_name, old_definition;

    -- Existing offers may still need status updates after this migration.
    SELECT greatest(clock_timestamp(), max(created_at) + interval '1 microsecond')
      INTO cutoff FROM rider_offers;
    EXECUTE format('ALTER TABLE rider_offers DROP CONSTRAINT %I', old_name);
    EXECUTE format(
        'ALTER TABLE rider_offers ADD CONSTRAINT rider_offers_expiry_duration_check
         CHECK (expires_at = created_at + interval ''15 minutes''
             OR (expires_at = created_at + interval ''30 seconds'' AND created_at < %L::timestamptz))',
        cutoff);
END $$;
