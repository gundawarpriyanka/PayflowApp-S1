-- PayFlow merchant-service schema (schema "merchant", owned by role pf_merchant)

CREATE TABLE merchants (
    merchant_id              VARCHAR(12)  PRIMARY KEY,
    business_name            VARCHAR(200) NOT NULL,
    business_type            VARCHAR(100),
    owner_name               VARCHAR(200) NOT NULL,
    email                    VARCHAR(320) NOT NULL,
    mobile                   VARCHAR(20),
    website                  VARCHAR(500),
    country                  VARCHAR(60)  NOT NULL,
    default_currency         VARCHAR(3)   NOT NULL DEFAULT 'INR',
    status                   VARCHAR(30)  NOT NULL
        CHECK (status IN ('REGISTERED', 'PENDING_VERIFICATION', 'ACTIVE', 'SUSPENDED')),
    allowed_redirect_origins TEXT[]       NOT NULL DEFAULT '{}',
    created_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_merchants_status ON merchants (status);

CREATE TABLE users (
    id             UUID         PRIMARY KEY,
    email          VARCHAR(320) NOT NULL UNIQUE,
    password_hash  VARCHAR(100) NOT NULL,
    name           VARCHAR(200) NOT NULL,
    role           VARCHAR(20)  NOT NULL CHECK (role IN ('MERCHANT', 'ADMIN')),
    merchant_id    VARCHAR(12)  REFERENCES merchants (merchant_id),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_login_at  TIMESTAMPTZ,
    failed_logins  INTEGER      NOT NULL DEFAULT 0,
    locked_until   TIMESTAMPTZ,
    CONSTRAINT users_merchant_role_chk CHECK ((role = 'MERCHANT' AND merchant_id IS NOT NULL) OR (role = 'ADMIN' AND merchant_id IS NULL))
);
CREATE INDEX idx_users_merchant ON users (merchant_id);

CREATE TABLE email_verifications (
    token_hash   VARCHAR(64) PRIMARY KEY,
    merchant_id  VARCHAR(12) NOT NULL REFERENCES merchants (merchant_id),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at   TIMESTAMPTZ NOT NULL,
    used_at      TIMESTAMPTZ
);
CREATE INDEX idx_email_verifications_merchant ON email_verifications (merchant_id);

CREATE TABLE dev_mailbox (
    id          BIGSERIAL    PRIMARY KEY,
    to_email    VARCHAR(320) NOT NULL,
    subject     VARCHAR(300) NOT NULL,
    body        TEXT         NOT NULL,
    link        VARCHAR(1000),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_dev_mailbox_email ON dev_mailbox (to_email, created_at DESC);

CREATE TABLE api_keys (
    key_id             UUID         PRIMARY KEY,
    merchant_id        VARCHAR(12)  NOT NULL REFERENCES merchants (merchant_id),
    type               VARCHAR(20)  NOT NULL CHECK (type IN ('PUBLISHABLE', 'SECRET')),
    mode               VARCHAR(10)  NOT NULL DEFAULT 'TEST' CHECK (mode IN ('TEST')),
    prefix             VARCHAR(12)  NOT NULL,
    last4              VARCHAR(4)   NOT NULL,
    secret_hash        VARCHAR(64),
    publishable_value  VARCHAR(64),
    status             VARCHAR(20)  NOT NULL CHECK (status IN ('ACTIVE', 'REVOKED')),
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    revoked_at         TIMESTAMPTZ,
    last_used_at       TIMESTAMPTZ,
    CONSTRAINT api_keys_material_chk CHECK (
        (type = 'SECRET' AND secret_hash IS NOT NULL AND publishable_value IS NULL) OR
        (type = 'PUBLISHABLE' AND publishable_value IS NOT NULL AND secret_hash IS NULL))
);
CREATE INDEX idx_api_keys_prefix ON api_keys (prefix);
CREATE INDEX idx_api_keys_merchant ON api_keys (merchant_id);

CREATE TABLE webhook_endpoints (
    id                 UUID          PRIMARY KEY,
    merchant_id        VARCHAR(12)   NOT NULL REFERENCES merchants (merchant_id),
    url                VARCHAR(2048) NOT NULL,
    secret_ciphertext  TEXT          NOT NULL,
    status             VARCHAR(20)   NOT NULL CHECK (status IN ('ACTIVE', 'DISABLED')),
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_webhook_endpoints_merchant ON webhook_endpoints (merchant_id);

CREATE TABLE audit_log (
    id             BIGSERIAL    PRIMARY KEY,
    actor_user_id  UUID,
    actor_role     VARCHAR(30)  NOT NULL,
    merchant_id    VARCHAR(12),
    action         VARCHAR(50)  NOT NULL,
    details        JSONB        NOT NULL DEFAULT '{}'::jsonb,
    request_id     VARCHAR(100),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_log_merchant ON audit_log (merchant_id, created_at DESC);
CREATE INDEX idx_audit_log_action ON audit_log (action, created_at DESC);
