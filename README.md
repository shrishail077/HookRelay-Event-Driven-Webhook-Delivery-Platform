# HookRelay – Event-Driven Webhook Delivery Platform

HookRelay is a modular monolithic Spring Boot backend for registering webhook endpoints, ingesting business events reliably using the Transactional Outbox pattern, dispatching deliveries asynchronously via Apache Kafka and a bounded worker thread pool, signing payloads with HMAC-SHA256, and managing automatic exponential-backoff retries and full delivery attempt history in PostgreSQL.

---

## 1. Project Overview & Business Problem

Modern backend systems need to notify external customer applications when domain events occur (for example, `ORDER_CREATED` or `PAYMENT_COMPLETED`). Sending synchronous HTTP requests directly inside a business transaction introduces tight coupling, latency spikes, and lost notifications when downstream receivers fail or time out.

HookRelay solves this by decoupling event ingestion from outbound HTTP delivery:

- **Reliable ingestion**: Events and outbox records are persisted atomically in a single PostgreSQL transaction.
- **Asynchronous fan-out**: Kafka decouples event ingestion from endpoint matching and HTTP delivery execution.
- **Resilience**: Bounded thread pools, configurable HTTP timeouts, exponential backoff retries, and manual replay keep transient downstream outages from causing dropped webhooks.
- **Observability & Auditability**: Every delivery attempt (request/response timestamps, HTTP status, truncated response body, duration, and error message) is recorded in PostgreSQL.

---

## 2. Core Features

- **Webhook Endpoint Management**: Register, list (with pagination/filtering), inspect, update, and soft-deactivate webhook subscriptions (`POST/GET/PUT/DELETE /api/webhooks`).
- **Event Validation & Ingestion**: Strategy/Registry-based payload validation per event type (`OrderEventHandler`, `PaymentEventHandler`), optional `idempotencyKey` deduplication, and atomic event + outbox persistence (`POST/GET /api/events`).
- **Transactional Outbox Publisher**: Scheduled poller (`OutboxPublisher`) publishes `PENDING` outbox messages to Kafka (`hookrelay.events`) and tracks publish retries/failures.
- **Idempotent Delivery Creation**: `EventConsumer` matches active subscribed endpoints and creates `webhook_deliveries` rows guarded by a unique constraint on `(event_id, endpoint_id)`.
- **Signed Outbound HTTP Delivery**: `WebhookHttpClient` posts payloads via Java 17 `HttpClient` with `X-HookRelay-Signature` (`sha256=...` HMAC-SHA256 over `<timestamp>.<payload>`), `X-HookRelay-Timestamp`, `X-HookRelay-Event-Id`, `X-HookRelay-Delivery-Id`, `X-HookRelay-Event-Type`, and `Idempotency-Key`.
- **Concurrency-Safe Worker Execution**: `DeliveryWorker` executes tasks on a bounded `ThreadPoolTaskExecutor`, and `DeliveryStateService.claimForProcessing` performs an atomic conditional SQL update to prevent two workers from delivering the same record concurrently.
- **Automatic & Manual Retries**: `HttpErrorClassifier` distinguishes transient failures (timeouts, network errors, `408`, `429`, `5xx`) from permanent `4xx` errors; `ExponentialBackoffRetryStrategy` schedules `next_retry_at`; `RetryScheduler` re-queues due retries; `POST /api/deliveries/{id}/retry` supports manual replay.
- **Delivery History & API Docs**: Query deliveries and per-attempt logs (`GET /api/deliveries`, `GET /api/deliveries/{id}/attempts`) and explore APIs via Swagger UI (`/swagger-ui.html`).

---

## 3. Technology Stack

| Layer | Technology |
|---|---|
| Language & Runtime | Java 17 |
| Application Framework | Spring Boot 3.3.5 (Spring MVC, Spring Data JPA, Spring Scheduling) |
| Persistence & Migrations | PostgreSQL 16, Hibernate, Flyway |
| Messaging | Apache Kafka 3.7 (KRaft mode), Spring Kafka |
| Concurrency & HTTP | `ThreadPoolTaskExecutor`, `java.net.http.HttpClient` |
| API Documentation | Springdoc OpenAPI / Swagger UI |
| Testing | JUnit 5, Mockito, MockMvc, EmbeddedKafka, H2 (PostgreSQL mode), JDK `HttpServer` |
| Build & DevOps | Maven, Docker, Docker Compose, Jenkins |

---

## 4. Architecture & Simple Workflow

HookRelay uses a **modular monolithic architecture** organized by technical and domain responsibility under `com.hookrelay`.

### Simple Event Delivery Workflow

