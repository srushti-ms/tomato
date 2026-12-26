# Database

PostgreSQL with PostGIS is the durable store. Flyway owns schema changes and Hibernate validates mappings at startup. Coordinates are stored on the user associated with a restaurant or rider profile. Redis stores rider GEO candidates and location metadata for fast lookup.

## Tables

| Table | Key and relationships | Purpose and important constraints |
|---|---|---|
| users | id PK | Unique normalized email, numeric role, optional address and coordinates |
| login_info | id PK, user_id unique FK | Login record associated with a user |
| restaurant_profiles | id PK, user_id unique FK | Restaurant name, description and active flag |
| rider_profiles | id PK, user_id unique FK | Availability, capacity, last location time and online time |
| menu_items | id PK, restaurant_id FK | Name, category, price, availability and image URL; price positive |
| orders | id PK, customer_id, restaurant_id and optional assigned_rider_id FKs | Status, payment state, positive total and timestamps |
| order_items | id PK, order_id and menu_item_id FKs | Immutable item name and unit price snapshot, positive quantity; unique order/item |
| idempotency_records | id PK, customer_id and order_id FKs | Unique customer/key and order, request fingerprint |
| order_status_history | id PK, order_id and actor_id FKs | Previous and new status, actor role and time |
| payments | id PK, order_id unique FK | Unique provider reference, status and positive minor-unit amount |
| payment_webhook_events | event_id PK, order_id FK | Event type, amount, outcome and timestamp |
| dispatch_jobs | order_id PK/FK | State, next attempt time, retry count and timestamps |
| rider_offers | id PK, order_id and rider_id FKs | State and expiry; unique order/rider and partial unique pending/accepted order indexes |
| tracking_event_heads | order_id PK/FK | Per-order sequence counter |
| tracking_events | id PK, order_id FK to head | JSON payload, type, time, sequence and event key; unique order/sequence and order/key |

User IDs and profile IDs are different. Orders use the restaurant profile ID; rider location and offer paths use the rider profile ID. Payment IDs and offer IDs identify separate records.

Indexes support order history by customer or restaurant and creation time, menu availability, active rider orders, online rider freshness, due dispatch jobs, rider offer history and payment event lookup. See the migration SQL for exact definitions and trigger bodies.

## Migration history

| Version | Change |
|---|---|
| V1 | Enable PostGIS |
| V2 | Users and profiles |
| V3 | Menu, orders, history and idempotency |
| V4 | Mock payments and webhook events |
| V5 | Rider location timestamps and assignment capacity triggers |
| V6 | Dispatch jobs, offers and assignment constraints |
| V7 | Tracking journal and sequence heads |
| V8 | Fifteen-minute offers with historical compatibility |
| V9 | Thirty-second offers for new records, preserving historical fifteen-minute offers |

Order state changes, payment processing, offer acceptance and tracking writes use database transactions. Assignment locks the order, job and rider. The database enforces capacity and uniqueness. V9 locks the offers table while changing its constraint, so schedule the migration during a controlled deployment window.

## Relationships

```mermaid
erDiagram
    USERS ||--o| RESTAURANT_PROFILES : owns
    USERS ||--o| RIDER_PROFILES : owns
    USERS ||--o{ ORDERS : places
    RESTAURANT_PROFILES ||--o{ MENU_ITEMS : lists
    RESTAURANT_PROFILES ||--o{ ORDERS : receives
    RIDER_PROFILES ||--o{ ORDERS : assigned
    ORDERS ||--|{ ORDER_ITEMS : contains
    MENU_ITEMS ||--o{ ORDER_ITEMS : referenced_by
    ORDERS ||--o| PAYMENTS : has
    ORDERS ||--o| DISPATCH_JOBS : queues
    ORDERS ||--o{ RIDER_OFFERS : offers
    ORDERS ||--o| TRACKING_EVENT_HEADS : sequences
    TRACKING_EVENT_HEADS ||--o{ TRACKING_EVENTS : records
```