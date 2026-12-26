# Tracking

GET `/api/orders/{id}/track` returns `text/event-stream` for an authorized order. Use a fetch-based client with the existing Bearer token. Native EventSource cannot set that header.

A new connection receives TRACKING_SNAPSHOT. A Last-Event-ID UUID resumes after a journal event belonging to that order. An unknown or invalid cursor falls back to a snapshot. Events have per-order sequence numbers and UUID IDs. The stream polls committed PostgreSQL events, so each application instance can read the same journal.

Event types include ORDER_STATUS_UPDATED, RIDER_ASSIGNED, RIDER_LOCATION_UPDATED and ETA_UPDATED. The stream sends heartbeat comments every 15 seconds and has a five-minute timeout. Clients should retain the last event ID and reconnect after interruption. Location and ETA can be absent. ETA uses straight-line distance, configured speed and time allowances.

Example frame

```text
id: 00000000-0000-0000-0000-000000000001
event: ORDER_STATUS_UPDATED
data: {"status":"READY"}

: heartbeat
```

The DELIVERED and CANCELLED termination regressions currently fail over HTTP/1.1. The terminal event can be received before the connection ends incompletely. Both tests remain active. The issue is unresolved and requires separate work before relying on graceful termination. See the [tracking diagram](../diagrams/tracking-flow.mmd).