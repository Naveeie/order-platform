ALTER TABLE orders
    ADD COLUMN idempotency_key    VARCHAR(255),
    ADD COLUMN request_fingerprint VARCHAR(255);

-- One order per (owner, key). NULLs are allowed to repeat, so orders without a key are not affected.
CREATE UNIQUE INDEX uk_orders_owner_idempotency_key ON orders (owner_id, idempotency_key);
