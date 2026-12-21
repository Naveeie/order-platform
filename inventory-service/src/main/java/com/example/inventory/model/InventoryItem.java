package com.example.inventory.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "inventory_items")
public class InventoryItem {

    @Id
    private String sku;

    @Column(nullable = false)
    private int quantity;

    // Default 0 lets ddl-auto add this column to tables that already have rows.
    @Column(nullable = false, columnDefinition = "integer not null default 0")
    private int priceCents;

    protected InventoryItem() {
    }

    public InventoryItem(String sku, int quantity, int priceCents) {
        this.sku = sku;
        this.quantity = quantity;
        this.priceCents = priceCents;
    }

    public String getSku() {
        return sku;
    }

    public int getQuantity() {
        return quantity;
    }

    public int getPriceCents() {
        return priceCents;
    }

    public void update(int quantity, int priceCents) {
        this.quantity = quantity;
        this.priceCents = priceCents;
    }
}
