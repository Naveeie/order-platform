package com.example.inventory.service;

import com.example.inventory.model.InventoryItem;
import com.example.inventory.repository.InventoryRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InventoryService {

    private final InventoryRepository inventory;

    public InventoryService(InventoryRepository inventory) {
        this.inventory = inventory;
    }

    @Transactional(readOnly = true)
    public InventoryItem find(String sku) {
        return inventory.findById(sku)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown SKU"));
    }

    @Transactional
    public InventoryItem update(String sku, int quantity, int priceCents) {
        InventoryItem item = inventory.findById(sku).orElseGet(() -> new InventoryItem(sku, 0, 0));
        item.update(quantity, priceCents);
        return inventory.save(item);
    }

    @Transactional
    public void reserve(String sku, int quantity) {
        if (inventory.decrementIfAvailable(sku, quantity) == 1) {
            return;
        }
        // Update matched nothing: either the SKU is unknown or stock is too low.
        find(sku);
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient stock");
    }
}
