# Order lifecycle

```mermaid
stateDiagram-v2
    [*] --> PLACED
    PLACED --> ACCEPTED: restaurant
    PLACED --> CANCELLED: customer or admin
    ACCEPTED --> READY: restaurant
    ACCEPTED --> CANCELLED: admin
    READY --> PICKED_UP: assigned rider
    READY --> CANCELLED: admin
    PICKED_UP --> DELIVERED: assigned rider
    DELIVERED --> [*]
    CANCELLED --> [*]
```

The state machine permits PLACED to ACCEPTED or CANCELLED, ACCEPTED to READY or CANCELLED, READY to PICKED_UP or CANCELLED, and PICKED_UP to DELIVERED. Actor permissions further restrict those transitions. Customer cancellation is limited to PLACED. Administrators can perform permitted state transitions.

Acceptance requires verified payment. READY orders are enqueued for dispatch when paid. Status changes lock the order and record history in the transaction. Order creation calculates totals from current menu prices and stores item snapshots. An optional Idempotency-Key returns the same order for an identical request and conflicts for a different payload.