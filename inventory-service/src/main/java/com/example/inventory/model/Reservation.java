package com.example.inventory.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Stock reserved for one order, keyed by its Idempotency-Key (the order id in order-service).
 * A HELD reservation is released once expiresAt passes. Confirming it makes it permanent.
 */
@Entity
@Table(name = "reservations")
public class Reservation {

    @Id
    private String idempotencyKey;

    @Column(nullable = false)
    private String sku;

    @Column(nullable = false)
    private int quantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReservationStatus status;

    // Set while HELD. Null once confirmed.
    private Instant expiresAt;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    protected Reservation() {
    }

    public Reservation(String idempotencyKey, String sku, int quantity, ReservationStatus status, Instant expiresAt) {
        this.idempotencyKey = idempotencyKey;
        this.sku = sku;
        this.quantity = quantity;
        this.status = status;
        this.expiresAt = expiresAt;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getSku() {
        return sku;
    }

    public int getQuantity() {
        return quantity;
    }

    public ReservationStatus getStatus() {
        return status;
    }

    public boolean matches(String sku, int quantity) {
        return this.sku.equals(sku) && this.quantity == quantity;
    }

    /** True when the reservation still counts: confirmed, or a hold that has not expired yet. */
    public boolean isUsable(Instant now) {
        return status == ReservationStatus.CONFIRMED
                || (status == ReservationStatus.HELD && expiresAt.isAfter(now));
    }
}
