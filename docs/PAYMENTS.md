# Mock payments

POST `/api/orders/{id}/payment` creates or returns the pending mock payment for an order. No external gateway is involved. Payment amounts are derived from the stored order total in minor units.

POST `/api/payments/webhook` accepts a provider event. The request requires an X-Signature header. Supply a valid signature from the configured provider. Signature validation details require separate security review.

```json
{"id":"evt_example","type":"payment.succeeded","data":{"order_id":"00000000-0000-0000-0000-000000000001","amount":18000}}
```

The example amount is illustrative and must match the order. The service records event IDs, validates amounts and handles success or failure transactionally. Repeated events do not repeat the update. A later failed event cannot undo a paid order. Restaurant acceptance and dispatch require payment.

See [payment flow](../diagrams/payment-flow.mmd).