# Deployment

Use Java 21 and the Maven-built Spring Boot artifact. Provide a PostgreSQL database with PostGIS available and a Redis TCP endpoint. The application runs Flyway on startup and validates Hibernate mappings.

1. Provision the development or deployment database and Redis separately. Ensure the database role can apply the pending migrations.
2. Supply the variables listed in [environment variables](ENVIRONMENT_VARIABLES.md) through the platform's private configuration.
3. Review pending Flyway versions and arrange a controlled migration window. V9 locks rider_offers while replacing its duration constraint. Back up the database before deployment.
4. Build with `mvn clean package` after reviewing test results. Start with `java -jar target/tomato-0.0.1-SNAPSHOT.jar`.
5. Check `/actuator/health`, `/docs` and `/v3/api-docs`. Confirm an authorized test order and payment flow in a non-production environment.

Use the hosting platform's HTTPS and secret management facilities. Keep application instances connected to the same PostgreSQL and Redis services. Worker scheduling can be disabled per instance with DISPATCH_WORKER_ENABLED.

Rollback must account for the database schema already applied. Flyway migrations are forward-only here. Do not run clean against a deployed database. Confirm application compatibility with V9 before rolling back an application binary.

Render deployment was reported successful on 26 December 2026. Public checks returned HTTP 200 for /actuator/health (UP) and /docs, and the live OpenAPI document listed POST /api/eval/actors. This verifies startup and documentation availability. Business workflows and evaluator enablement were not exercised on Render. The terminal SSE regressions and independent verification items remain open. See [assignment compliance](ASSIGNMENT_COMPLIANCE.md).

Render supplies PORT, which takes precedence over SERVER_PORT. The [live Swagger UI](https://tomato-live-backend-yiib.onrender.com/docs) is available for manual evaluation.
## Render deployment

The Docker-based deployment was reported successful on 26 December 2026. The Dockerfile builds the Java 21 Maven artifact in a build stage and runs it on a Java 21 runtime image. The build stage skips tests, so run the test suites separately.

- [Live service](https://tomato-live-backend-yiib.onrender.com)
- [Swagger UI](https://tomato-live-backend-yiib.onrender.com/docs)
- [OpenAPI JSON](https://tomato-live-backend-yiib.onrender.com/v3/api-docs)
- [Health](https://tomato-live-backend-yiib.onrender.com/actuator/health)

Public checks recorded HTTP 200 for health and Swagger, health status UP and the evaluator route in OpenAPI. Operator logs reported Spring Boot and Tomcat startup, DispatcherServlet initialization and dispatch worker activity. These observations establish startup and endpoint availability. Full production order, payment, tracking, rider assignment and AI workflows remain unverified.

Configure PostgreSQL connection details, Redis TCP URL, JWT settings and any enabled payment, AI, admin or evaluator settings through Render's private environment configuration. See [environment variables](ENVIRONMENT_VARIABLES.md) for variable names. Render supplies PORT, which takes precedence over SERVER_PORT.

If the service uses a Render free instance that spins down when idle, the first request after inactivity may take longer while the service starts. Allow for this when opening Swagger or checking health.
