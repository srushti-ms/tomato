# Tomato backend

Java 21 and Maven are required. Docker Compose runs PostgreSQL with PostGIS and Redis.

## Local development

1. Copy `.env.example` to `.env` and replace the example password with a local password.
2. Run `docker compose up -d --wait`.
3. Export the environment variables from `.env` into the shell running Maven. Spring Boot does not automatically read this file. In PowerShell, the following loads the example's simple key/value format:

   ```powershell
   Get-Content .env | Where-Object { $_ -match '^[A-Za-z_][A-Za-z0-9_]*=' } | ForEach-Object {
       $key, $value = $_ -split '=', 2
       [Environment]::SetEnvironmentVariable($key, $value, 'Process')
   }
   mvn spring-boot:run
   ```

If you change the published PostgreSQL port, update `POSTGRES_URL` accordingly.

Health is available at `http://localhost:8080/actuator/health`, Swagger UI at `/docs`, and OpenAPI JSON at `/v3/api-docs`.

## Tests

Run `mvn test`. Integration tests use Testcontainers with PostGIS and Redis. They are skipped when Docker is unavailable.

## Foundation scope

Security currently permits all requests and CSRF protection is disabled. Configure authentication, authorization and appropriate CSRF protection before exposing business APIs. The JWT secret and evaluation flag are placeholders for future phases.
