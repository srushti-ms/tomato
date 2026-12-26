# Dispatch

An order becomes eligible when it is READY, paid and unassigned. The order transition inserts a PostgreSQL dispatch job. It does not select a rider in the HTTP request.

## Processing

1. The publisher locks due WAITING or QUEUED jobs with SKIP LOCKED and publishes order IDs to the Redis stream.
2. A consumer group reads messages. Processing locks the order and job, checks eligibility and queries nearby GEO candidates within the configured radius.
3. PostgreSQL filters availability, location freshness and capacity. Previously attempted riders are excluded. Distance is calculated from the restaurant pickup coordinates.
4. The nearest eligible rider receives a persisted offer. New offers expire 30 seconds after creation. If no rider qualifies, the job becomes WAITING with bounded backoff.
5. Accepting locks the order, job and rider, checks expiry and capacity, and commits assignment and offer status together. Rejection or expiration returns the job to the queue for another rider.

The database has unique pending and accepted offer indexes per order and a capacity trigger on assignments. These mechanisms coordinate multiple workers. A Java monitor alone cannot coordinate separate processes.

## Recovery

The consumer acknowledges after processing. Failures remain pending and idle messages can be claimed after 30 seconds. QUEUED jobs are republished after 30 seconds if not processed. Redis loss can delay dispatch; PostgreSQL retains the job. A failed GEO lookup causes processing to fail and the message to remain pending. Retry requires a working Redis connection and a running worker.

The scheduler also expires offers. Historical fifteen-minute offers retain their original expiry. See [dispatch flow](../diagrams/dispatch-flow.mmd) and [offer flow](../diagrams/offer-flow.mmd).