# Workload simulator

The simulator is a separately selected Testcontainers test in `src/test/java/com/tomato/dispatch/DispatchLoadSimulation.java`. It does not run at application startup and uses disposable PostgreSQL and Redis containers.

Run the assignment workload

```sh
mvn -Pintegration -Dit.test=DispatchLoadSimulation verify
```

Run the 200-order variant

```sh
mvn -Pintegration -Dit.test=DispatchLoadSimulation -Dload.orders=200 -Dload.riders=100 -Dload.duration.seconds=120 verify
```

The defaults are 300 orders, 100 riders and 120 seconds. The simulator moves riders every five seconds, publishes READY jobs asynchronously, accepts offers and delivers orders to release capacity. It checks persisted assignment and pending counts and reports p95 dispatch latency. The output line starts with LOAD. Setup and drain time are additional to the submission interval.

This is not an HTTP load generator. It exercises application services with real isolated databases. See [testing](../docs/TESTING.md) for the measured run.