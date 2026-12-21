package com.example.inventory.controller;

import com.example.inventory.dto.ReservationRequest;
import com.example.inventory.dto.StockResponse;
import com.example.inventory.dto.UpdateStockRequest;
import com.example.inventory.service.InventoryService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/inventory")
public class InventoryController {

    private final InventoryService inventory;

    public InventoryController(InventoryService inventory) {
        this.inventory = inventory;
    }

    @GetMapping("/{sku}")
    public StockResponse get(@PathVariable String sku) {
        return StockResponse.from(inventory.find(sku));
    }

    /** Admin only (enforced in SecurityConfig). Creates the SKU if it does not exist. */
    @PutMapping("/{sku}")
    public StockResponse update(@PathVariable String sku, @Valid @RequestBody UpdateStockRequest request) {
        return StockResponse.from(inventory.update(sku, request.quantity(), request.priceCents()));
    }

    /**
     * Idempotency-Key is required. order-service sends the order id. A repeat with the same key returns
     * 204 without reserving again.
     */
    @PostMapping("/{sku}/reservations")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reserve(@PathVariable String sku,
                        @RequestHeader("Idempotency-Key") String idempotencyKey,
                        @Valid @RequestBody ReservationRequest request) {
        inventory.reserve(sku, request.quantity(), idempotencyKey);
    }
}
