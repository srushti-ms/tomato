# Testing

Run the unit and MVC suite with `mvn clean test`. Run the complete integration suite with `mvn -Pintegration verify`. Integration tests require Docker for isolated PostGIS and Redis containers. They do not require hosted database credentials.

Tests cover order snapshots and idempotency, mock payment processing, dispatch assignment and concurrency, Redis recovery, journal ordering and rollback, SSE replay and heartbeat, and mocked AI providers.

The two HTTP terminal-state regression tests failed in the recorded run and remain outstanding. See [tracking](TRACKING.md). Consult the latest Maven reports for the exact counts from your run.

## Workload simulation

```text
mvn -Pintegration -Dit.test=DispatchLoadSimulation verify
mvn -Pintegration -Dit.test=DispatchLoadSimulation -Dload.orders=200 -Dload.riders=100 -Dload.duration.seconds=120 verify
```

The simulator uses disposable containers, a moving fleet and real application services. It submits orders over the configured interval, accepts offers and delivers orders to release capacity. It reports submission time, p95 ready-to-assignment latency, peak sampled active orders, duplicate counts, unfinished jobs and pending messages. It is a service-level workload, not an HTTP throughput benchmark.

The 100-rider, 300-order run in this environment passed. Submission took 119,678 ms, 300 orders were assigned, p95 dispatch latency was 6,043 ms, peak sampled active orders was 1, and duplicate assignments, duplicate pending offers, unfinished jobs, pending messages and worker errors were all zero. These measurements apply only to this run and hardware.

The 200-order variant also passed with 100 riders. Submission took 119,501 ms, 200 orders were assigned, p95 dispatch latency was 1,313 ms, peak sampled active orders was 1, and all duplicate, unfinished, pending and worker-error counts were zero.

The previously recorded full suite had 90 passing unit/MVC tests and 48 passing integration tests with 2 active SSE errors and 0 skipped. The migration test verified preservation of historical offers and enforcement of the new duration. Evaluator integration tests are present; no current execution report was available during the December 2026 documentation review. Run both suites to establish current results.
