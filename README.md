# Tomato backend

Java 21 and Maven are required. Development connects to Neon PostgreSQL and Upstash Redis over the internet. The application needs no local database installation or Docker.

## Obtain credentials

1. In the [Neon console](https://console.neon.tech/), select a development project, branch and database. Open **Connect** and copy the direct connection details. Use a role with permission to create the application tables and PostGIS extension. See [Neon connection guidance](https://neon.com/docs/connect/connect-from-any-app).
2. Convert the Neon connection string to a JDBC URL with the host, port if supplied, and database name. Put the username and password in separate variables. Use TLS with certificate and hostname verification. For example, `jdbc:postgresql://HOST/DATABASE?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory` uses the JVM trust store. See [pgJDBC SSL configuration](https://jdbc.postgresql.org/documentation/use/#connection-parameters).
3. In the [Upstash console](https://console.upstash.com/), select a development Redis database and open **Connect ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã‚Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ TCP**. Copy the TLS connection URL beginning with `rediss://`. Use the TCP credentials and endpoint. URL-encode special characters in the username or password if needed. See [Upstash client guidance](https://upstash.com/docs/redis/howto/connect-client).

Use a separate development branch/database and Redis instance when possible. Keep credentials out of source control and logs.

## Configure and run

Copy `.env.example` to `.env` and replace every placeholder. Set `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`, `REDIS_URL` and `JWT_SECRET`. Generate a random JWT secret of at least 32 bytes. For example, in PowerShell use `[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))`.

Optionally set both `ADMIN_EMAIL` and `ADMIN_PASSWORD` to seed an admin. Existing accounts are never overwritten. An existing non-admin with that email causes startup to fail. `JWT_EXPIRATION` defaults to `1h`.

Spring Boot does not automatically load `.env`. Export the file into the Maven process environment using PowerShell from the project directory.

```powershell
Get-Content .env | Where-Object { $_ -match '^[A-Za-z_][A-Za-z0-9_]*=' } | ForEach-Object {
    $key, $value = $_ -split '=', 2
    [Environment]::SetEnvironmentVariable($key, $value, 'Process')
}
mvn spring-boot:run
```

The loader expects unquoted, single-line values. You can also set environment variables directly in your shell or IDE. Never commit `.env`.

Open `http://localhost:8080/docs` for Swagger. Check `http://localhost:8080/actuator/health` for overall health. The configured PostgreSQL and Redis health indicators contribute to this status. For individual checks, log in and send the JWT as a Bearer token to `/actuator/health/db` and `/actuator/health/redis`.

## PostGIS and migrations

Flyway runs the existing versioned migrations at application startup. V1 enables PostGIS with `CREATE EXTENSION IF NOT EXISTS postgis`. V2 creates the user tables. Startup also checks that PostGIS is available and enabled. Neon documents [PostGIS support](https://neon.com/docs/extensions/postgis).

Before starting against an existing database, inspect the target branch, review pending SQL and take a backup or create a Neon branch for verification. Flyway validates migration checksums, keeps baseline-on-migrate disabled and disables clean. Hibernate validates the schema. No reset or clean command is part of this workflow. If an existing schema lacks Flyway history, stop and reconcile it with the migrations before proceeding.

In the Neon SQL Editor, check extension availability and installation with these read-only queries.

```sql
SELECT name, default_version, installed_version
FROM pg_available_extensions WHERE name = 'postgis';
SELECT extname, extversion FROM pg_extension WHERE extname = 'postgis';
```

If the extension is available but not enabled, V1 enables it on a fresh migration. If V1 has already been applied, investigate the discrepancy before using the SQL Editor to run `CREATE EXTENSION IF NOT EXISTS postgis;` with an authorized role. Restarting does not rerun an applied migration.

Check migration status with a read-only query after startup.

```sql
SELECT installed_rank, version, description, success
FROM flyway_schema_history ORDER BY installed_rank;
```

Use `mvn spring-boot:run` to apply pending migrations after review. Avoid Flyway clean, automatic baselining or editing applied migrations.

## Tests

`mvn clean test` runs unit and web security tests without external services. `mvn compile` compiles the application.

`mvn -Pintegration verify` additionally runs `TomatoInfrastructureIT` using isolated PostGIS and Redis Testcontainers. Docker must be running for this profile. The integration suite fails if containers cannot start. It does not use Neon or Upstash credentials. Run it in CI or on a Docker-capable machine to verify database mappings, migrations, authentication and seeding.

## Authentication

Use `POST /api/auth/register` with JSON such as

```json
{
  "email": "customer@example.com",
  "password": "SecurePass123!",
  "role": "CUSTOMER",
  "address": "Bengaluru",
  "latitude": 12.9716,
  "longitude": 77.5946
}
```

Public roles are CUSTOMER, RESTAURANT and RIDER. Location is optional. Passwords require at least 12 characters, uppercase, lowercase, a digit and a symbol, up to 72 UTF-8 bytes.

Send the email and password to `POST /api/auth/login`. Copy `data.token` from the response. In Swagger, select **Authorize** and paste the JWT. In Postman, select **Bearer Token**. Then call `GET /api/auth/me`.

JWTs are signed with HS256 using `JWT_SECRET`. Rotate the secret if compromised. Rotation invalidates existing tokens.


## Phase 3 menus and orders

The local .env targets the Neon development branch. Load it into the Maven shell as described above. Keep production credentials out of this file.

Restaurant users manage their own menu with `POST /api/restaurant/menu-items`, `PUT /api/restaurant/menu-items/{id}`, `DELETE /api/restaurant/menu-items/{id}` and `GET /api/restaurant/menu-items`. Deletion deactivates an item and preserves historical references. Customers can use `GET /api/restaurants/{id}/menu` to see available items at active restaurants. Admins can set restaurant activation with `PATCH /api/restaurants/{id}/active?active=true`.

A menu request contains name, description, price, imageUrl, available and category. Prices use decimal values with at most two fractional digits.

Place an order with `POST /api/orders` and an optional `Idempotency-Key` header. The key is scoped to the authenticated customer. Retrying the same payload returns the same order; reusing the key for a different payload returns 409.

```json
{
  "restaurantId": "RESTAURANT_PROFILE_UUID",
  "items": [
    { "menuItemId": "MENU_ITEM_UUID", "quantity": 2 }
  ]
}
```

Prices and names are captured from the server at placement. Use `GET /api/orders/{id}` for details and `GET /api/orders?page=0&size=20` for history. Customers see their own orders, restaurants see their own restaurant's orders, and admins can see all orders.

Use `POST /api/orders/{id}/status` with a body such as `{"status":"READY"}`. Transitions follow PLACED ÃƒÂ¢Ã¢â‚¬Â Ã¢â‚¬â„¢ ACCEPTED ÃƒÂ¢Ã¢â‚¬Â Ã¢â‚¬â„¢ READY ÃƒÂ¢Ã¢â‚¬Â Ã¢â‚¬â„¢ PICKED_UP ÃƒÂ¢Ã¢â‚¬Â Ã¢â‚¬â„¢ DELIVERED. Customers can cancel while PLACED. Admins can perform valid transitions, including cancellation before pickup. Each transition records the actor and timestamp.

The payment verifier requires a confirmed payment before acceptance. Rider access and transitions remain blocked until an assignment verifier is implemented. Admins cannot bypass the payment check.

Swagger is available at `/docs`. The integration profile `mvn -Pintegration verify` runs the menu and order integration tests against isolated Testcontainers and requires Docker.

## Phase 4 mock payments

Set `PAYMENT_WEBHOOK_SECRET` in the process environment before starting the application. Use a strong random secret and keep it out of source control. The webhook returns 503 when the secret is unset. Swagger is available at `/docs`.

A customer initiates payment for their own placed order with `POST /api/orders/{id}/payment` and a Bearer JWT. No request body is needed. Repeating initiation while pending returns the same mock reference. The response contains the amount in minor units, so an order total of 5.00 corresponds to 500. This mock supports one payment attempt per order. A failed attempt requires placing a new order.

The provider sends `POST /api/payments/webhook` with JSON and an `X-Signature` header. The header is `t=<unix_timestamp>,v1=<hex_hmac_sha256>`. Sign the timestamp, a period and the exact UTF-8 request bytes with HMAC-SHA256 using `PAYMENT_WEBHOOK_SECRET`. The event type is `payment.succeeded` or `payment.failed`.

```json
{"id":"evt_unique","type":"payment.succeeded","data":{"order_id":"ORDER_UUID","amount":500}}
```

For example, this Python script signs and sends a request using the configured environment variable. Replace the order ID and amount with the initiated order's values.

```python
import hashlib, hmac, json, os, time, urllib.request

payload = {"id": "evt_unique", "type": "payment.succeeded",
           "data": {"order_id": "ORDER_UUID", "amount": 500}}
body = json.dumps(payload, separators=(",", ":")).encode("utf-8")
timestamp = str(int(time.time()))
signature = hmac.new(os.environ["PAYMENT_WEBHOOK_SECRET"].encode(),
                     timestamp.encode() + b"." + body, hashlib.sha256).hexdigest()
request = urllib.request.Request("http://localhost:8080/api/payments/webhook",
    data=body, headers={"Content-Type": "application/json",
                       "X-Signature": f"t={timestamp},v1={signature}"}, method="POST")
with urllib.request.urlopen(request) as response:
    print(response.status)
```

Webhooks require a pending payment and the server-calculated order amount. Event IDs are stored transactionally. Identical deliveries are acknowledged without repeating updates, and reused IDs with different payloads are rejected. A later event cannot reverse a paid order. Restaurants can accept only paid orders. Order status transitions remain unchanged. The mock signature format has no timestamp expiry, so production providers should add replay-window enforcement alongside event deduplication.

Flyway V4 adds the order payment state and the payment and webhook event tables. Existing orders start as UNPAID. Review pending migrations before starting against the development branch. The integration profile uses isolated PostGIS and Redis containers and requires Docker.

## Phase 5 rider availability and tracking

Riders use their profile ID returned by `GET /api/riders/me`. All endpoints require a Bearer JWT. Only riders can manage their own availability and location. Riders can read their own location, and admins can read any rider's location.

```http
PATCH /api/riders/me/availability
Content-Type: application/json

{"available":true}
```

```http
POST /api/riders/{id}/location
Content-Type: application/json

{"latitude":12.9716,"longitude":77.5946}
```

Use `GET /api/riders/{id}/location` to retrieve the latest recorded location and timestamp. A rider must be online to send updates. Manual offline requests are rejected while active orders exist. The stale scheduler marks riders offline after more than 60 seconds without a location, including riders with active orders, while preserving those assignments. An online rider with no update gets a 60-second grace period. The scheduler runs every 10 seconds by default and can be tuned with `RIDER_STALE_CHECK_MS` via the configuration property below.

PostgreSQL stores availability, capacity and the last location timestamp. Existing profiles without timestamps become stale on the next check. New profiles retain the existing online default. V5 adds the nullable order-to-rider association, indexes and database triggers that serialize capacity checks against the rider row. Active orders are PLACED, ACCEPTED, READY and PICKED_UP. The default capacity remains 2. No assignment or dispatch API is provided.

Redis stores rider IDs in `tomato:{riders}:geo` and the exact coordinates and timestamp in `tomato:{riders}:locations`. A Lua script updates both atomically. Redis GEO uses a limited latitude range, so polar coordinates are indexed at the nearest supported latitude. Nearby lookup expands candidate searches near the poles and filters by the exact stored coordinates. The internal lookup validates coordinates and radius (greater than 0 and at most 1000 km), then filters out unavailable or stale profiles in PostgreSQL. Offline riders are removed from the GEO index while their last location remains readable.

If Redis is unavailable, location updates fail and PostgreSQL does not advance the timestamp. Offline state remains authoritative in PostgreSQL if GEO cleanup fails. Location data is ephemeral in Redis and is restored by the next successful update after Redis data loss.

`mvn -Pintegration verify` includes rider tests using isolated PostGIS and Redis Testcontainers and requires Docker.

## Phase 6 smart dispatch

Dispatch starts when a paid order transitions to READY. The order transition and a durable PostgreSQL dispatch job commit together. Existing paid READY orders without an assignment are added by V6. The order remains READY until the assigned rider picks it up through the existing status API.

Set the restaurant pickup coordinates at registration or with `PATCH /api/restaurants/me/location` using the restaurant's Bearer JWT.

```json
{"latitude":12.9716,"longitude":77.5946}
```

Riders must be online and send location updates as in Phase 5. Use the rider profile ID from `GET /api/riders/me` for these authenticated endpoints.

```http
GET /api/riders/{id}/offers
POST /api/riders/{id}/offers/{offerId}/accept
POST /api/riders/{id}/offers/{offerId}/reject
```

Accept and reject require no request body. An offer expires 30 seconds after its database creation timestamp. Only its owning rider can see or respond to it. Acceptance checks current availability, location freshness and capacity under PostgreSQL locks. An order has at most one accepted offer and one rider assignment. Rejected and expired riders are never offered the same order again.

The worker publishes order IDs to `tomato:dispatch:stream` and uses the `tomato-dispatch` consumer group. It acknowledges after database processing commits, and reclaims pending messages idle for at least 30 seconds. PostgreSQL jobs are republished after 30 seconds if still queued, so losing a Redis stream entry does not permanently lose the job. Duplicate delivery is expected and handled under order and job locks. This is an at-least-once recovery mechanism while PostgreSQL and workers remain available.

Nearby candidates are ranked using exact stored coordinates. The default search radius is 25 km, configurable through `DISPATCH_RADIUS_KM` (greater than zero and at most 1000). No eligible rider, or missing pickup coordinates, schedules a retry with exponential backoff from 5 seconds up to 300 seconds. Previously attempted riders remain excluded. `DISPATCH_POLL_MS` defaults to 1000. `DISPATCH_WORKER_ENABLED=false` pauses the local worker while leaving durable jobs intact.

V6 adds dispatch jobs, rider offers, uniqueness constraints and an assignment trigger. PostgreSQL remains authoritative for assignments and capacity. Run `mvn clean test` for unit tests and `mvn -Pintegration verify` for the isolated PostGIS and Redis Testcontainers suite.

## AI customer support

Set `AI_PROVIDER=gemini` and `GEMINI_API_KEY` in your local environment or ignored `.env`.
Optional settings are `GEMINI_MODEL`, `GEMINI_BASE_URL`, `GEMINI_CONNECT_TIMEOUT_MS` and
`GEMINI_RESPONSE_TIMEOUT_MS`. Load the environment as described above and start with `mvn spring-boot:run`.
Missing configuration leaves other modules available and returns 503 for support requests.

Send a customer Bearer token to `POST /api/support/chat` with JSON such as

```json
{"message":"Where is my order?","orderId":"00000000-0000-0000-0000-000000000001"}
```

An example response is

```json
{"success":true,"message":"Request successful","data":{"answer":"Your order status is READY. A rider has not been assigned yet.","orderId":"00000000-0000-0000-0000-000000000001"}}
```

The order ID is required except for recognized general greetings and help questions. Requests are stateless.
Gemini generates an answer from approved sentences. Tomato validates it against authoritative order
and tracking data, so the model cannot supply arbitrary status, rider or ETA facts. An unavailable ETA
is reported as unavailable. Cancellation questions provide guidance only and never change an order.
### Switching AI providers

Set `AI_PROVIDER=gemini` for the existing Gemini configuration, or use Groq:

```dotenv
AI_PROVIDER=groq
GROQ_API_KEY=
GROQ_MODEL=openai/gpt-oss-20b
GROQ_BASE_URL=https://api.groq.com/openai/v1
GROQ_CONNECT_TIMEOUT_MS=10000
GROQ_RESPONSE_TIMEOUT_MS=60000
```

Set the key privately in your process environment or local `.env`, then load it into the Maven
or IDE process as described in the setup section. Restart the application after switching.
Groq requires a key and model when selected. The example model is listed in
[Groq's supported models](https://console.groq.com/docs/models) and
[Free Plan limits](https://console.groq.com/docs/rate-limits). Availability and limits depend on
your account and may change. The endpoint and response format remain the same.