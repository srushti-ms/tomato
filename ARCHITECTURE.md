# Architecture

Tomato is a modular monolith. One Spring Boot process hosts the HTTP API and scheduled workers. Domain packages group controllers, services, repositories and entities. This keeps deployment simple while preserving clear ownership of business rules.

## Responsibilities

| Module | Responsibility |
|---|---|
| auth, user | Registration, login and user profiles |
| restaurant, menu | Restaurant pickup locations, activation and menu management |
| order | Order snapshots, totals, history and state transitions |
| payment | Mock payments and provider events |
| rider | Availability, capacity and location updates |
| dispatch | Durable jobs, rider offers and assignment |
| tracking | Event journal, replay, SSE and ETA estimation |
| support | Intent selection, backend context and AI provider adapters |
| common, config | Response handling and application configuration |

Controllers delegate to services. Services coordinate transactional changes and repositories. PostgreSQL holds orders, assignments, payments, dispatch jobs and tracking history. Redis holds GEO candidates and the dispatch stream. Redis is not the authority for assignment.

## Communication and failure boundaries

Order transitions enqueue dispatch work in the database transaction. A scheduled publisher sends due jobs to Redis; a consumer processes them against PostgreSQL. A failed publish leaves the database job eligible for another attempt. Stream messages may be delivered more than once.

Tracking readers poll the committed journal and send SSE frames. The AI service selects order facts before calling a configured provider. Provider availability is independent of order persistence.

See the [system diagram](diagrams/system-architecture.mmd), [dispatch guide](docs/DISPATCH.md) and [tracking guide](docs/TRACKING.md).