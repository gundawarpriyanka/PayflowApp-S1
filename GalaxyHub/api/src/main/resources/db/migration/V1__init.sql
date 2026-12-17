-- GalaxyHub schema (PostgreSQL 17, schema "shop")
CREATE SEQUENCE customer_ref_seq START WITH 1;
CREATE SEQUENCE order_number_seq START WITH 10001;

CREATE TABLE customers (
    id              uuid PRIMARY KEY,
    customer_ref    varchar(20)  NOT NULL UNIQUE,
    name            varchar(100) NOT NULL,
    email           varchar(254) NOT NULL UNIQUE,
    mobile          varchar(15),
    password_hash   varchar(100) NOT NULL,
    address_line1   varchar(200),
    address_line2   varchar(200),
    city            varchar(100),
    state           varchar(100),
    pincode         varchar(6),
    created_at      timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE products (
    id          bigserial PRIMARY KEY,
    slug        varchar(100) NOT NULL UNIQUE,
    name        varchar(150) NOT NULL,
    series      varchar(20)  NOT NULL CHECK (series IN ('Galaxy S', 'Galaxy Z')),
    tagline     varchar(255),
    description text,
    highlights  jsonb        NOT NULL DEFAULT '[]'::jsonb,
    sort_order  integer      NOT NULL DEFAULT 0,
    active      boolean      NOT NULL DEFAULT true
);

CREATE TABLE product_variants (
    sku         varchar(64)  PRIMARY KEY,
    product_id  bigint       NOT NULL REFERENCES products(id),
    colour      varchar(60)  NOT NULL,
    colour_hex  varchar(7)   NOT NULL,
    storage     varchar(20)  NOT NULL,
    price       bigint       NOT NULL CHECK (price > 0),
    stock       integer      NOT NULL CHECK (stock >= 0),
    image       varchar(255) NOT NULL,
    active      boolean      NOT NULL DEFAULT true
);
CREATE INDEX ix_variants_product ON product_variants(product_id);

CREATE TABLE carts (
    customer_id uuid PRIMARY KEY REFERENCES customers(id) ON DELETE CASCADE,
    updated_at  timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE cart_items (
    customer_id uuid        NOT NULL REFERENCES carts(customer_id) ON DELETE CASCADE,
    sku         varchar(64) NOT NULL REFERENCES product_variants(sku),
    quantity    integer     NOT NULL CHECK (quantity BETWEEN 1 AND 5),
    added_at    timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (customer_id, sku)
);

CREATE TABLE orders (
    order_id                varchar(20)  PRIMARY KEY,
    customer_id             uuid         NOT NULL REFERENCES customers(id),
    status                  varchar(20)  NOT NULL CHECK (status IN ('PENDING_PAYMENT','PAID','PAYMENT_FAILED','CANCELLED','EXPIRED')),
    total                   bigint       NOT NULL CHECK (total > 0),
    currency                varchar(3)   NOT NULL DEFAULT 'INR',
    shipping_name           varchar(100) NOT NULL,
    shipping_mobile         varchar(15)  NOT NULL,
    shipping_address_line1  varchar(200) NOT NULL,
    shipping_address_line2  varchar(200),
    shipping_city           varchar(100) NOT NULL,
    shipping_state          varchar(100) NOT NULL,
    shipping_pincode        varchar(6)   NOT NULL,
    payflow_payment_id      varchar(40),
    payment_status          varchar(40),
    payment_failure_message varchar(500),
    checkout_url            varchar(500),
    payment_attempts        integer      NOT NULL DEFAULT 0,
    created_at              timestamptz  NOT NULL DEFAULT now(),
    paid_at                 timestamptz,
    updated_at              timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX ix_orders_customer ON orders(customer_id, created_at DESC);
CREATE INDEX ix_orders_status ON orders(status);
CREATE UNIQUE INDEX ux_orders_payflow_payment ON orders(payflow_payment_id) WHERE payflow_payment_id IS NOT NULL;

CREATE TABLE order_items (
    id           bigserial    PRIMARY KEY,
    order_id     varchar(20)  NOT NULL REFERENCES orders(order_id) ON DELETE CASCADE,
    sku          varchar(64)  NOT NULL,
    product_name varchar(150) NOT NULL,
    colour       varchar(60)  NOT NULL,
    storage      varchar(20)  NOT NULL,
    image        varchar(255),
    unit_price   bigint       NOT NULL CHECK (unit_price > 0),
    quantity     integer      NOT NULL CHECK (quantity BETWEEN 1 AND 5),
    line_total   bigint       NOT NULL CHECK (line_total > 0)
);
CREATE INDEX ix_order_items_order ON order_items(order_id);

CREATE TABLE stock_reservations (
    id          bigserial    PRIMARY KEY,
    order_id    varchar(20)  NOT NULL REFERENCES orders(order_id) ON DELETE CASCADE,
    sku         varchar(64)  NOT NULL,
    quantity    integer      NOT NULL CHECK (quantity > 0),
    status      varchar(10)  NOT NULL CHECK (status IN ('ACTIVE','CONSUMED','RELEASED')),
    expires_at  timestamptz  NOT NULL,
    created_at  timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX ix_reservations_active ON stock_reservations(status, expires_at);
CREATE INDEX ix_reservations_order ON stock_reservations(order_id);

CREATE TABLE processed_webhook_events (
    event_id    varchar(100) PRIMARY KEY,
    event_type  varchar(60),
    received_at timestamptz  NOT NULL DEFAULT now()
);
