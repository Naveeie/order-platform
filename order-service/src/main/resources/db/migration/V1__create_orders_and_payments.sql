CREATE TABLE orders (
    id          UUID PRIMARY KEY,
    owner_id    VARCHAR(255) NOT NULL,
    sku         VARCHAR(255) NOT NULL,
    quantity    INTEGER NOT NULL,
    total_cents BIGINT NOT NULL DEFAULT 0,
    status      VARCHAR(255) NOT NULL,
    created_at  TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

CREATE TABLE payments (
    id                UUID PRIMARY KEY,
    order_id          UUID NOT NULL,
    owner_id          VARCHAR(255) NOT NULL,
    amount_cents      BIGINT NOT NULL,
    status            VARCHAR(255) NOT NULL,
    idempotency_key   VARCHAR(255) UNIQUE,
    gateway_reference VARCHAR(255),
    created_at        TIMESTAMP(6) WITH TIME ZONE NOT NULL
);
