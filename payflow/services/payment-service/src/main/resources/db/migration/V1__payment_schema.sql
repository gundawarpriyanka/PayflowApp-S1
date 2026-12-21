-- PayFlow payment-service schema. Money is integer paise (BIGINT). Timestamps are timestamptz (UTC).

CREATE TABLE payments (
    payment_id           varchar(20)   PRIMARY KEY,               -- PAY- + 12 random upper alnum
    merchant_id          varchar(32)   NOT NULL,
    order_id             varchar(64)   NOT NULL,
    customer_ref         varchar(64)   NOT NULL,
    amount               bigint        NOT NULL CHECK (amount > 0),
    currency             varchar(3)    NOT NULL,
    description          varchar(500),
    status               varchar(32)   NOT NULL CHECK (status IN ('CREATED','REQUIRES_PAYMENT_METHOD','PROCESSING','PENDING','SUCCEEDED','FAILED','CANCELLED')),
    cancellation_reason  varchar(64),
    failure_code         varchar(64),
    failure_message      varchar(255),
    return_url           varchar(2048) NOT NULL,
    cancel_url           varchar(2048) NOT NULL,
    metadata             jsonb,
    checkout_token_hash  varchar(64)   NOT NULL UNIQUE,           -- SHA-256 hex of the opaque checkout token; token itself never stored
    expires_at           timestamptz   NOT NULL,
    payment_method       varchar(20)   CHECK (payment_method IN ('UPI','CARD','NETBANKING')),
    fraud_assessment_id  varchar(32),
    fraud_decision       varchar(10)   CHECK (fraud_decision IN ('ALLOW','REVIEW','BLOCK')),
    fraud_reason         varchar(500),
    risk_score           integer,
    risk_level           varchar(10),
    fraud_status         varchar(10)   NOT NULL DEFAULT 'NONE' CHECK (fraud_status IN ('NONE','HELD','APPROVED','REJECTED')),
    version              integer       NOT NULL DEFAULT 0,        -- optimistic locking
    created_at           timestamptz   NOT NULL,
    updated_at           timestamptz   NOT NULL,
    succeeded_at         timestamptz
);
CREATE UNIQUE INDEX ux_payments_order_succeeded ON payments (merchant_id, order_id) WHERE status = 'SUCCEEDED';
CREATE INDEX ix_payments_merchant_created ON payments (merchant_id, created_at DESC);
CREATE INDEX ix_payments_customer ON payments (merchant_id, customer_ref);
CREATE INDEX ix_payments_status_expires ON payments (status, expires_at);

CREATE TABLE payment_attempts (
    txn_id             varchar(20)  PRIMARY KEY,                  -- TXN- + 12
    payment_id         varchar(20)  NOT NULL REFERENCES payments(payment_id),
    merchant_id        varchar(32)  NOT NULL,
    customer_ref       varchar(64)  NOT NULL,
    amount             bigint       NOT NULL CHECK (amount > 0),
    currency           varchar(3)   NOT NULL,
    payment_method     varchar(20)  NOT NULL CHECK (payment_method IN ('UPI','CARD','NETBANKING')),
    method_detail      varchar(100) NOT NULL,                     -- masked only (e.g. '•••• 4242'); never a full card number
    simulated_outcome  varchar(20)  NOT NULL,
    status             varchar(20)  NOT NULL CHECK (status IN ('SUCCEEDED','FAILED','PENDING','CANCELLED')),
    failure_code       varchar(64),
    created_at         timestamptz  NOT NULL,
    completed_at       timestamptz
);
CREATE INDEX ix_attempts_payment ON payment_attempts (payment_id);
CREATE INDEX ix_attempts_merchant_created ON payment_attempts (merchant_id, created_at DESC);

CREATE TABLE payment_status_history (
    id           bigserial    PRIMARY KEY,
    payment_id   varchar(20)  NOT NULL REFERENCES payments(payment_id),
    from_status  varchar(32),
    to_status    varchar(32)  NOT NULL,
    reason       varchar(500),
    actor        varchar(20)  NOT NULL CHECK (actor IN ('SYSTEM','CUSTOMER','MERCHANT','ADMIN','RECONCILER')),
    created_at   timestamptz  NOT NULL
);
CREATE INDEX ix_history_payment ON payment_status_history (payment_id, id);
CREATE INDEX ix_history_to_status_created ON payment_status_history (to_status, created_at);

CREATE TABLE idempotency_records (
    id               bigserial    PRIMARY KEY,
    merchant_id      varchar(32)  NOT NULL,
    idempotency_key  varchar(255) NOT NULL,
    request_hash     varchar(64)  NOT NULL,
    payment_id       varchar(20),
    response_status  integer      NOT NULL,
    response_body    jsonb        NOT NULL,                       -- checkout_url is NOT stored (token is secret)
    created_at       timestamptz  NOT NULL,
    CONSTRAINT uq_idempotency UNIQUE (merchant_id, idempotency_key)
);

CREATE TABLE outbox_events (
    id                  uuid          PRIMARY KEY,
    event_id            uuid          NOT NULL,
    event_type          varchar(40)   NOT NULL,
    destination         varchar(10)   NOT NULL CHECK (destination IN ('LEDGER','ANALYTICS','WEBHOOK')),
    target_endpoint_id  varchar(64),                              -- WEBHOOK only: NULL = fan-out row, else one merchant endpoint
    merchant_id         varchar(32)   NOT NULL,
    payment_id          varchar(20)   NOT NULL,
    payload             jsonb         NOT NULL,
    status              varchar(10)   NOT NULL CHECK (status IN ('PENDING','DELIVERED','FAILED','DEAD')),
    attempts            integer       NOT NULL DEFAULT 0,
    next_attempt_at     timestamptz   NOT NULL,
    last_error          varchar(1000),
    created_at          timestamptz   NOT NULL,
    delivered_at        timestamptz
);
CREATE INDEX ix_outbox_due ON outbox_events (status, next_attempt_at) WHERE status IN ('PENDING','FAILED');
CREATE INDEX ix_outbox_payment ON outbox_events (payment_id);
