package com.example.inventory.service;

import com.example.inventory.model.InventoryItem;
import com.example.inventory.model.Reservation;
import com.example.inventory.model.ReservationStatus;
import com.example.inventory.repository.InventoryRepository;
import com.example.inventory.repository.ReservationRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InventoryService {

    private static final Logger log = LoggerFactory.getLogger(InventoryService.class);

    private final InventoryRepository inventory;
    private final ReservationRepository reservations;
    private final TransactionTemplate transaction;
    private final Duration holdWindow;
    private final MeterRegistry metrics;

    public InventoryService(InventoryRepository inventory, ReservationRepository reservations,
                            PlatformTransactionManager transactions,
                            @Value("${app.holds.window}") Duration holdWindow,
                            MeterRegistry metrics) {
        this.inventory = inventory;
        this.reservations = reservations;
        this.transaction = new TransactionTemplate(transactions);
        this.holdWindow = holdWindow;
        this.metrics = metrics;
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
     * Places a hold for an order's stock, at most once per idempotency key. The hold expires after the
     * hold window unless it is confirmed. A repeat with the same key and body succeeds without touching
     * stock, but only while the hold is still live.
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
            // A concurrent request with the same key committed first. Its hold stands, and this
            // transaction, including its stock decrement, was rolled back.
        }
    }

    private void reserveInTransaction(String sku, int quantity, String idempotencyKey) {
        Instant now = Instant.now();
        Optional<Reservation> existing = reservations.findById(idempotencyKey);
        if (existing.isPresent()) {
            checkReplay(existing.get(), sku, quantity, now);
            return;
        }

        if (inventory.decrementIfAvailable(sku, quantity) != 1) {
            // Stock may have been taken by a concurrent request with this same key. Its committed
            // reservation counts, so check before reporting a conflict.
            Optional<Reservation> committed = reservations.findById(idempotencyKey);
            if (committed.isPresent()) {
                checkReplay(committed.get(), sku, quantity, now);
                return;
            }
            // Update matched nothing: either the SKU is unknown or stock is too low.
            find(sku);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient stock");
        }
        reservations.saveAndFlush(new Reservation(idempotencyKey, sku, quantity,
                ReservationStatus.HELD, now.plus(holdWindow)));
        metrics.counter("inventory.holds", "event", "placed").increment();
        log.info("hold placed key={} sku={} quantity={}", idempotencyKey, sku, quantity);
    }

    /** A retry must not take stock again for a hold that already expired. The order has moved on. */
    private static void checkReplay(Reservation existing, String sku, int quantity, Instant now) {
        if (!existing.matches(sku, quantity)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Idempotency-Key was already used for a different reservation");
        }
        if (!existing.isUsable(now)) {
            throw new ResponseStatusException(HttpStatus.GONE, "Reservation hold expired and was released");
        }
    }

    /** Makes a hold permanent. Returns 410 if the hold expired or was released before this call. */
    @Transactional
    public void confirm(String idempotencyKey) {
        if (reservations.confirmIfLive(idempotencyKey, Instant.now()) == 1) {
            metrics.counter("inventory.holds", "event", "confirmed").increment();
            log.info("hold confirmed key={}", idempotencyKey);
            return;
        }
        Reservation existing = reservations.findById(idempotencyKey)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown reservation"));
        if (existing.getStatus() == ReservationStatus.CONFIRMED) {
            return;
        }
        throw new ResponseStatusException(HttpStatus.GONE, "Reservation hold expired or was released");
    }

    /** Releases expired holds and returns their stock. Returns how many were released. */
    @Transactional
    public int releaseExpiredHolds() {
        Instant now = Instant.now();
        int released = 0;
        for (Reservation hold : reservations.findTop50ByStatusAndExpiresAtBefore(ReservationStatus.HELD, now)) {
            // Conditional update: if the order confirmed the hold in the meantime, nothing is released.
            if (reservations.releaseIfExpired(hold.getIdempotencyKey(), now) == 1) {
                inventory.restore(hold.getSku(), hold.getQuantity());
                metrics.counter("inventory.holds", "event", "released").increment();
                log.info("hold released key={} sku={} quantity={}",
                        hold.getIdempotencyKey(), hold.getSku(), hold.getQuantity());
                released++;
            }
        }
        return released;
    }
}