```text
External App
   |  POST /api/events
   v
EventController -> EventService -> PostgreSQL (webhook_events + outbox_messages)
                                       |
                                       v (OutboxPublisher @Scheduled)
                                 Kafka: hookrelay.events
                                       |
                                       v (EventConsumer)
                                 PostgreSQL (webhook_deliveries)
                                       |
                                       v
                                 Kafka: hookrelay.deliveries
                                       |
                                       v (DeliveryConsumer -> DeliveryWorker ThreadPool)
                                 DeliveryProcessor -> WebhookHttpClient (HMAC-SHA256 POST)
                                       |
                                       +--> 2xx -> DELIVERED (+ DeliveryAttempt)
                                       |
                                       +--> 4xx -> FAILED (+ DeliveryAttempt)
                                       |
                                       +--> 5xx / 408 / 429 / Timeout
                                               |
                                               v (attempts < maxAttempts)
                                        RETRY_SCHEDULED (next_retry_at saved)
                                               |
                                               v (RetryScheduler @Scheduled)
                                        Kafka: hookrelay.deliveries -> Retry Delivery
```

### High-Level Design (HLD)

1. **Ingress API Layer (`controller`)**: Exposes REST endpoints for webhook registration, event publishing, and delivery/attempt querying with bean validation and centralized error handling.
2. **Ingestion & Outbox Layer (`service`, `outbox`)**: Validates events via `EventHandlerRegistry`, persists events and outbox rows in the same ACID transaction, and relays pending outbox messages to Kafka.
3. **Matching & Fan-Out Layer (`kafka`)**: `EventConsumer` consumes `hookrelay.events`, queries active endpoints subscribed to the event type, creates unique `WebhookDelivery` rows, and enqueues delivery IDs onto `hookrelay.deliveries`.
4. **Delivery & Retry Layer (`delivery`, `retry`, `scheduler`)**: `DeliveryConsumer` submits delivery IDs to a bounded `ThreadPoolTaskExecutor`. Workers atomically claim deliveries, sign and send HTTP requests, record `DeliveryAttempt` rows, and schedule retries or mark deliveries `DELIVERED` / `FAILED`.

### Low-Level Design (LLD)

- **Design Patterns Used**:
  - **Strategy Pattern**: `RetryBackoffStrategy` (`ExponentialBackoffRetryStrategy`) allows swapping backoff algorithms cleanly.
  - **Registry / Handler Pattern**: `EventHandler` implementations (`OrderEventHandler`, `PaymentEventHandler`) register supported `EventType`s in `EventHandlerRegistry` for payload validation.
  - **Transactional Outbox Pattern**: `EventService` + `OutboxPublisher` guarantee no lost Kafka events on application crash or broker downtime.
- **Package Structure**:
  - `com.hookrelay.config` – `HookRelayProperties`, `AsyncConfig` (thread pool + `HttpClient`), `KafkaTopicConfig`, `OpenApiConfig`
  - `com.hookrelay.controller` – `WebhookEndpointController`, `EventController`, `DeliveryController`
  - `com.hookrelay.dto` – Request/response Java records and `PagedResponse`
  - `com.hookrelay.entity` & `enums` – JPA entities, `BaseEntity`, state enums (`DeliveryStatus`, `EventType`, `OutboxStatus`)
  - `com.hookrelay.exception` – `GlobalExceptionHandler` and domain exceptions
  - `com.hookrelay.repository` – Spring Data JPA repositories and atomic state-claim query
  - `com.hookrelay.service` & `service.handler` – Endpoint, event, and delivery services + event validation handlers
  - `com.hookrelay.outbox` – `OutboxPublisher`
  - `com.hookrelay.kafka` – `EventConsumer`, `DeliveryConsumer`, `DeliveryCreationService`, Kafka message records
  - `com.hookrelay.delivery` – `DeliveryWorker`, `DeliveryProcessor`, `DeliveryStateService`, `WebhookHttpClient`
  - `com.hookrelay.retry` & `scheduler` – `HttpErrorClassifier`, `ExponentialBackoffRetryStrategy`, `RetryScheduler`
  - `com.hookrelay.security` & `util` – `HmacSigner`, `UrlValidator`, `JsonUtils`

---

## 5. Database Design & ER Diagram

### ER Diagram

