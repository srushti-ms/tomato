# Tomato backend

Java 21 and Maven are required. Development connects to Neon PostgreSQL and Upstash Redis over the internet. The application needs no local database installation or Docker.

## Obtain credentials

1. In the [Neon console](https://console.neon.tech/), select a development project, branch and database. Open **Connect** and copy the direct connection details. Use a role with permission to create the application tables and PostGIS extension. See [Neon connection guidance](https://neon.com/docs/connect/connect-from-any-app).
2. Convert the Neon connection string to a JDBC URL with the host, port if supplied, and database name. Put the username and password in separate variables. Use TLS with certificate and hostname verification. For example, `jdbc:postgresql://HOST/DATABASE?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory` uses the JVM trust store. See [pgJDBC SSL configuration](https://jdbc.postgresql.org/documentation/use/#connection-parameters).
3. In the [Upstash console](https://console.upstash.com/), select a development Redis database and open **Connect â†’ TCP**. Copy the TLS connection URL beginning with `rediss://`. Use the TCP credentials and endpoint. URL-encode special characters in the username or password if needed. See [Upstash client guidance](https://upstash.com/docs/redis/howto/connect-client).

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

Use `POST /api/orders/{id}/status` with a body such as `{"status":"READY"}`. Transitions follow PLACED → ACCEPTED → READY → PICKED_UP → DELIVERED. Customers can cancel while PLACED. Admins can perform valid transitions, including cancellation before pickup. Each transition records the actor and timestamp.

The default payment verifier rejects acceptance until a trusted payment integration confirms payment. Rider access and transitions remain blocked until an assignment verifier is implemented. Admins cannot bypass the payment check.

Swagger is available at `/docs`. The integration profile `mvn -Pintegration verify` runs the menu and order integration tests against isolated Testcontainers and requires Docker.
