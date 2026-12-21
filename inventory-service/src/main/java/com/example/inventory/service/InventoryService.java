package com.example.inventory.service;

import com.example.inventory.model.InventoryItem;
import com.example.inventory.model.Reservation;
import com.example.inventory.repository.InventoryRepository;
import com.example.inventory.repository.ReservationRepository;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InventoryService {

    private final InventoryRepository inventory;
    private final ReservationRepository reservations;
    private final TransactionTemplate transaction;

    public InventoryService(InventoryRepository inventory, ReservationRepository reservations,
                            PlatformTransactionManager transactions) {
        this.inventory = inventory;
        this.reservations = reservations;
        this.transaction = new TransactionTemplate(transactions);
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

    /**
     * Reserves stock at most once per idempotency key. A repeat with the same key and body succeeds
     * without touching stock, so a retry after a timeout cannot reserve twice.
     *
     * This method is not @Transactional. The transaction is opened explicitly so that the duplicate-key
     * catch runs after the failed transaction has rolled back.
     */
    public void reserve(String sku, int quantity, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key must be 1-255 characters");
        }
        try {
            transaction.executeWithoutResult(status -> reserveInTransaction(sku, quantity, idempotencyKey));
        } catch (DataIntegrityViolationException concurrentDuplicate) {
            // A concurrent request with the same key committed first. Its reservation stands, and this
            // transaction, including its stock decrement, was rolled back.
        }
    }

    private void reserveInTransaction(String sku, int quantity, String idempotencyKey) {
        Optional<Reservation> existing = reservations.findById(idempotencyKey);
        if (existing.isPresent()) {
            replay(existing.get(), sku, quantity);
            return;
        }

        if (inventory.decrementIfAvailable(sku, quantity) != 1) {
            // Stock may have been taken by a concurrent request with this same key. Its committed
            // reservation counts as success, so check before reporting a conflict.
            Optional<Reservation> committed = reservations.findById(idempotencyKey);
            if (committed.isPresent()) {
                replay(committed.get(), sku, quantity);
                return;
            }
            // Update matched nothing: either the SKU is unknown or stock is too low.
            find(sku);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient stock");
        }
        reservations.saveAndFlush(new Reservation(idempotencyKey, sku, quantity));
    }

    private static void replay(Reservation existing, String sku, int quantity) {
        if (!existing.matches(sku, quantity)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Idempotency-Key was already used for a different reservation");
        }
    }
}