```mermaid
erDiagram
    WEBHOOK_ENDPOINTS ||--o{ WEBHOOK_ENDPOINT_EVENTS : subscribes
    WEBHOOK_ENDPOINTS ||--o{ WEBHOOK_DELIVERIES : receives
    WEBHOOK_EVENTS ||--o{ WEBHOOK_DELIVERIES : fans_out_to
    WEBHOOK_DELIVERIES ||--o{ DELIVERY_ATTEMPTS : records

    WEBHOOK_ENDPOINTS {
        uuid id PK
        varchar name
        varchar url
        varchar secret_key
        boolean active
        timestamp created_at
        timestamp updated_at
    }

    WEBHOOK_ENDPOINT_EVENTS {
        uuid endpoint_id FK
        varchar event_type
    }

    WEBHOOK_EVENTS {
        uuid id PK
        varchar event_type
        varchar source
        varchar idempotency_key UK
        text payload
        timestamp created_at
        timestamp updated_at
    }

    OUTBOX_MESSAGES {
        uuid id PK
        varchar aggregate_type
        uuid aggregate_id
        varchar event_type
        varchar topic
        text payload
        varchar status
        int retry_count
        varchar error_message
        timestamp published_at
        timestamp created_at
        timestamp updated_at
    }

    WEBHOOK_DELIVERIES {
        uuid id PK
        uuid event_id FK
        uuid endpoint_id FK
        varchar status
        int attempt_count
        int max_attempts
        timestamp next_retry_at
        int last_http_status
        varchar last_error
        timestamp delivered_at
        timestamp created_at
        timestamp updated_at
    }

    DELIVERY_ATTEMPTS {
        uuid id PK
        uuid delivery_id FK
        uuid event_id
        uuid endpoint_id
        int attempt_number
        timestamp request_timestamp
        timestamp response_timestamp
        int http_status_code
        text response_body
        varchar error_description
        bigint duration_ms
        varchar delivery_status
        timestamp created_at
        timestamp updated_at
    }
```

### Schema Highlights (`V1__init_schema.sql`)

- **`webhook_endpoints` & `webhook_endpoint_events`**: Stores registered URLs, signing secrets, active flag, and unique `(endpoint_id, event_type)` subscriptions indexed by `active` and `event_type`.
- **`webhook_events`**: Persists immutable event payloads with a unique constraint on `idempotency_key` (`uq_webhook_events_idempotency_key`) and composite index `(event_type, created_at)`.
- **`outbox_messages`**: Stores pending Kafka payloads indexed by `(status, created_at)` and `aggregate_id`.
- **`webhook_deliveries`**: Enforces `UNIQUE (event_id, endpoint_id)` (`uq_webhook_delivery_event_endpoint`) to guarantee at most one delivery record per event-endpoint pair, plus index `(status, next_retry_at)` for retry polling.
- **`delivery_attempts`**: Stores every attempt with `UNIQUE (delivery_id, attempt_number)` (`uq_delivery_attempt_num`), timestamps, HTTP status, truncated response body, error details, and execution duration in milliseconds.

---

## 6. Reliability Concepts Explained

### Transactional Outbox Pattern
`EventService.publishEvent` runs inside a single `@Transactional` boundary: it flushes the `WebhookEvent` and saves an `OutboxMessage` (`status = PENDING`). If Kafka is temporarily down, the database transaction still commits safely. `OutboxPublisher` polls `PENDING` outbox records every 2 seconds (`hookrelay.outbox.poll-interval-ms`), sends them to Kafka, and marks them `PUBLISHED` (or `FAILED` after `max-retries`).

### Kafka Producer & Consumer Flow
- **Producer**: Configured with `acks=all`, `retries=3`, and `enable.idempotence=true` so messages are durably written without producer-side duplicates.
- **Consumer**: `enable-auto-commit=false` with `ack-mode=record`. `EventConsumer` listens to `hookrelay.events`, matches active endpoints, and uses `DeliveryCreationService.createDeliveryIfAbsent` to insert `WebhookDelivery` rows and emit `DeliveryTaskMessage` onto `hookrelay.deliveries`. `DeliveryConsumer` delegates incoming delivery IDs to `DeliveryWorker`.

### Webhook Delivery Lifecycle & Status Transitions
Valid statuses (`DeliveryStatus`):
- `PENDING` -> `PROCESSING`, `FAILED`
- `PROCESSING` -> `DELIVERED`, `RETRY_SCHEDULED`, `FAILED`
- `RETRY_SCHEDULED` -> `PROCESSING`, `PENDING`, `FAILED`
- `FAILED` -> `PENDING` (manual retry via `POST /api/deliveries/{id}/retry`)
- `DELIVERED` -> terminal state

