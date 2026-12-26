# Assignment compliance

This matrix records implementation status separately from verification. G1 and G2 refer to the workload and simulator respectively. Local automated evidence is scoped to the tests or simulations recorded in [Testing](TESTING.md). Render startup evidence is listed separately.

## Status legend

- **IMPLEMENTED** — Application logic exists. Outstanding checks are listed separately.
- **IMPLEMENTED AND TESTED** — Implementation has supporting automated test or simulation evidence for the stated scope.
- **DEPLOYED — LIVE** — The application started on Render and its public health and documentation endpoints responded.

## Requirement matrix

| Requirement | Status | Implementation evidence | Verification / remaining checks |
|---|---|---|---|
| M1 — Roles and login | IMPLEMENTED | AuthController provides registration and login with JWT and role-based access. | Auth tests exist. Independent authorization verification remains outstanding. |
| M2 — Order lifecycle | IMPLEMENTED AND TESTED | OrderService and OrderStatus support creation, validated transitions and idempotency. | Recorded OrderManagementIT and dispatch workflow tests cover lifecycle behavior. |
| M3 — Rider location | IMPLEMENTED AND TESTED | RiderService and RiderGeoStore support location updates and geospatial lookup. | Recorded RiderTrackingIT covers location behavior. Clients must send five-second pings. |
| M4 — Dispatch | IMPLEMENTED AND TESTED | Dispatch worker selects eligible riders, checks capacity, creates expiring offers and handles assignment. | Recorded DispatchIntegrationIT, migration test and isolated workloads cover dispatch. Worker activity was reported on Render; live assignment was not tested. |
| M5 — Live tracking | IMPLEMENTED | PostgreSQL event journal, SSE streaming, replay and heartbeat are implemented. | Recorded journal and stream tests provide coverage. Both terminal-state HTTP regressions remain failing in the recorded run. Live SSE was not tested. |
| M6 — Payments | IMPLEMENTED | PaymentService, payment initiation and webhook handling implement the mock payment lifecycle. | Recorded PaymentIntegrationIT covers business flow. Independent signature verification remains outstanding; live payment flow was not tested. |
| M7 — AI customer support | IMPLEMENTED | /api/support/chat and /api/support/ask support delay-stage classification and configurable Groq or Gemini providers. | Provider tests use mocked HTTP responses. Live provider responses remain unverified. |
| G1 — Dispatch workload | IMPLEMENTED AND TESTED | DispatchLoadSimulation supports the 100-rider, 300-order workload. | Recorded isolated simulation passed. Measurements follow below. |
| G2 — Workload simulator | IMPLEMENTED AND TESTED | The configurable simulator supports both 100-rider, 200-order and 300-order variants. | Both recorded isolated variants passed. These were not Render HTTP benchmarks. |
| Evaluator actors | IMPLEMENTED | EvaluationController and EvaluationService implement POST /api/eval/actors. The feature is disabled by default. | EvaluationActorsIT, EvaluationDisabledIT, EvaluationDatabaseFailureIT and EvaluationFailureIT exist. Current execution results and live enablement were not established in this review. |
| Rider offers | IMPLEMENTED AND TESTED | DispatchController lists offers with offer_id and order_id and supports acceptance and rejection. | Recorded DispatchIntegrationIT covers offer handling. |
| Order and rider routes | IMPLEMENTED AND TESTED | OrderController and RiderController provide order creation, retrieval, status updates, rider availability and location routes. | Recorded OrderManagementIT, RiderTrackingIT and DispatchIntegrationIT cover these workflows. |
| Webhook contract | IMPLEMENTED | PaymentController and payment DTOs handle the webhook payload. | Independent signature verification remains outstanding. |
| OpenAPI documentation | IMPLEMENTED | Generated OpenAPI documents controller paths, methods and schemas; Swagger UI is available. | Recorded path and method checks passed. Per-operation authorization and examples still need independent review. |
| Deployment | DEPLOYED — LIVE | Dockerfile builds and runs the Java 21 application on Render. | Deployment reported successful on 26 December 2026. Public health and Swagger returned HTTP 200; health reported UP. Startup does not establish end-to-end workflow success. |

## Evaluator contract

The controller returns actor lists inside the standard success/message/data envelope. The earlier assignment example showed top-level lists. Actor IDs are user IDs. EVALUATION_API_ENABLED defaults to false. The live OpenAPI document lists the route, which does not establish that actor creation is enabled or working on Render.

## Recorded workload evidence

| Measurement | G1 | G2 |
|---|---:|---:|
| Riders | 100 | 100 |
| Orders | 300 | 200 |
| Submission time | 119,678 ms | 119,501 ms |
| Assigned | 300 | 200 |
| p95 ready-to-assignment latency | 6,043 ms | 1,313 ms |
| Duplicate assignments | 0 | 0 |
| Duplicate pending offers | 0 | 0 |
| Unfinished jobs | 0 | 0 |
| Pending messages | 0 | 0 |
| Worker errors | 0 | 0 |

These are recorded isolated PostgreSQL/Redis service-level simulations. Results apply to the recorded runs and hardware. See [Testing](TESTING.md).

## Live deployment evidence

- [Production base URL](https://tomato-live-backend-yiib.onrender.com)
- [Swagger UI](https://tomato-live-backend-yiib.onrender.com/docs)
- [OpenAPI JSON](https://tomato-live-backend-yiib.onrender.com/v3/api-docs)
- [Health endpoint](https://tomato-live-backend-yiib.onrender.com/actuator/health)

The operator reported successful Docker deployment, Spring Boot and Tomcat startup, DispatcherServlet initialization and dispatch worker activity on 26 December 2026. Public checks recorded HTTP 200 for health and Swagger, health status UP, and the evaluator POST route in OpenAPI. These checks do not verify live payment, SSE, rider assignment, AI responses or actor creation.

## Outstanding checks and fixes

1. Obtain independent M1 authorization and M6 payment-signature verification.
2. Resolve both M5 terminal-state HTTP regressions and rerun the integration suite.
3. Verify M7 against the configured live provider in an approved test environment.
4. Complete the OpenAPI authorization and examples review.
5. Verify evaluator enablement and response contract in a dedicated evaluation environment.
6. Run an approved end-to-end smoke test before claiming production workflow verification.

See [API](API.md), [Testing](TESTING.md) and [Deployment](DEPLOYMENT.md).
