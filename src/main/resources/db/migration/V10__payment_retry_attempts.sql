-- Allow multiple recorded payment attempts per order so a failed attempt can be retried
-- while its history is preserved. A partial unique index keeps exactly one active
-- (PENDING) attempt per order, mirroring the single-pending-offer pattern used elsewhere.
ALTER TABLE payments DROP CONSTRAINT payments_order_id_key;
CREATE UNIQUE INDEX payments_one_pending_idx ON payments(order_id) WHERE status='PENDING';
