CREATE TABLE reservations (
    idempotency_key VARCHAR(255) PRIMARY KEY,
    sku             VARCHAR(255) NOT NULL,
    quantity        INTEGER NOT NULL,
    created_at      TIMESTAMP(6) WITH TIME ZONE NOT NULL
);
