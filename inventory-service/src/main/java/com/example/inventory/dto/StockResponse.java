package com.example.inventory.dto;

import com.example.inventory.model.InventoryItem;

public record StockResponse(String sku, int quantity, int priceCents) {

    public static StockResponse from(InventoryItem item) {
        return new StockResponse(item.getSku(), item.getQuantity(), item.getPriceCents());
    }
}
