# Tomato Live end-to-end testing guide

This guide walks through a restaurant, customer, payment, rider and tracking journey using the HTTP API. Start with the manual account flow, or use the optional evaluator setup if your deployment enables it. All examples are templates. Replace placeholder IDs, tokens, email addresses and timestamps with values from your own test run.

## 1. Before starting

- Base URL supplied for production: [https://tomato-live-backend-yiib.onrender.com](https://tomato-live-backend-yiib.onrender.com)
- Swagger UI: [https://tomato-live-backend-yiib.onrender.com/docs](https://tomato-live-backend-yiib.onrender.com/docs)
- Health: `GET /actuator/health`
- OpenAPI JSON: `GET /v3/api-docs`

These URLs are the deployment addresses supplied for testing. This guide has not verified their current availability. Use a test deployment or obtain permission before creating accounts, orders or payments on a shared deployment. There is no general cleanup endpoint for the complete journey.

Open Swagger UI in a browser. Expand an operation, select **Try it out**, enter path and query parameters and the JSON body, then select **Execute**. Read the HTTP status and response body. Save the values listed in each step before moving on.

For authenticated calls, use **Authorize** in Swagger and enter the token returned by login or the evaluator. Switch the authorized account when a step changes roles. Keep separate tabs or a private local record of each account's token. Never put real tokens in screenshots or shared reports. If the UI does not retain authorization, re-enter it before executing the next operation.

First execute `GET /actuator/health`. A healthy response normally contains `{"status":"UP"}`. A non-200 response or unavailable deployment blocks the journey. Record the time and status for the operator. Health alone does not prove an order can be completed.

## 2. Prepare accounts

### Option A — Register and log in

Use distinct email addresses for this run. Replace the password placeholders with a strong password accepted by the application. Registration creates the associated profile for restaurant and rider accounts.

**Customer** — `POST /api/auth/register`

```json
{"email":"customer.<RUN>@example.com","password":"<strong-password>","role":"CUSTOMER"}
```

Expect HTTP 201 and a success envelope. Save `data.id` as **CUSTOMER_USER_ID**. Registration returns user details. Obtain the token by logging in:

```json
{"email":"customer.<RUN>@example.com","password":"<strong-password>"}
```

Send this to `POST /api/auth/login`. Expect HTTP 200 with a structure like:

```json
{"success":true,"message":"Request successful","data":{"token":"<customer-token>","user":{"id":"<customer-user-id>","email":"customer.<RUN>@example.com","role":"CUSTOMER","restaurantId":null}}}
```

The actual user object can also contain address and coordinate fields. Save **CUSTOMER_TOKEN** and the user ID.

**Restaurant** — `POST /api/auth/register`

```json
{"email":"restaurant.<RUN>@example.com","password":"<strong-password>","role":"RESTAURANT","address":"Bangalore, Karnataka","latitude":12.9716,"longitude":77.5946,"restaurantName":"Test Kitchen","description":"E2E test restaurant"}
```

Expect 201. Save `data.id` as **RESTAURANT_USER_ID** and `data.restaurantId` as **RESTAURANT_ID**. These are different IDs. Log in with the same email and password using `POST /api/auth/login`. Save `data.token` as **RESTAURANT_TOKEN**. If needed, `GET /api/auth/me` with that account returns its user details and restaurant ID.

**Rider** — `POST /api/auth/register`

```json
{"email":"rider.<RUN>@example.com","password":"<strong-password>","role":"RIDER"}
```

Expect 201. Log in with the rider email and password. Save **RIDER_TOKEN** and **RIDER_USER_ID** from the login response. With the rider account call `GET /api/riders/me`. Save `data.id` as **RIDER_ID**. The response also contains availability, capacity, activeOrders and lastLocationAt. Use the profile ID for rider paths.

### Option B — Evaluator actors, when enabled

The evaluator endpoint may be disabled on the deployment. Confirm availability with the operator before calling it. It creates persistent test accounts. For a small run use `POST /api/eval/actors`:

```json
{"riders":1,"restaurants":1,"customers":1,"near":{"lat":12.9716,"lng":77.5946},"rider_capacity":2}
```

The HTTP response uses the standard envelope:

```json
{"success":true,"message":"Request successful","data":{"riders":[{"id":"<rider-user-id>","token":"<rider-token>","capacity":2}],"restaurants":[{"id":"<restaurant-user-id>","token":"<restaurant-token>"}],"customers":[{"id":"<customer-user-id>","token":"<customer-token>"}]}}
```

Save each token and user ID. Use the restaurant token with `GET /api/auth/me` to obtain **RESTAURANT_ID** from `data.restaurantId`. Use the rider token with `GET /api/riders/me` to obtain **RIDER_ID** from `data.id`. The actor IDs returned by the evaluator are user IDs. Do not substitute them for profile IDs in menu, location or offer calls.

The endpoint accepts 0–500 riders, 0–50 restaurants, 0–2000 customers, capacity 1–10 and valid latitude/longitude. At least one count must be positive. A disabled endpoint returns 404. If unavailable, use Option A. Avoid repeatedly creating large batches on a shared environment.

## 3. Prepare the restaurant menu

With **RESTAURANT_TOKEN**, confirm the pickup location:

```text
PATCH /api/restaurants/me/location
```

```json
{"latitude":12.9716,"longitude":77.5946}
```

Expect 200 with the coordinates in `data`. The rider needs to be within the configured dispatch radius of this pickup point.

With the same restaurant account call `POST /api/restaurant/menu-items`:

```json
{"name":"Test Dosa","description":"E2E test item","price":5.00,"imageUrl":null,"available":true,"category":"Breakfast"}
```

Expect 200 with `data.id`, `data.restaurantId`, `data.price` and `data.available`. Save **MENU_ITEM_ID** from `data.id` and confirm the restaurant ID matches **RESTAURANT_ID**.

Call `GET /api/restaurant/menu-items` as the restaurant to confirm the item. With **CUSTOMER_TOKEN**, call `GET /api/restaurants/{id}/menu` using **RESTAURANT_ID**. Expect the available item in `data`.

Optional checks with the restaurant account

- `PUT /api/restaurant/menu-items/{id}` replaces the item. Use the same body with a changed name or price.
- `DELETE /api/restaurant/menu-items/{id}` deactivates it. Do this after the order test, or create a separate item. A deactivated item should disappear from the customer menu.

An administrator can use `PATCH /api/restaurants/{id}/active?active=true` to activate a restaurant. Use an existing administrator account supplied by the operator if this check is needed.

## 4. Make the rider available

With **RIDER_TOKEN**, call `GET /api/riders/me` and confirm **RIDER_ID**, capacity and availability. If needed call `PATCH /api/riders/me/availability`:

```json
{"available":true}
```

Then call `POST /api/riders/{id}/location` with **RIDER_ID**:

```json
{"latitude":12.9720,"longitude":77.5946}
```

Expect 200 and `data.riderId`, `latitude`, `longitude` and `updatedAt`. Save no new ID. Keep the rider online and send a location update about every five seconds during dispatch. Riders with no location update for 60 seconds become stale, subject to the server's scheduled check. A stale or unavailable rider will not be selected.

Optional: `GET /api/riders/{id}/location` with the rider account returns the latest location.

## 5. Place an order

With **CUSTOMER_TOKEN**, call `POST /api/orders`. Replace the placeholders with the saved profile and menu IDs. Add an `Idempotency-Key` header such as `e2e-<RUN>-order-1`.

```json
{"restaurantId":"<RESTAURANT_ID>","items":[{"menuItemId":"<MENU_ITEM_ID>","quantity":2}]}
```

Expect 200 with `data.id`, `data.status="PLACED"`, `data.total`, `data.items` and `data.paymentStatus`. For a 5.00 item and quantity 2 the total is 10.00. The initial payment state is UNPAID. Save **ORDER_ID** and the actual **TOTAL**.

Repeat the identical request with the same key. Expect the same order ID. Reusing that key with a different quantity should return a conflict. A new key creates a separate order, so use it only if you intend to create one.

Call `GET /api/orders/{id}` with **ORDER_ID** as the customer. `GET /api/orders?page=0&size=20` lists the customer's orders. Confirm the total and item snapshot match.

## 6. Initiate and complete the mock payment

With **CUSTOMER_TOKEN**, call `POST /api/orders/{id}/payment` using **ORDER_ID**. No JSON body is needed. Expect 200 with `data.id`, `data.orderId`, `data.reference`, `data.status` and `data.amount`. Save **PAYMENT_ID**, **PAYMENT_REFERENCE** and **AMOUNT_MINOR**. The payment amount is in minor units. A total of 10.00 corresponds to 1000.

The payment is pending until a valid provider event is received. The webhook is `POST /api/payments/webhook` and requires a provider-supplied `X-Signature` header and the exact signed body. Ask the operator for a signed test event for this order and amount. Do not invent a signature or use a sample header. Without a provider event, this step is blocked and restaurant acceptance cannot proceed.

Example body for a total of 10.00

```json
{"id":"evt_<RUN>","type":"payment.succeeded","data":{"order_id":"<ORDER_ID>","amount":1000}}
```

Use the actual event ID, order ID, amount and signed body supplied by the operator. Send it with Content-Type application/json and the supplied header. If the provider gives a request file, send its exact body bytes with your HTTP client; reformatting JSON can invalidate the signature. Swagger may reformat the body, so use the operator's provided request when necessary.

Expect 200 with `data.eventId`, `data.orderId`, `data.paymentStatus="PAID"` and `data.duplicate`. Save the event ID. Repeat the same signed event only while it is valid to check that the response reports a duplicate. Then retrieve the order with the customer account and confirm PAID. A failed event uses `payment.failed` and does not make the order eligible for acceptance.

## 7. Restaurant accepts and prepares the order

With **RESTAURANT_TOKEN**, call `POST /api/orders/{id}/status` using **ORDER_ID**:

```json
{"status":"ACCEPTED"}
```

Expect 200 and `data.status="ACCEPTED"`. If payment is not confirmed, acceptance is rejected. Next call the same endpoint:

```json
{"status":"READY"}
```

Expect 200 with READY. This queues dispatch asynchronously. The HTTP response does not assign a rider. Keep the rider's location fresh and proceed immediately to the next step.

## 8. Receive and accept the rider offer

With **RIDER_TOKEN**, call `GET /api/riders/{id}/offers` using **RIDER_ID**. No body is needed.

A pending offer appears in this shape

```json
{"offers":[{"offer_id":"<OFFER_ID>","order_id":"<ORDER_ID>"}]}
```

Save **OFFER_ID** for the matching order. The listing can initially be empty while the worker processes the job. Poll briefly. Each new offer lasts 30 seconds. If it expires, the worker may offer the order to the next eligible rider. Previously attempted riders are not offered that order again.

Call `POST /api/riders/{id}/offers/{offerId}/accept` with **RIDER_ID** and **OFFER_ID**. No body is needed. Expect 200 with `data.id`, `data.orderId`, `data.riderId` and `data.status="ACCEPTED"`. Save the assignment result. A late offer or an unavailable or full rider can produce a conflict. Check the current order and offer state before retrying.

To test rejection, use `POST /api/riders/{id}/offers/{offerId}/reject` on a separate pending offer. A second eligible rider can receive the next offer. If no eligible rider exists, dispatch retries later.

For an interactive test, prepare Swagger tabs before marking READY. Use two rider accounts if you want to test reassignment.

## 9. Pick up and track

With **RIDER_TOKEN**, call `POST /api/orders/{id}/status` with **ORDER_ID**:

```json
{"status":"PICKED_UP"}
```

Expect 200 and PICKED_UP. Optionally send another rider location update using `POST /api/riders/{id}/location` and **RIDER_ID**.

With **CUSTOMER_TOKEN**, call `GET /api/orders/{id}/track` using **ORDER_ID**. No JSON body is needed. The response content type is `text/event-stream`. It may remain open, so Swagger is not always convenient for viewing the stream. A streaming HTTP client can display frames as they arrive.

Example using a local shell with placeholders

```sh
curl -N -H 'Accept: text/event-stream' -H 'Authorization: Bearer <CUSTOMER_TOKEN>' 'https://tomato-live-backend-yiib.onrender.com/api/orders/<ORDER_ID>/track'
```

Expect an initial TRACKING_SNAPSHOT and subsequent committed events. A frame can include `id`, `event` and `data`. Heartbeats are comments. Save the most recent event ID if testing reconnection.

To resume, reconnect with `Last-Event-ID: <EVENT_ID>` and the same customer token. Events after that cursor are replayed for the order. An invalid or unknown cursor falls back to a snapshot. The connection has a five-minute timeout. Missing rider location or ETA can be absent from the snapshot.

## 10. Deliver and verify the final order

While tracking is open, call `POST /api/orders/{id}/status` with **RIDER_TOKEN** and **ORDER_ID**:

```json
{"status":"DELIVERED"}
```

Expect 200 with DELIVERED. The stream should receive the terminal status event. The known terminal-stream regression can produce an incomplete HTTP response after the event. Record that separately from the persisted order state.

With **CUSTOMER_TOKEN**, call `GET /api/orders/{id}` again. Confirm DELIVERED, PAID, the original item prices and the status history. The completed order should appear in the paginated history.

## 11. Customer support

With **CUSTOMER_TOKEN**, call `POST /api/support/ask` or `POST /api/support/chat`:

```json
{"message":"What is my order status?","orderId":"<ORDER_ID>"}
```

Expect 200 with `data.answer` and `data.orderId`. Compare the answer with the stored order. The provider may return an error if AI is unavailable or not configured.

For the latest order, omit the ID:

```json
{"message":"What was my previous order?"}
```

For a waiting order, try

```json
{"message":"Why is it late?","orderId":"<ORDER_ID>"}
```

The response should use available order evidence. A waiting stage does not prove a specific cause of delay. Do not expect a fabricated rider location or ETA.

## 12. Additional functional checks

Use a fresh order when a check would change the main journey.

| Check | Request | Expected result |
|---|---|---|
| Invalid quantity | Place an order with quantity 0 | 400 |
| Missing item | Place an order with a nonexistent menu item ID | 400 |
| Unpaid acceptance | Restaurant requests ACCEPTED on a new unpaid order | 409 |
| Customer cancellation | Customer requests CANCELLED while PLACED | 200, CANCELLED |
| Invalid transition | Rider requests DELIVERED before PICKED_UP on an assigned order | Rejected |
| Repeated payment event | Repeat the same valid provider event | Duplicate response without another state update |
| Offer rejection | Rider rejects a pending offer on a separate order | Offer rejected; another eligible rider may be offered it |

To cancel, call `POST /api/orders/{id}/status` with `{"status":"CANCELLED"}` as the customer while the order is PLACED. Customer cancellation is limited to that state. Terminal orders cannot be moved to another state.

## 13. Troubleshooting and report

- **400** — Check JSON, UUID placeholders, required fields, coordinate range and quantity.
- **401** — Confirm the intended account is selected in Swagger and its token is current. Log in again if needed.
- **403 or 404** — Confirm the account, profile ID and order ID belong to the intended test journey. Some inaccessible resources are reported as not found.
- **409** — Check the current order, payment or offer state. An expired offer cannot be accepted.
- **415** — Use Content-Type application/json for JSON requests.
- **429** — Wait for the limit window before retrying.
- **503** — A dependency or AI provider may be unavailable. Record the response and time.
- **No rider offer** — Check READY and PAID, pickup coordinates, rider availability, recent location, capacity and the dispatch worker. The worker retries when no rider qualifies.
- **Webhook blocked** — Obtain an operator-supplied signed test event for the exact order and amount. The payment endpoint alone does not mark the order paid.

Record the deployment URL, test time, non-secret IDs, status codes, final order status and any failed steps. Avoid including tokens, passwords or full customer details in the report. A complete successful run shows PLACED → ACCEPTED → READY → PICKED_UP → DELIVERED, with PAID before acceptance and an accepted rider offer.

This guide describes the code's API contracts. Production availability, enabled features and live provider configuration depend on the deployment.

## Response reference

These are illustrative responses. IDs, timestamps and values vary. The standard success envelope has `success`, `message` and `data`. The offer listing and SSE stream have the separate formats shown above.

### Rider profile — GET /api/riders/me

```json
{"success":true,"message":"Request successful","data":{"id":"<RIDER_ID>","available":true,"capacity":2,"activeOrders":0,"lastLocationAt":"2026-01-01T12:00:00Z"}}
```

### Order — GET /api/orders/{id}

```json
{"success":true,"message":"Request successful","data":{"id":"<ORDER_ID>","customerId":"<CUSTOMER_USER_ID>","restaurantId":"<RESTAURANT_ID>","status":"PLACED","total":10.00,"items":[{"menuItemId":"<MENU_ITEM_ID>","name":"Test Dosa","unitPrice":5.00,"quantity":2}],"history":[],"createdAt":"2026-01-01T12:00:00Z","paymentStatus":"UNPAID"}}
```

The history array contains actual status-history entries when present. Each entry has previousStatus, status, actorId, actorRole and timestamp. After payment and delivery, expect status DELIVERED and paymentStatus PAID.

### Payment — POST /api/orders/{id}/payment

```json
{"success":true,"message":"Request successful","data":{"id":"<PAYMENT_ID>","orderId":"<ORDER_ID>","reference":"<PAYMENT_REFERENCE>","status":"PENDING","amount":1000}}
```

The successful webhook response has eventId, orderId, paymentStatus and duplicate in data. Save the event ID if checking repeated delivery.

### Offer acceptance — POST /api/riders/{id}/offers/{offerId}/accept

```json
{"success":true,"message":"Request successful","data":{"id":"<OFFER_ID>","orderId":"<ORDER_ID>","riderId":"<RIDER_ID>","status":"ACCEPTED","createdAt":"2026-01-01T12:00:00Z","expiresAt":"2026-01-01T12:00:30Z"}}
```

### Tracking snapshot

The data in a TRACKING_SNAPSHOT contains orderId, status, restaurant, rider, riderLocation and estimatedDeliveryAt. Rider and ETA fields may be null. Journal events contain id, orderId, sequence, type, timestamp and payload.

### Support

```json
{"success":true,"message":"Request successful","data":{"answer":"Your order has been delivered successfully.","orderId":"<ORDER_ID>"}}
```

Answer wording depends on the selected facts and provider response. A provider error is not a successful support answer.

### Error envelope

```json
{"success":false,"message":"<error message>","timestamp":"2026-01-01T12:00:00Z","path":"/api/orders"}
```

Validation responses may include validationErrors with field and message entries.
