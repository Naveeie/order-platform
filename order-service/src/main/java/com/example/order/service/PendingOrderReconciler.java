package com.example.order.service;

import com.example.order.client.ServiceTokenProvider;
import com.example.order.model.Order;
import com.example.order.model.OrderStatus;
import com.example.order.repository.OrderRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Finishes orders that are still PENDING.
 *
 * An order older than the expiry window is closed as EXPIRED without calling inventory. Inventory releases
 * the hold on its own when it expires. A younger order is settled again with its own id as the key. If
 * inventory is still unreachable, the order stays PENDING and the next pass tries again.
 */
@Component
public class PendingOrderReconciler {

    private static final Logger log = LoggerFactory.getLogger(PendingOrderReconciler.class);

    private final OrderRepository orders;
    private final OrderSettlement settlement;
    private final ServiceTokenProvider serviceToken;
    private final Duration expireAfter;
    private final Duration staleAfter;
    private final MeterRegistry metrics;

    public PendingOrderReconciler(OrderRepository orders,
                                  OrderSettlement settlement,
                                  ServiceTokenProvider serviceToken,
                                  @Value("${app.orders.expire-after}") Duration expireAfter,
                                  @Value("${app.reconcile.stale-after}") Duration staleAfter,
                                  MeterRegistry metrics) {
        this.orders = orders;
        this.settlement = settlement;
        this.serviceToken = serviceToken;
        this.expireAfter = expireAfter;
        this.staleAfter = staleAfter;
        this.metrics = metrics;
    }

    @Scheduled(fixedDelayString = "${app.reconcile.interval}")
    public void reconcile() {
        Instant now = Instant.now();
        Instant expiredBefore = now.minus(expireAfter);
        List<Order> stale = orders.findTop20ByStatusAndCreatedAtBeforeOrderByCreatedAtAsc(
                OrderStatus.PENDING, now.minus(staleAfter));
        for (Order order : stale) {
            String outcome = order.getCreatedAt().isBefore(expiredBefore) ? expire(order) : settle(order);
            metrics.counter("orders.reconciled", "outcome", outcome).increment();
        }
        if (!stale.isEmpty()) {
            log.info("reconcile pass finished, stale pending orders={}", stale.size());
        }
    }

    /** Inventory releases the hold on its own when it expires, so no inventory call is needed here. */
    private String expire(Order order) {
        order.setStatus(OrderStatus.EXPIRED);
        orders.save(order);
        log.info("order expired orderId={}", order.getId());
        return "expired";
    }

    private String settle(Order order) {
        try {
            settlement.settle(order, serviceToken.get());
        } catch (RuntimeException inventoryStillUnavailable) {
            // Stays PENDING. The next pass retries it, and it expires if the outage outlasts the window.
            log.warn("order still pending, inventory unavailable orderId={}", order.getId());
            return "still_pending";
        }
        orders.save(order);
        String outcome = order.getStatus() == OrderStatus.CONFIRMED ? "confirmed" : "rejected";
        log.info("order settled orderId={} outcome={}", order.getId(), outcome);
        return outcome;
    }
}
