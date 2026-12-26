# Deployment

Use Java 21 and the Maven-built Spring Boot artifact. Provide a PostgreSQL database with PostGIS available and a Redis TCP endpoint. The application runs Flyway on startup and validates Hibernate mappings.

1. Provision the development or deployment database and Redis separately. Ensure the database role can apply the pending migrations.
2. Supply the variables listed in [environment variables](ENVIRONMENT_VARIABLES.md) through the platform's private configuration.
3. Review pending Flyway versions and arrange a controlled migration window. V9 locks rider_offers while replacing its duration constraint. Back up the database before deployment.
4. Build with `mvn clean package` after reviewing test results. Start with `java -jar target/tomato-0.0.1-SNAPSHOT.jar`.
5. Check `/actuator/health`, `/docs` and `/v3/api-docs`. Confirm an authorized test order and payment flow in a non-production environment.

Use the hosting platform's HTTPS and secret management facilities. Keep application instances connected to the same PostgreSQL and Redis services. Worker scheduling can be disabled per instance with DISPATCH_WORKER_ENABLED.

Rollback must account for the database schema already applied. Flyway migrations are forward-only here. Do not run clean against a deployed database. Confirm application compatibility with V9 before rolling back an application binary.

Deployment has not been performed in this run. The terminal SSE regression and evaluator actor hook remain blockers for full assignment readiness.