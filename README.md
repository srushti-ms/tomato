# Tomato Live

Tomato is a Java food-delivery backend that manages restaurant menus, customer orders, mock payments, rider assignment and live tracking. It addresses the coordination problem of moving an order from placement to delivery while keeping durable state consistent.

## Features and stack

- Java 21, Spring Boot 3.5, Maven and Spring Data JPA
- PostgreSQL with PostGIS and Flyway migrations
- Redis GEO for rider lookup and Redis Streams for dispatch coordination
- JWT-based application sessions, mock payments and provider-backed support
- SSE tracking with a PostgreSQL event journal
- JUnit and Testcontainers for isolated integration testing

## Architecture

One modular monolith hosts HTTP controllers and scheduled workers. Domain packages separate auth, users, restaurants, menus, orders, payments, riders, dispatch, tracking and support. PostgreSQL owns durable state. Redis accelerates location queries and dispatch delivery.

Orders progress from PLACED to ACCEPTED, READY, PICKED_UP and DELIVERED. Cancellation is permitted from earlier states. Paid READY orders enqueue dispatch jobs. A worker selects a nearby eligible rider and creates a 30-second offer. The database coordinates assignment and capacity. Tracking reads committed journal events. Support selects backend facts before asking a configured AI provider for an answer.

## Get started

Prerequisites include Java 21, Maven, PostgreSQL with PostGIS and a Redis TCP endpoint. Docker is needed for integration tests, not for normal application startup.

1. Clone the repository and enter its directory.
2. Copy `.env.example` to `.env`. Set the database URL, database user and password, Redis URL, token configuration and payment provider configuration privately.
3. Use a PostgreSQL role able to apply Flyway migrations. V1 enables PostGIS. For a hosted database, confirm PostGIS is available to that role.
4. Load the environment into the process. Spring Boot does not automatically load the .env file.

Windows PowerShell

```powershell
Get-Content .env | Where-Object { $_ -match '^[A-Z_]+=' } | ForEach-Object {
    $name, $value = $_ -split '=', 2
    Set-Item -Path "Env:$name" -Value $value
}
mvn spring-boot:run
```

Linux or macOS with a shell-compatible .env file

```sh
set -a
. ./.env
set +a
mvn spring-boot:run
```

The example loaders assume simple NAME=value entries. Use your IDE's environment configuration for values needing special quoting. Visit [/docs](http://localhost:8080/docs), [/v3/api-docs](http://localhost:8080/v3/api-docs) or [/actuator/health](http://localhost:8080/actuator/health) on the configured port.

## Admin login for testing

Admin accounts are configured through `ADMIN_EMAIL` and `ADMIN_PASSWORD` when the application starts. Use `POST /api/auth/login` with the provisioned admin account.

Example request body

```json
{
  "email": "admin@gmail.com",
  "password": "AdminAccount@12345!"
}
```

For evaluation, obtain the test credentials privately from the project owner. Keep real credentials out of the public README.
## Repository layout

```text
src/main/java/com/tomato/   Domain modules and application configuration
src/main/resources/        Application settings and Flyway migrations
src/test/java/com/tomato/  Unit, MVC, integration and workload tests
docs/                      Technical guides
diagrams/                  Mermaid source diagrams
scripts/                   Simulator instructions
```
## Testing

```sh
mvn clean test
mvn -Pintegration verify
mvn -Pintegration -Dit.test=DispatchLoadSimulation verify
```

The integration suite requires Docker. The last command runs a separate disposable workload. See [testing](docs/TESTING.md) and [simulator instructions](scripts/README.md).

## Guides

| Guide | Contents |
|---|---|
| [Architecture](ARCHITECTURE.md) | Modules, boundaries and data flow |
| [API](docs/API.md) | Endpoints and request examples |
| [Database](docs/DATABASE.md) | Tables, relationships and migrations |
| [Dispatch](docs/DISPATCH.md) | Offers, assignment and recovery |
| [Order lifecycle](docs/ORDER_LIFECYCLE.md) | State transitions |
| [Tracking](docs/TRACKING.md) | SSE, replay and known termination issue |
| [Payments](docs/PAYMENTS.md) | Mock payment events |
| [AI support](docs/AI_SUPPORT.md) | Context selection and providers |
| [Security review status](docs/SECURITY.md) | Independent review limitations |
| [Testing](docs/TESTING.md) | Commands and measured workload |
| [End-to-end testing](docs/END_TO_END_TESTING.md) | Swagger walkthrough for the complete delivery journey |
| [Deployment](docs/DEPLOYMENT.md) | Startup and rollout |
| [Operations](docs/OPERATIONS.md) | Troubleshooting |
| [Environment variables](docs/ENVIRONMENT_VARIABLES.md) | Configuration reference |
| [Assignment compliance](docs/ASSIGNMENT_COMPLIANCE.md) | Requirement status |

## Diagrams

[System](diagrams/system-architecture.mmd) · [Order lifecycle](diagrams/order-lifecycle.mmd) · [Dispatch](diagrams/dispatch-flow.mmd) · [Offers](diagrams/offer-flow.mmd) · [Payments](diagrams/payment-flow.mmd) · [Tracking](diagrams/tracking-flow.mmd) · [AI support](diagrams/ai-support-flow.mmd)

## Known limitations

The evaluator actor-creation endpoint is implemented and disabled by default. Its live enablement and actor creation remain unverified. Terminal SSE connections have two recorded failing regression tests. Independent security review and live provider verification remain outstanding. Render startup, health and Swagger availability were verified on 26 December 2026. The workload is a service-level simulation and does not establish HTTP throughput. See the compliance matrix for evidence and limitations.