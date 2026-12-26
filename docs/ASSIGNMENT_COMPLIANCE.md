# Assignment compliance

G1 and G2 refer to the workload and simulator respectively. The matrix separates recorded local test evidence from Render observations. A successful startup does not verify individual business workflows in production.

## Status legend

- **IMPLEMENTED AND VERIFIED** — implementation has supporting recorded local test evidence for the stated scope.
- **IMPLEMENTED BUT NOT VERIFIED** — code exists, but the specified verification is outstanding.
- **PARTIAL** — some requirements have evidence and others remain open.
- **NOT IMPLEMENTED** — no implementation was found.
- **DEPLOYED — STARTUP VERIFIED** — deployment startup or public HTTP availability is evidenced. This status applies only to deployment.

**Render evidence** marked “Not exercised” means no live workflow test was performed for that requirement. OpenAPI presence establishes documentation visibility only.

## Requirement matrix

| Requirement | Status | Local evidence and remaining work | Render evidence |
|---|---|---|---|
| M1 roles and login | PARTIAL | AuthController and auth tests exist. Independent authorization verification remains outstanding. | Not exercised |
| M2 order lifecycle | IMPLEMENTED AND VERIFIED | Recorded OrderManagementIT and dispatch workflow tests cover transitions and idempotency. | Not exercised |
| M3 rider location | IMPLEMENTED AND VERIFIED | Recorded RiderTrackingIT covers location behavior. Clients must send five-second pings. | Not exercised |
| M4 dispatch | IMPLEMENTED AND VERIFIED | Recorded DispatchIntegrationIT, V9 migration test and isolated workloads cover 30-second offers and assignment. | Worker execution reported in Render logs; assignment not exercised |
| M5 tracking | PARTIAL | Journal, replay and heartbeat tests passed in the recorded run. Both terminal-state HTTP regressions failed. | Not exercised |
| M6 payments | PARTIAL | Recorded PaymentIntegrationIT covers payment business flow. Independent signature verification remains outstanding. | Not exercised |
| M7 support | IMPLEMENTED BUT NOT VERIFIED | Both support routes and delay-stage classification exist. Recorded provider tests used mocks; live provider integration remains unverified. | Not exercised |
| G1 workload | IMPLEMENTED AND VERIFIED | Recorded 100-rider, 300-order simulation passed. See measurements below. | Not exercised |
| G2 simulator | IMPLEMENTED AND VERIFIED | Recorded 100-rider, 200-order simulation passed. See measurements below. | Not exercised |
| Evaluator actors | IMPLEMENTED BUT NOT VERIFIED | EvaluationController maps POST /api/eval/actors to EvaluationService. The service is disabled by default. EvaluationActorsIT, EvaluationDisabledIT, EvaluationDatabaseFailureIT and EvaluationFailureIT are present; their current run results were not available in this review. | Live OpenAPI lists the POST route. Enablement and actor creation were not tested |
| Rider offers | IMPLEMENTED AND VERIFIED | Recorded DispatchIntegrationIT checks top-level offers with offer_id and order_id. | Not exercised |
| Order and rider routes | IMPLEMENTED AND VERIFIED | Recorded OrderManagementIT, RiderTrackingIT and DispatchIntegrationIT. | Not exercised |
| Webhook contract | PARTIAL | PaymentDtos and PaymentController implement the payload. Independent signature verification remains outstanding. | Not exercised |
| OpenAPI | PARTIAL | Recorded generated paths and methods checks passed. Per-operation authorization and examples still need independent review. | Swagger HTTP 200; OpenAPI includes evaluator POST |
| Deployment | DEPLOYED — STARTUP VERIFIED | Dockerfile builds a Java 21 application image. Container build alone does not verify tests. | Render deployment reported successful on 26 December 2026. Logs report Spring Boot, Tomcat, DispatcherServlet and dispatch worker startup/processing. Public health returned 200 with UP and Swagger returned 200 on 26 December 2026. |

## Evaluator route and flag

The prior matrix incorrectly described the route as absent. EvaluationController maps POST /api/eval/actors, and EvaluationService implements actor creation. The request uses riders, restaurants, customers, near and rider_capacity. The controller wraps the actor lists in the standard success/message/data response envelope. The earlier assignment example showed top-level lists, so evaluators expecting that exact shape need to account for the envelope. Actor IDs are user IDs.

The service reads app.evaluator.enabled. application.yml maps EVALUATION_API_ENABLED to that setting with a false default. The service rejects requests when disabled; a valid request to a disabled instance returns 404. Request validation can reject malformed input before the service runs.

The live OpenAPI document lists the route. Documentation visibility does not establish that the flag is enabled or that actor creation works on Render. No actor-creation request was sent to production during this review. Independent authorization verification remains outstanding.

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

These are recorded isolated PostgreSQL/Redis service-level simulations, not Render HTTP throughput measurements. See [TESTING.md](TESTING.md).

## Deployment evidence

- Production: [Tomato Live](https://tomato-live-backend-yiib.onrender.com)
- Swagger: [Tomato Live Swagger UI](https://tomato-live-backend-yiib.onrender.com/docs)
- Reported deployment date: 26 December 2026
- Public checks on 26 December 2026: /actuator/health returned HTTP 200 and status UP, /docs returned HTTP 200, and /v3/api-docs included POST /api/eval/actors.
- The startup log evidence was supplied by the project operator. Public HTTP checks do not establish successful payment, tracking, AI or actor creation workflows.

## Outstanding work

1. Obtain independent M1 authorization and M6 payment-signature verification.
2. Resolve both M5 terminal-state HTTP regressions and rerun the complete integration suite.
3. Verify M7 with the configured live provider in an approved test environment.
4. Complete the OpenAPI authorization and examples review.
5. Verify evaluator behavior in a dedicated evaluation environment; confirm its deployed flag and response contract there.
6. Perform an approved end-to-end smoke test on a test deployment before claiming production workflow verification.

See [API](API.md), [testing](TESTING.md) and [deployment](DEPLOYMENT.md).