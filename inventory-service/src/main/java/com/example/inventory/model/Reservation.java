package com.example.inventory.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** One stock reservation, keyed by the caller's Idempotency-Key (the order id in order-service). */
@Entity
@Table(name = "reservations")
public class Reservation {

    @Id
    private String idempotencyKey;

    @Column(nullable = false)
    private String sku;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    protected Reservation() {
    }

    public Reservation(String idempotencyKey, String sku, int quantity) {
        this.idempotencyKey = idempotencyKey;
        this.sku = sku;
        this.quantity = quantity;
    }

    public boolean matches(String sku, int quantity) {
        return this.sku.equals(sku) && this.quantity == quantity;
    }
}