### At-Least-Once Delivery Model & Idempotency
External HTTP calls cross a network boundary where a receiver may process a request and commit state, yet the TCP connection drops before the `200 OK` reaches HookRelay. Because distributed HTTP cannot achieve atomic two-phase commit with arbitrary external receivers, **exactly-once HTTP delivery is impossible**; HookRelay therefore guarantees **at-least-once delivery**:
1. **Producer-side event deduplication**: Optional `idempotencyKey` on `POST /api/events` returns the existing event instead of creating duplicates.
2. **Internal delivery deduplication**: `UNIQUE (event_id, endpoint_id)` prevents duplicate `webhook_deliveries` rows even if `EventConsumer` re-consumes an event.
3. **Worker concurrency control**: `WebhookDeliveryRepository.claimForProcessing` executes an atomic SQL `UPDATE` checking `status IN (PENDING, RETRY_SCHEDULED)` and `next_retry_at <= now` before moving the row to `PROCESSING`. Only the single winning worker sends the HTTP call.
4. **Receiver-side idempotency**: Every outbound POST includes `X-HookRelay-Delivery-Id` and `Idempotency-Key` (set to the delivery ID) plus `X-HookRelay-Event-Id`, enabling webhook consumers to deduplicate retried deliveries safely.

### Thread Pool Architecture
`AsyncConfig.deliveryExecutor` configures a bounded `ThreadPoolTaskExecutor`:
- `corePoolSize`: `4` (`HOOKRELAY_POOL_CORE_SIZE`)
- `maxPoolSize`: `16` (`HOOKRELAY_POOL_MAX_SIZE`)
- `queueCapacity`: `200` (`HOOKRELAY_POOL_QUEUE_CAPACITY`)
- `RejectedExecutionHandler`: `CallerRunsPolicy` applies natural backpressure to the Kafka listener thread when downstream endpoints slow down.
- Graceful shutdown waits up to 30 seconds for in-flight HTTP deliveries to finish.

### Retry Mechanism & Exponential Backoff
- **Retryable**: Network/connection errors, read timeouts, `408 Request Timeout`, `429 Too Many Requests`, and `5xx` server responses.
- **Non-retryable**: Other `4xx` client errors (e.g., `400`, `401`, `404`, `422`) immediately transition the delivery to `FAILED`.
- **Backoff Formula**: `min(maxDelaySeconds, baseDelaySeconds * multiplier^(attemptNumber - 1))`. With defaults (`base=10s`, `multiplier=2.0`, `max=600s`), retries occur after 10s, 20s, 40s, 80s, etc.
- **Scheduler**: `RetryScheduler` polls `RETRY_SCHEDULED` records where `next_retry_at <= now` and re-publishes their delivery IDs to `hookrelay.deliveries`.

### Error Handling & Security
- `GlobalExceptionHandler` returns structured `ApiErrorResponse` JSON (`400` validation/bad URL/invalid payload, `404` resource not found, `409` invalid delivery state for manual retry, `500` unexpected errors).
- `HmacSigner` generates `whsec_<48-hex>` secrets, masks secrets on `GET`/`PUT` responses (`whsec_****1234`), and computes `sha256=<hex>` using `HmacSHA256` over `<unix-epoch-seconds>.<json-payload>`.

---

## 7. REST API Documentation

Interactive Swagger UI is available when running:
- **Swagger UI**: `http://localhost:8080/swagger-ui.html`
- **OpenAPI Spec**: `http://localhost:8080/v3/api-docs`

### Endpoints Summary

| Resource | Method | Path | Description |
|---|---|---|---|
| Webhooks | `POST` | `/api/webhooks` | Register a webhook endpoint (`201 Created`) |
| Webhooks | `GET` | `/api/webhooks` | List endpoints (paginated; filters: `active`, `eventType`) |
| Webhooks | `GET` | `/api/webhooks/{id}` | Get endpoint details (secret masked) |
| Webhooks | `PUT` | `/api/webhooks/{id}` | Update endpoint URL, name, events, active status |
| Webhooks | `DELETE` | `/api/webhooks/{id}` | Deactivate endpoint (`204 No Content`) |
| Events | `POST` | `/api/events` | Publish an event (`202 Accepted`) |
| Events | `GET` | `/api/events` | List events (paginated; filter: `eventType`) |
| Events | `GET` | `/api/events/{id}` | Get event by ID |
| Deliveries | `GET` | `/api/deliveries` | List deliveries (filters: `status`, `eventType`, `endpointId`, `eventId`) |
| Deliveries | `GET` | `/api/deliveries/{id}` | Get delivery details |
| Deliveries | `GET` | `/api/deliveries/{id}/attempts` | Get ordered delivery attempt history |
| Deliveries | `POST` | `/api/deliveries/{id}/retry` | Manually retry a `FAILED` or `RETRY_SCHEDULED` delivery (`202 Accepted`) |

