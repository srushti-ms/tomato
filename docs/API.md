# HTTP API

Open `/docs` for Swagger UI and `/v3/api-docs` for the generated OpenAPI document. Most responses use `{success,message,data}`. The rider offer listing uses the evaluator's top-level `offers` object. Tracking is an SSE stream.

| Method | Path | Purpose |
|---|---|---|
| POST | /api/auth/register | Register a user |
| POST | /api/auth/login | Obtain a session token |
| GET | /api/auth/me | Current user |
| POST, GET | /api/restaurant/menu-items | Create or list a restaurant's items |
| PUT, DELETE | /api/restaurant/menu-items/{id} | Update or deactivate an item |
| GET | /api/restaurants/{id}/menu | Read an active restaurant menu |
| PATCH | /api/restaurants/{id}/active | Change restaurant activation |
| PATCH | /api/restaurants/me/location | Update pickup coordinates |
| POST, GET | /api/orders | Place an order or list paginated history |
| GET | /api/orders/{id} | Retrieve an order |
| POST | /api/orders/{id}/status | Request a state transition |
| POST | /api/orders/{id}/payment | Initiate a mock payment |
| POST | /api/payments/webhook | Receive a payment event |
| GET | /api/riders/me | Rider profile and capacity |
| PATCH | /api/riders/me/availability | Set availability |
| POST, GET | /api/riders/{id}/location | Update or read rider coordinates |
| GET | /api/riders/{id}/offers | List pending offers |
| POST | /api/riders/{id}/offers/{offerId}/accept | Accept an offer |
| POST | /api/riders/{id}/offers/{offerId}/reject | Reject an offer |
| GET | /api/orders/{id}/track | Stream tracking events |
| POST | /api/support/ask or /api/support/chat | Ask a support question |

Authenticated requests use the existing Bearer token. IDs in restaurant and rider paths refer to profile IDs unless the operation explicitly uses a user ID. The webhook requires its provider signature header.

## Order example

```json
{"restaurantId":"00000000-0000-0000-0000-000000000001","items":[{"menuItemId":"00000000-0000-0000-0000-000000000002","quantity":2}]}
```

Send `Idempotency-Key` for safe order retries. The order response contains id, status, total, items and paymentStatus. A status request is `{"status":"ACCEPTED"}`.

## Offer listing

```json
{"offers":[{"offer_id":"00000000-0000-0000-0000-000000000003","order_id":"00000000-0000-0000-0000-000000000004"}]}
```

Errors use the standard error envelope for controller errors. Validation returns 400, missing resources 404, conflicting state 409 and unsupported media 415. See the generated specification for request and response schemas. Per-operation authorization documentation still needs independent verification.