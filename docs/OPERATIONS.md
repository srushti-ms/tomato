# Operations

## Dispatch

Inspect dispatch_jobs state, next_attempt_at and retry_count together with rider_offers. WAITING can mean no eligible rider. QUEUED jobs are republished after their due time. OFFERED jobs expire when the worker processes the due time. Check worker logs for publication and stream processing failures.

## Location

Clients should ping every five seconds. The server marks riders offline after 60 seconds without a location, subject to the stale-check schedule. GEO results are filtered against database availability and freshness. A missing location or failed Redis update can delay dispatch.

## Database and Redis

Check the health endpoint and application startup logs for connectivity or Flyway validation failures. Redis stream messages may be pending after worker failure. The worker claims sufficiently idle messages. PostgreSQL jobs remain the durable recovery record.

## Payments and AI

Check payment status and the stored webhook event outcome when a payment does not advance. Provider errors may return 429, 502, 503 or 504. Check provider availability and configured model without logging request content.

## Tracking

A client can reconnect using its last event ID. Unknown cursors receive a snapshot. Terminal states end the stream cleanly: the terminal event is delivered before the emitter completes and the chunked response closes normally. Refer to [tracking](TRACKING.md) for journal and resume details.

## Request hardening

Anonymous POST endpoints carry explicit body-size caps and Redis-backed rate limits. Oversized bodies return 413 and throttled requests return 429, both in the standard error envelope; a 429 also carries a Retry-After header. Registration and evaluator actor creation fail closed (503 envelope) while Redis is unavailable; login and the payment webhook fail open during such an outage. Thresholds are configurable through `HTTP_BODY_LIMIT_*`, `RATE_LIMIT_*` and `RATE_LIMIT_WINDOW_MS`; the counter window defaults to sixty seconds and is shared across all application instances because the counter lives in Redis.
