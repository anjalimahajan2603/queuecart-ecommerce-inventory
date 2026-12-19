# QueueCart — Event-Driven E-Commerce Inventory System

QueueCart is a full-stack e-commerce inventory system built around an **asynchronous, event-driven order saga**. Customers browse a Redis-cached product catalogue, manage a cart and check out idempotently; each order then flows through **Kafka** as a sequence of events — inventory reservation, payment, confirmation or compensation — using a **transactional outbox**, **idempotent consumers**, **pessimistic stock locking** and a **dead-letter queue** for failures. Stock updates happen asynchronously in Kafka consumers, and low-inventory products surface as alerts in the admin dashboard and catalogue.

> Status: this repository is an MVP scaffold. The backend, frontend, database schema, Kafka wiring and Docker setup are implemented and wired together; see [Project Status / Roadmap](#project-status--roadmap) for what is done and what comes next.

---

## Overview

- **JWT authentication** — customer registration/login with BCrypt password hashing and HS256 tokens; an admin account is bootstrapped from environment variables on startup.
- **Product catalogue** — public product listing and detail endpoints backed by a Redis cache-aside layer (`queuecart:products:active`, 60 s TTL) that is evicted on any admin product/stock change.
- **Cart** — per-user cart with stock validation, quantity limits and optimistic UI-friendly responses.
- **Idempotent checkout** — `POST /api/orders` requires an `Idempotency-Key`; retries return the original order (`200`) instead of creating duplicates. The order, its lines, initial status history and the first outbox event commit in a single transaction.
- **Saga orchestration over Kafka** — inventory reserves stock (`inventory.reserved`) or rejects the order (`inventory.rejected`); payment then approves (`payment.completed`) or declines (`payment.failed`); the order service confirms or cancels the order, emitting `order.cancelled` so inventory releases reserved stock.
- **Reliable messaging** — a scheduled `OutboxPublisher` publishes pending rows to Kafka; consumers de-duplicate via `processed_events` (inbox pattern); failed records are retried with a fixed backoff and then routed to `order.dead-letter`, where `DeadLetterConsumer` persists them for admin inspection.
- **Order state machine** — explicit allowed transitions for customer, admin and consumer-driven status changes, with a full status-history timeline exposed on the order detail page.
- **Admin console** — dashboard statistics (revenue, orders by status, low-inventory alerts, pending outbox events, dead letters), product management with quick stock updates, order fulfilment (`SHIPPED`, `DELIVERED`) and dead-letter visibility.

---

## Why QueueCart

- **Asynchronous Kafka consumer processing for stock updates.** `InventoryConsumer` (group `queuecart-inventory`) consumes `order.created`, reserves stock with pessimistic row locks and emits `inventory.reserved` or `inventory.rejected`; it also consumes `order.cancelled` to release the reservation and restore stock. Each step commits atomically with its inbox marker (`processed_events`) and outbox row.
- **Redis caching for high-frequency lookups.** The active product catalogue is served through a cache-aside layer at `queuecart:products:active` with a 60 s TTL. Admin product and stock changes evict the cache, and Redis failures fall back to PostgreSQL so browsing keeps working.
- **Low-inventory alerts.** The admin dashboard reports `lowStockProducts` (active products at or below 5 units) and the product catalogue flags low-stock items, giving operators an early warning before stock-outs; stock can be topped up immediately through the admin stock endpoint.

---

## Architecture

```
                         ┌──────────────────────────────────────┐
                         │        React 18 + Vite (JS)          │
                         │   (nginx in Docker, /api reverse-px) │
                         └──────────────────┬───────────────────┘
                                            │ JSON /api (JWT)
                                            ▼
  ┌──────────────┐   ┌──────────────────────────────────────────────────────────┐
  │  Redis 7     │◄──│             Spring Boot 3.4 · Java 21 · :8080            │
  │ product cache│   │                                                          │
  │ (60s TTL)    │   │  JwtAuthenticationFilter → SecurityConfig                │
  └──────────────┘   │                                                          │
                     │  AuthController  ProductController  CartController        │
                     │  OrderController  AdminController  GlobalExceptionHandler │
                     │        │               │                │                 │
                     │        ▼               ▼                ▼                 │
                     │   AuthService    CartService      OrderService           │
                     │                     ProductService  OrderStateService     │
                     │                     ProductCache    OutboxPublisher       │
                     │                                    (@Scheduled poller)   │
                     │  ┌───────────────────── Outbox ───────────────────────┐  │
                     │  │ outbox_events (PENDING → PUBLISHED) ──► Kafka      │  │
                     │  └─────────────────────────────────────────────────────┘ │
                     │                                                          │
                     │  Kafka consumers (one group per participant)             │
                     │  ┌────────────────────┐  ┌───────────────────────────┐  │
                     │  │ InventoryConsumer  │  │ PaymentConsumer           │  │
                     │  │ order.created      │  │ inventory.reserved        │  │
                     │  │ order.cancelled    │  │ → payment.completed/failed│  │
                     │  └─────────┬──────────┘  └─────────────┬─────────────┘  │
                     │            │                           │                │
                     │  ┌─────────▼──────────┐  ┌─────────────▼─────────────┐  │
                     │  │ InventoryService   │  │ OrderEventConsumer        │  │
                     │  │ SELECT … FOR UPDATE│  │ payment.completed → OK    │  │
                     │  │ reserve / release  │  │ payment.failed / inv. rej.│  │
                     │  └────────────────────┘  │ → cancel + order.cancelled│  │
                     │                          └───────────────────────────┘  │
                     │  DeadLetterConsumer ← order.dead-letter → dead_letter_events│
                     └──────────────────────────────┬───────────────────────────┘
                                                    │ Flyway + JPA
                                                    ▼
                                  ┌──────────────────────────────────┐
                                  │          PostgreSQL 16           │
                                  │ users, products, cart_items,     │
                                  │ orders, order_items,             │
                                  │ order_status_history, payments,  │
                                  │ inventory_reservations (+items), │
                                  │ outbox_events, processed_events, │
                                  │ dead_letter_events               │
                                  └──────────────────────────────────┘
                                  ┌──────────────────────────────────┐
                                  │  Kafka 3.8 (KRaft, single node)  │
                                  │  topics auto-created by          │
                                  │  KafkaConfig NewTopic beans      │
                                  └──────────────────────────────────┘
```

### Order saga flow

1. `POST /api/orders` (with `Idempotency-Key`) validates the cart, writes the `CREATED` order, its lines, the first history row and an `order.created` outbox row in **one transaction**, then clears the cart.
2. `OutboxPublisher` polls `outbox_events` and publishes `order.created` to Kafka (keyed by order id), marking the row `PUBLISHED`.
3. **InventoryConsumer** (`queuecart-inventory`) reserves stock with pessimistic row locks (`findByIdForUpdate`, ordered by product id to avoid deadlocks) and writes `inventory.reserved` to the outbox; the order moves to `INVENTORY_RESERVED`. If stock is insufficient it writes `inventory.rejected` instead.
4. **PaymentConsumer** (`queuecart-payment`) moves the order to `PAYMENT_PROCESSING`, runs the simulated payment and writes either `payment.completed` or `payment.failed` to the outbox.
5. **OrderEventConsumer** (`queuecart-orders`) applies the outcome:
   - `payment.completed` → order `CONFIRMED`;
   - `payment.failed` → order `CANCELLED` (via `PAYMENT_FAILED`) and `order.cancelled` emitted;
   - `inventory.rejected` → order `CANCELLED` and `order.cancelled` emitted.
6. **InventoryConsumer** consumes `order.cancelled` and releases any `RESERVED` reservation, restoring stock.
7. A customer may cancel while the order is `CREATED` or `INVENTORY_RESERVED`; the same `order.cancelled` event releases the reservation.
8. Records that keep failing are retried, then published to `order.dead-letter` and stored in `dead_letter_events` by `DeadLetterConsumer`.

### Order state machine

```
CREATED ──► INVENTORY_RESERVED ──► PAYMENT_PROCESSING ──► CONFIRMED ──► SHIPPED ──► DELIVERED
   │                 │                      │
   │                 │                      ├──► PAYMENT_FAILED ──► CANCELLED
   ▼                 ▼                      ▼
CANCELLED         CANCELLED              CANCELLED
```

`CANCELLED` and `DELIVERED` are terminal. Consumers use lenient transitions (invalid or duplicate transitions are logged and ignored); admin fulfilment uses strict transitions (`409 Conflict` on invalid moves).

---

## Key Engineering Features

| Feature | How it is implemented |
| --- | --- |
| **Transactional outbox** | `OutboxService.recordOrderEvent` runs with `Propagation.MANDATORY`, so every event row commits atomically with the business change. `OutboxPublisher` polls pending rows on a schedule (`OUTBOX_POLL_INTERVAL_MS`), publishes keyed by order id, and marks them `PUBLISHED`; failures increment `attempts` and mark `FAILED` after 10 attempts. |
| **Idempotent consumers (inbox)** | Every consumer checks `processed_events (event_id, consumer)` before processing and inserts the marker in the same transaction as its side effects. `OrderEvent.eventId` is generated once when written to the outbox, so redeliveries are no-ops. |
| **Idempotent checkout** | `orders` has a unique `(user_id, idempotency_key)`; replaying a request with the same key returns the existing order without touching the cart. The frontend generates a UUID key per cart state and resets it after cart changes. |
| **Safe stock reservation** | `InventoryService.reserve` acquires `PESSIMISTIC_WRITE` locks on products in a deterministic (product id) order, validates availability, deducts stock and records a reservation atomically; `release` restores stock and marks the reservation `RELEASED` (idempotent — already released reservations are skipped). |
| **Retries & dead-letter queue** | `KafkaConfig` wires a `DefaultErrorHandler` with a `FixedBackOff` (configurable interval/attempts) and a `DeadLetterPublishingRecoverer` to `order.dead-letter`. `DeadLetterConsumer` uses a dedicated container factory without a recoverer and persists original topic, consumer group, key, payload and error message. |
| **Order state machine** | `OrderStateMachine` is a pure, unit-tested transition table; `OrderStateService` applies transitions and writes `order_status_history` rows (`from`, `to`, `reason`, timestamp). |
| **Simulated payment** | `PaymentService` is idempotent per order (`PAID`/`FAILED` outcomes are returned as-is) and configurable: `PAYMENT_SUCCESS_RATE` randomly declines payments, `PAYMENT_MAX_AMOUNT` declines orders above a limit — useful for exercising compensation paths. |
| **Redis cache-aside** | `ProductCacheService` caches the active product list as JSON in Redis for 60 s, absorbing high-frequency catalogue lookups; cache failures are swallowed so the shop degrades gracefully to the database; admin writes evict the cache. |
| **Low-inventory alerts** | `AdminService` counts active products with stock at or below `LOW_STOCK_THRESHOLD` (5) and exposes the count through `/api/admin/stats`; the storefront and admin products views flag low-stock items, and admins can restock via `PATCH /api/admin/products/{id}/stock`. |
| **Schema management** | Flyway `V1__init.sql`; Hibernate runs with `ddl-auto: validate` and `open-in-view: false`; lazy associations are read inside transactional service methods. |
| **Security hygiene** | JWT (HS256, JJWT 0.12) with user UUID subject and role claim; `/api/admin/**` requires `ADMIN`; all secrets are env-driven (`.env` git-ignored, `.env.example` documented); JWT secret must be ≥ 32 bytes. |

---

## Kafka Topics

All topics are declared as `NewTopic` beans (`KAFKA_TOPIC_PARTITIONS`, replication factor 1) and auto-creation is disabled on the broker.

| Topic | Producer | Consumer group | Payload |
| --- | --- | --- | --- |
| `order.created` | OrderService (outbox) | `queuecart-inventory` | Order placed with line items |
| `inventory.reserved` | InventoryConsumer (outbox) | `queuecart-payment` | Stock reserved for the order |
| `inventory.rejected` | InventoryConsumer (outbox) | `queuecart-orders` | Stock could not be reserved (reason) |
| `payment.completed` | PaymentConsumer (outbox) | `queuecart-orders` | Payment approved (provider reference) |
| `payment.failed` | PaymentConsumer (outbox) | `queuecart-orders` | Payment declined (reason) |
| `order.cancelled` | OrderService / OrderEventConsumer (outbox) | `queuecart-inventory` | Order cancelled — release reservation |
| `order.dead-letter` | Kafka error handler | `queuecart-dead-letter` | Original record + failure headers |

Every event uses the `OrderEvent` envelope: `eventId`, `eventType`, `orderId`, `orderNumber`, `userId`, `items[]`, `totalAmount`, `currency`, `reason`, `occurredAt`.

---

## Tech Stack

**Frontend:** React 18, Vite 6, React Router 6, Axios, plain CSS — served by nginx in Docker with `/api` reverse proxy.
**Backend:** Java 21, Spring Boot 3.4 (Web, Security, Data JPA, Validation, Data Redis, Spring Kafka, Actuator), JJWT 0.12, Flyway, Maven.
**Data:** PostgreSQL 16, Redis 7, Apache Kafka 3.8 (KRaft mode, no ZooKeeper).
**Infra:** Docker multi-stage builds, Docker Compose.

---

## Project Structure

```
queuecart-ecommerce-inventory/
├── backend/
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/
│       ├── main/java/com/queuecart/
│       │   ├── config/        AppProperties, AdminBootstrap, DataSeeder, KafkaConfig, SecurityConfig
│       │   ├── domain/        User, Product, CartItem, Order, OrderItem, OrderStatusHistory,
│       │   │                  Payment, InventoryReservation, ReservationItem, OutboxEvent,
│       │   │                  ProcessedEvent, DeadLetterEvent + enums
│       │   ├── dto/           request/response records with Bean Validation
│       │   ├── events/        Topics, EventType, OrderLine, OrderEvent
│       │   ├── exception/     ApiException hierarchy + InventoryRejectedException
│       │   ├── messaging/     OutboxPublisher, EventParser, InventoryConsumer, PaymentConsumer,
│       │   │                  OrderEventConsumer, DeadLetterConsumer
│       │   ├── repository/    Spring Data JPA repositories
│       │   ├── security/      JwtService, JwtAuthenticationFilter, AuthUser, AppUserDetailsService
│       │   ├── service/       AuthService, ProductService, ProductCacheService, CartService,
│       │   │                  OrderService, OrderStateMachine, OrderStateService, InventoryService,
│       │   │                  PaymentService, OutboxService, ProcessedEventService, AdminService
│       │   └── web/           AuthController, ProductController, CartController, OrderController,
│       │                      AdminController, GlobalExceptionHandler
│       ├── main/resources/    application.yml, db/migration/V1__init.sql
│       └── test/java/         OrderStateMachineTest, EventParserTest
├── frontend/
│   ├── Dockerfile, nginx.conf, vite.config.js, index.html
│   └── src/
│       ├── api/               axios client with JWT interceptor
│       ├── auth/              AuthContext
│       ├── components/        Layout, ProtectedRoute, StatusBadge
│       ├── lib/               format.js (money, date, short id)
│       ├── pages/             Login, Register, Products, Cart, Orders, OrderDetail, Admin
│       └── App.jsx, main.jsx, styles.css
├── docker-compose.yml
├── .env.example
└── .gitignore
```

---

## Local Setup

### Prerequisites

- Java 21, Maven 3.9+
- Node.js 20+ and npm
- PostgreSQL 16, Redis 7 and Kafka 3.8 (or just Docker for the infrastructure)

### 1. Configure environment

```bash
cp .env.example .env
# edit .env: set POSTGRES_PASSWORD, JWT_SECRET (e.g. openssl rand -base64 48),
# ADMIN_EMAIL, ADMIN_PASSWORD
```

When running the backend on your host (outside Docker), export the variables (`.env` is read by Docker Compose, not by Spring Boot directly):

```bash
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/queuecart
export SPRING_DATASOURCE_USERNAME=queuecart
export SPRING_DATASOURCE_PASSWORD=<same as POSTGRES_PASSWORD>
export SPRING_DATA_REDIS_HOST=localhost
export KAFKA_BOOTSTRAP_SERVERS=localhost:9092
export JWT_SECRET=<same as in .env>
export ADMIN_EMAIL=admin@queuecart.dev
export ADMIN_PASSWORD=<same as in .env>
```

(On Windows PowerShell use `$env:NAME="value"`; variables can also come from your IDE run configuration.)

### 2. Start infrastructure

```bash
docker compose up -d postgres redis kafka
```

### 3. Run the backend

```bash
cd backend
mvn spring-boot:run
# Flyway applies V1__init.sql on startup; topics are created by KafkaConfig;
# demo products and the admin account are seeded; API on http://localhost:8080
```

Run the unit tests with `mvn test`.

### 4. Run the frontend

```bash
cd frontend
npm install
npm run dev
# http://localhost:5173 — Vite proxies /api to http://localhost:8080
```

### 5. Try it out

1. Open `http://localhost:5173`, register a customer and add a few products to the cart.
2. On **Cart**, enter a shipping address and place the order. You are redirected to the order detail page, which polls while the saga runs: `CREATED → INVENTORY_RESERVED → PAYMENT_PROCESSING → CONFIRMED`, with each transition and the payment reference recorded in the timeline.
3. Check the product stock: it was decremented when inventory was reserved. (Reservations are only restored on cancellation.)
4. Cancel an order while it is `CREATED` or `INVENTORY_RESERVED` (or low-stock product quantity at checkout): the order moves to `CANCELLED` and the `order.cancelled` event releases the reservation, restoring stock.
5. To exercise compensation paths, set `PAYMENT_SUCCESS_RATE=0.5` or `PAYMENT_MAX_AMOUNT=200` and restart the backend; declined payments transition the order to `CANCELLED` and release stock automatically.
6. Sign in as the admin (`ADMIN_EMAIL` / `ADMIN_PASSWORD`) and open **Admin**: view stats, create/edit products, update stock, mark confirmed orders `SHIPPED` and shipped orders `DELIVERED`, and inspect dead letters.

> Note: the active product list is cached in Redis for 60 s; admin product changes evict the cache, so the shop reflects edits immediately.

---

## Docker Run (everything)

```bash
cp .env.example .env    # set POSTGRES_PASSWORD, JWT_SECRET at minimum
docker compose up --build
```

| Service | URL |
| --- | --- |
| Frontend (nginx → backend proxy) | http://localhost:3000 |
| Backend API | http://localhost:8080 |
| Health check | http://localhost:8080/actuator/health |
| PostgreSQL | localhost:5432 |
| Redis | localhost:6379 |
| Kafka (external listener) | localhost:9092 |

Inside Compose the backend connects to Kafka through the internal listener (`kafka:29092`); host tools use `localhost:9092`.

Stop with `docker compose down` (add `-v` to remove volumes).

---

## API Reference (summary)

| Method | Path | Auth | Description |
| --- | --- | --- | --- |
| POST | `/api/auth/register` | public | Create a customer account → `201` with JWT + user |
| POST | `/api/auth/login` | public | Sign in → JWT + user |
| GET | `/api/auth/me` | user | Current user profile |
| GET | `/api/products` | user | Active products (Redis-cached, 60 s) |
| GET | `/api/products/{id}` | user | Single active product |
| GET | `/api/cart` | user | Current cart with totals |
| POST | `/api/cart/items` | user | Add `{ "productId": "...", "quantity": 1 }` (merges with existing line) |
| PATCH | `/api/cart/items/{itemId}` | user | Update line quantity `{ "quantity": 2 }` |
| DELETE | `/api/cart/items/{itemId}` | user | Remove a line |
| DELETE | `/api/cart` | user | Clear the cart |
| POST | `/api/orders` | user + `Idempotency-Key` header | Checkout `{ "shippingAddress": "..." }` → `201` (or `200` on replay) with order detail |
| GET | `/api/orders` | user | Own orders, newest first |
| GET | `/api/orders/{id}` | user (owner) | Order detail with items, status history and payment |
| POST | `/api/orders/{id}/cancel` | user (owner) | Cancel while `CREATED` or `INVENTORY_RESERVED` |
| GET | `/api/admin/stats` | admin | Dashboard aggregates |
| GET | `/api/admin/products` | admin | All products (including hidden) |
| POST | `/api/admin/products` | admin | Create product → `201` |
| PUT | `/api/admin/products/{id}` | admin | Update product |
| PATCH | `/api/admin/products/{id}/stock` | admin | Set stock `{ "stockQuantity": 10 }` |
| GET | `/api/admin/orders` | admin | All orders |
| GET | `/api/admin/orders/{id}` | admin | Any order detail |
| PATCH | `/api/admin/orders/{id}/status` | admin | Mark `SHIPPED` or `DELIVERED` |
| GET | `/api/admin/dead-letters` | admin | Dead-lettered records, newest first |
| GET | `/actuator/health` | public | Health probe |

Error responses are JSON: `{ "error": "...", "status": 422, "timestamp": "..." }` (validation errors add `fieldErrors`).

---

## Configuration Reference

All configuration is environment-driven (see `.env.example` and `backend/src/main/resources/application.yml`).

| Variable | Required | Default | Purpose |
| --- | --- | --- | --- |
| `POSTGRES_DB` / `POSTGRES_USER` / `POSTGRES_PASSWORD` | yes (password) | `queuecart` / `queuecart` / — | Database credentials (Compose) |
| `SPRING_DATASOURCE_URL` / `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD` | local runs | `jdbc:postgresql://localhost:5432/queuecart` / `queuecart` / — | Datasource overrides |
| `SPRING_DATA_REDIS_HOST` / `SPRING_DATA_REDIS_PORT` | no | `localhost` / `6379` | Redis connection (compose sets host `redis`) |
| `REDIS_PASSWORD` | no | blank | Reserved for a password-protected Redis; Compose runs Redis without auth by default |
| `JWT_SECRET` | yes | — | HS256 key, at least 32 bytes |
| `JWT_EXPIRATION_MS` | no | `86400000` | Session token lifetime (24 h) |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` | no / yes for admin | `admin@queuecart.dev` / — | Admin account created or updated at startup (skipped when password is blank) |
| `KAFKA_BOOTSTRAP_SERVERS` | no | `localhost:9092` | Kafka bootstrap servers (compose sets `kafka:29092`) |
| `KAFKA_TOPIC_PARTITIONS` | no | `3` | Partition count for created topics |
| `KAFKA_TOPIC_REPLICAS` | no | `1` | Replication factor for created topics |
| `OUTBOX_POLL_INTERVAL_MS` | no | `1000` | Outbox publisher poll interval |
| `OUTBOX_BATCH_SIZE` | no | `50` | Maximum outbox rows published per poll |
| `KAFKA_CONSUMER_RETRY_INTERVAL_MS` | no | `1000` | Fixed backoff between consumer retries (minimum 100) |
| `KAFKA_CONSUMER_RETRY_ATTEMPTS` | no | `3` | Retries before a record is dead-lettered |
| `PAYMENT_SUCCESS_RATE` | no | `1.0` | Probability (0–1) that a simulated payment succeeds |
| `PAYMENT_MAX_AMOUNT` | no | `0` | Orders above this amount are always declined (`0` = no limit) |
| `CORS_ALLOWED_ORIGINS` | no | `http://localhost:5173` | Comma-separated allowed origins (compose default adds `http://localhost:3000`) |
| `SERVER_PORT` | no | `8080` | Backend HTTP port |
| `VITE_API_URL` | no | `/api` | Frontend API base URL |

---

## Project Status / Roadmap

### Completed (this scaffold)

- [x] Spring Boot 3.4 / Java 21 backend, Flyway schema (`V1__init.sql`), JPA entities and repositories
- [x] JWT authentication with customer/admin roles and environment-driven admin bootstrap
- [x] Product catalogue with Redis cache-aside layer and cache eviction on admin writes; demo product seeder
- [x] Per-user cart with stock validation and quantity limits
- [x] Idempotent checkout (`Idempotency-Key`) persisting order, lines, history and outbox event atomically
- [x] Transactional outbox with scheduled publisher, retry attempts and `PUBLISHED`/`FAILED` tracking
- [x] Kafka consumers for inventory reservation/release, simulated payment, order confirmation/cancellation and order cancellation compensation
- [x] Inbox de-duplication (`processed_events`) and pessimistic stock locking (`SELECT … FOR UPDATE`) in deterministic order
- [x] Retry + dead-letter topic (`order.dead-letter`) and persistent dead-letter records exposed to admins
- [x] Order state machine with lenient/strict transitions, status history timeline and customer/admin actions
- [x] Admin dashboard stats, product management, low-inventory alerts, stock updates, order fulfilment and dead-letter view
- [x] React 18 + Vite frontend covering login, register, catalogue, cart/checkout, orders, order detail (auto-polling timeline) and admin console
- [x] Docker Compose stack (PostgreSQL, Redis, Kafka KRaft, backend, nginx-served frontend) and `.env.example`
- [x] Backend unit tests for the state machine and event parser (`OrderStateMachineTest`, `EventParserTest`)
- [x] Frontend production build verified (`npm run build`)
- [ ] **Not verified in this environment:** Docker image builds and a live end-to-end run against Kafka/PostgreSQL/Redis have not been executed here. Verified locally: `mvn package` (10 tests pass) and `npm run build`.

### Planned / Next

- [ ] Integration tests with Testcontainers for PostgreSQL and Kafka covering the full saga, compensation paths and dead-letter handling
- [ ] Replace the simulated payment with a real provider (e.g. Stripe) and webhooks for asynchronous confirmation
- [ ] Reservation expiry (timeout) for orders stuck before payment, and an operator endpoint to replay or discard dead-lettered records
- [ ] Kafka schema registry / Avro (or JSON Schema) for versioned event contracts, plus an event catalogue document
- [ ] Order tracking fields (carrier, tracking number) and email notifications on confirmation/shipment/cancellation
- [ ] Pagination, search and server-side filtering for products, orders and dead letters
- [ ] Redis-backed rate limiting on auth and checkout; refresh tokens and logout/denylist for JWTs
- [ ] Product images, categories management and multi-currency pricing
- [ ] Observability: Micrometer metrics (outbox lag, consumer lag, dead-letter count), structured JSON logs, distributed tracing across Kafka hops
- [ ] OpenAPI/Swagger documentation, CI workflow (build, test, frontend build) and Kubernetes manifests
- [ ] Frontend component tests (Vitest + Testing Library) and Playwright end-to-end smoke test of the checkout flow
