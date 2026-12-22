package com.example.order.model;

public enum OrderStatus {
    PENDING,
    CONFIRMED,
    REJECTED,
    /** Still PENDING after the expiry window. Inventory releases its hold on its own. */
    EXPIRED,
    PAID
}