---

## 8. Setup, Docker & Testing Instructions

### Prerequisites
- Java 17
- Maven 3.9+
- Docker & Docker Compose (for PostgreSQL + Kafka KRaft stack)

### Option A: Run Entire Stack with Docker Compose

```bash
cp .env.example .env
docker compose up --build -d
```

This starts:
- **PostgreSQL 16** (`localhost:5432`)
- **Apache Kafka 3.7 (KRaft mode)** (`localhost:29092` from host, `kafka:9092` inside Docker)
- **HookRelay API** (`http://localhost:8080`)

Check container health and logs:
```bash
docker compose ps
docker compose logs -f hookrelay
```

Stop the stack:
```bash
docker compose down
```

### Option B: Run Locally with Maven (Dependencies in Docker)

Start only PostgreSQL and Kafka:
```bash
docker compose up -d postgres kafka
```

Run the Spring Boot application pointing to host-exposed Kafka (`localhost:29092`) and PostgreSQL (`localhost:5432`):
```bash
KAFKA_BOOTSTRAP_SERVERS=localhost:29092 mvn spring-boot:run
```

### Running Tests

Run all unit and integration tests (uses EmbeddedKafka, H2 in PostgreSQL mode with Flyway migrations, MockMvc, and JDK `HttpServer` mock webhook receiver — no external Docker/cloud resources required):

```bash
mvn test
```

Package executable JAR:
```bash
mvn clean package
```

---

## 9. Example End-to-End Execution

1. **Register a webhook endpoint** (for example, pointing to a local test receiver or `https://webhook.site/...`):
   ```bash
   curl -X POST http://localhost:8080/api/webhooks \
     -H "Content-Type: application/json" \
     -d '{
       "name": "Order Fulfillment Service",
       "url": "http://host.docker.internal:9000/webhook",
       "subscribedEvents": ["ORDER_CREATED", "ORDER_CANCELLED"]
     }'
   ```

2. **Publish an `ORDER_CREATED` event**:
   ```bash
   curl -X POST http://localhost:8080/api/events \
     -H "Content-Type: application/json" \
     -d '{
       "eventType": "ORDER_CREATED",
       "source": "checkout-service",
       "idempotencyKey": "ord-1001-created",
       "payload": {
         "orderId": "ORD-1001",
         "customerId": "CUST-42",
         "totalAmount": 149.99,
         "currency": "USD"
       }
     }'
   ```

3. **Check deliveries for the event**:
   ```bash
   curl "http://localhost:8080/api/deliveries?eventType=ORDER_CREATED"
   ```

4. **Inspect delivery attempt history**:
   ```bash
   curl "http://localhost:8080/api/deliveries/<DELIVERY_ID>/attempts"
   ```

5. **Trigger a manual retry if a delivery ended in `FAILED`**:
   ```bash
   curl -X POST "http://localhost:8080/api/deliveries/<DELIVERY_ID>/retry"
   ```

6. **Verify HMAC-SHA256 signature on the receiver**:
   Compute `HMAC-SHA256(secretKey, "<X-HookRelay-Timestamp>.<rawRequestBody>")`, hex-encode lowercase, prefix with `sha256=`, and compare in constant time against `X-HookRelay-Signature`.

---

## 10. CI/CD & AWS Deployment Guide

### Jenkins Pipeline
The included `Jenkinsfile` automates:
1. **Source Checkout**
2. **Maven Compilation** (`mvn -B clean compile test-compile`)
3. **Unit & Integration Testing** (`mvn -B test` + JUnit XML report publishing)
4. **Packaging** (`mvn -B package -DskipTests` + JAR archiving)

### AWS Deployment Architecture (Reference)
To deploy HookRelay on AWS without changing application code:
1. **Container Registry**: Build and push the Docker image from `Dockerfile` to **Amazon ECR**.
2. **Compute**: Run HookRelay as a **Spring Boot ECS Fargate service** behind an **Application Load Balancer (ALB)** with health checks targeting `/actuator/health`.
3. **Database**: Provision **Amazon RDS for PostgreSQL** (Multi-AZ for production) and inject `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, and `DB_PASSWORD` via **AWS Secrets Manager** / ECS task environment variables.
4. **Kafka**: Provision **Amazon MSK (Managed Streaming for Apache Kafka)** and set `KAFKA_BOOTSTRAP_SERVERS` to the MSK broker endpoints.
5. **Networking & Security**: Place ECS tasks, RDS, and MSK inside private VPC subnets, restrict ingress via Security Groups, and terminate TLS at the ALB using **AWS Certificate Manager (ACM)**.
