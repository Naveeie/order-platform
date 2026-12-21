CREATE TABLE inventory_items (
    sku         VARCHAR(255) PRIMARY KEY,
    quantity    INTEGER NOT NULL,
    price_cents INTEGER NOT NULL DEFAULT 0
);
