package com.example.order.service;

import com.example.order.client.InventoryClient;
import com.example.order.model.Order;
import com.example.order.model.OrderStatus;
import com.example.order.repository.OrderRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orders;
    private final InventoryClient inventory;
    private final OrderSettlement settlement;
    private final MeterRegistry metrics;

    public OrderService(OrderRepository orders, InventoryClient inventory, OrderSettlement settlement,
                        MeterRegistry metrics) {
        this.orders = orders;
        this.inventory = inventory;
        this.settlement = settlement;
        this.metrics = metrics;
    }

    /**
     * Places an order. The Idempotency-Key identifies one checkout attempt. A repeat with the same key
     * returns the order the first request created and never reserves stock twice.
     *
     * The order is saved as PENDING before the inventory call. A concurrent request with the same key
     * fails on the unique index before it can reach inventory. No DB transaction is held open during
     * the remote call. If inventory is unreachable, the order stays PENDING and the reconciler finishes it.
     */
    public Order place(String ownerId, String bearerToken, String idempotencyKey, String sku, int quantity) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key must be 1-255 characters");
        }
        String fingerprint = sku + ":" + quantity;

        Optional<Order> previous = orders.findByOwnerIdAndIdempotencyKey(ownerId, idempotencyKey);
        if (previous.isPresent()) {
            return replay(previous.get(), fingerprint);
        }

        InventoryClient.Stock stock = inventory.find(sku, bearerToken)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown SKU"));
        long totalCents = (long) stock.priceCents() * quantity;
        Order order = new Order(ownerId, sku, quantity, totalCents, idempotencyKey, fingerprint);
        try {
            orders.saveAndFlush(order);
        } catch (DataIntegrityViolationException concurrentInsert) {
            // Another request with the same key inserted first. Answer with its order instead.
            Order winner = orders.findByOwnerIdAndIdempotencyKey(ownerId, idempotencyKey)
                    .orElseThrow(() -> concurrentInsert);
            return replay(winner, fingerprint);
        }

        settlement.settle(order, bearerToken);

        metrics.counter("orders.placed", "status", order.getStatus().name()).increment();
        log.info("order placed orderId={} sku={} quantity={} status={}",
                order.getId(), order.getSku(), order.getQuantity(), order.getStatus());
        return orders.save(order);
    }

    private Order replay(Order existing, String fingerprint) {
        if (!fingerprint.equals(existing.getRequestFingerprint())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Idempotency-Key was already used for a different order");
        }
        if (existing.getStatus() == OrderStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "An order with this Idempotency-Key is still being processed");
        }
        return existing;
    }

    /** Forgets keys created before the cutoff, so a key can be reused once it has expired. */
    @Transactional
    public int clearExpiredIdempotencyKeys(Instant cutoff) {
        return orders.clearIdempotencyKeysCreatedBefore(cutoff);
    }

    public List<Order> listForOwner(String ownerId) {
        return orders.findByOwnerIdOrderByCreatedAtDesc(ownerId);
    }

    /** Returns 404 (not 403) for other users' orders so ids cannot be probed. */
    public Order findForOwner(UUID id, String ownerId) {
        return orders.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
    }
}
