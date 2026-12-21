package com.example.order.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payments")
public class Payment {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(nullable = false)
    private UUID orderId;

    @Column(nullable = false)
    private String ownerId;

    @Column(nullable = false)
    private long amountCents;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    // Client-supplied key. Retrying with the same key returns the first result instead of charging again.
    @Column(unique = true)
    private String idempotencyKey;

    private String gatewayReference;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    protected Payment() {
    }

    public Payment(UUID orderId, String ownerId, long amountCents, PaymentStatus status,
                   String idempotencyKey, String gatewayReference) {
        this.orderId = orderId;
        this.ownerId = ownerId;
        this.amountCents = amountCents;
        this.status = status;
        this.idempotencyKey = idempotencyKey;
        this.gatewayReference = gatewayReference;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public long getAmountCents() {
        return amountCents;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public String getGatewayReference() {
        return gatewayReference;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
