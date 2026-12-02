-- HookRelay PostgreSQL Initial Schema

CREATE TABLE webhook_endpoints (
    id UUID PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    url VARCHAR(1024) NOT NULL,
    secret_key VARCHAR(256) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_webhook_endpoints_active ON webhook_endpoints (active);

CREATE TABLE webhook_endpoint_events (
    endpoint_id UUID NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    CONSTRAINT fk_endpoint_events_endpoint FOREIGN KEY (endpoint_id)
        REFERENCES webhook_endpoints (id) ON DELETE CASCADE,
    CONSTRAINT uq_endpoint_event_type UNIQUE (endpoint_id, event_type)
);

CREATE INDEX idx_endpoint_events_type ON webhook_endpoint_events (event_type);

CREATE TABLE webhook_events (
    id UUID PRIMARY KEY,
    event_type VARCHAR(64) NOT NULL,
    source VARCHAR(120) NOT NULL,
    idempotency_key VARCHAR(128),
    payload TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uq_webhook_events_idempotency_key UNIQUE (idempotency_key)
);

CREATE INDEX idx_webhook_events_type_created ON webhook_events (event_type, created_at);

CREATE TABLE outbox_messages (
    id UUID PRIMARY KEY,
    aggregate_type VARCHAR(64) NOT NULL,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    topic VARCHAR(128) NOT NULL,
    payload TEXT NOT NULL,
    status VARCHAR(32) NOT NULL,
    retry_count INTEGER NOT NULL DEFAULT 0,
    error_message VARCHAR(1000),
    published_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_outbox_status_created ON outbox_messages (status, created_at);
CREATE INDEX idx_outbox_aggregate_id ON outbox_messages (aggregate_id);

CREATE TABLE webhook_deliveries (
    id UUID PRIMARY KEY,
    event_id UUID NOT NULL,
    endpoint_id UUID NOT NULL,
    status VARCHAR(32) NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL,
    next_retry_at TIMESTAMP,
    last_http_status INTEGER,
    last_error VARCHAR(2000),
    delivered_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_deliveries_event FOREIGN KEY (event_id) REFERENCES webhook_events (id),
    CONSTRAINT fk_deliveries_endpoint FOREIGN KEY (endpoint_id) REFERENCES webhook_endpoints (id),
    CONSTRAINT uq_webhook_delivery_event_endpoint UNIQUE (event_id, endpoint_id)
);

CREATE INDEX idx_deliveries_status_next_retry ON webhook_deliveries (status, next_retry_at);
CREATE INDEX idx_deliveries_event_id ON webhook_deliveries (event_id);
CREATE INDEX idx_deliveries_endpoint_id ON webhook_deliveries (endpoint_id);

CREATE TABLE delivery_attempts (
    id UUID PRIMARY KEY,
    delivery_id UUID NOT NULL,
    event_id UUID NOT NULL,
    endpoint_id UUID NOT NULL,
    attempt_number INTEGER NOT NULL,
    request_timestamp TIMESTAMP NOT NULL,
    response_timestamp TIMESTAMP,
    http_status_code INTEGER,
    response_body TEXT,
    error_description VARCHAR(2000),
    duration_ms BIGINT,
    delivery_status VARCHAR(32) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_attempts_delivery FOREIGN KEY (delivery_id) REFERENCES webhook_deliveries (id),
    CONSTRAINT uq_delivery_attempt_num UNIQUE (delivery_id, attempt_number)
);

CREATE INDEX idx_delivery_attempts_delivery_id ON delivery_attempts (delivery_id);
CREATE INDEX idx_delivery_attempts_event_id ON delivery_attempts (event_id);
CREATE INDEX idx_delivery_attempts_endpoint_id ON delivery_attempts (endpoint_id);
