package com.example.order.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

// Named "orders" because "order" is a reserved word in SQL.
@Entity
@Table(name = "orders")
public class Order {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(nullable = false)
    private String ownerId;

    @Column(nullable = false)
    private String sku;

    @Column(nullable = false)
    private int quantity;

    // Price is captured when the order is placed, so later price changes don't affect it.
    @Column(nullable = false, columnDefinition = "bigint not null default 0")
    private long totalCents;

    // Client-supplied Idempotency-Key for this checkout attempt. Cleared after the retention window.
    private String idempotencyKey;

    // "sku:quantity" of the request that created the order. A reused key with a different body is rejected.
    private String requestFingerprint;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus status = OrderStatus.PENDING;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    protected Order() {
    }

    public Order(String ownerId, String sku, int quantity, long totalCents) {
        this.ownerId = ownerId;
        this.sku = sku;
        this.quantity = quantity;
        this.totalCents = totalCents;
    }

    public Order(String ownerId, String sku, int quantity, long totalCents, String idempotencyKey,
                 String requestFingerprint) {
        this(ownerId, sku, quantity, totalCents);
        this.idempotencyKey = idempotencyKey;
        this.requestFingerprint = requestFingerprint;
    }

    public long getTotalCents() {
        return totalCents;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestFingerprint() {
        return requestFingerprint;
    }

    public UUID getId() {
        return id;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public String getSku() {
        return sku;
    }

    public int getQuantity() {
        return quantity;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public void setStatus(OrderStatus status) {
        this.status = status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
