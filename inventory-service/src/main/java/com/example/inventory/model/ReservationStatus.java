package com.example.inventory.model;

public enum ReservationStatus {
    /** Stock is held and will be released when the hold expires, unless it is confirmed first. */
    HELD,
    /** Stock is permanently reserved for an order. */
    CONFIRMED,
    /** The hold expired and its stock went back to inventory. */
    RELEASED
}
