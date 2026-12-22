package com.example.order.service;

import com.example.order.client.ServiceTokenProvider;
import com.example.order.model.Order;
import com.example.order.model.OrderStatus;
import com.example.order.repository.OrderRepository;
import java.time.Duration;
import java.time.Instant;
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

    private final OrderRepository orders;
    private final OrderSettlement settlement;
    private final ServiceTokenProvider serviceToken;
    private final Duration expireAfter;
    private final Duration staleAfter;

    public PendingOrderReconciler(OrderRepository orders,
                                  OrderSettlement settlement,
                                  ServiceTokenProvider serviceToken,
                                  @Value("${app.orders.expire-after}") Duration expireAfter,
                                  @Value("${app.reconcile.stale-after}") Duration staleAfter) {
        this.orders = orders;
        this.settlement = settlement;
        this.serviceToken = serviceToken;
        this.expireAfter = expireAfter;
        this.staleAfter = staleAfter;
    }

    @Scheduled(fixedDelayString = "${app.reconcile.interval}")
    public void reconcile() {
        Instant now = Instant.now();
        Instant expiredBefore = now.minus(expireAfter);
        for (Order order : orders.findTop20ByStatusAndCreatedAtBeforeOrderByCreatedAtAsc(
                OrderStatus.PENDING, now.minus(staleAfter))) {
            if (order.getCreatedAt().isBefore(expiredBefore)) {
                order.setStatus(OrderStatus.EXPIRED);
                orders.save(order);
            } else {
                settleOne(order);
            }
        }
    }

    private void settleOne(Order order) {
        try {
            settlement.settle(order, serviceToken.get());
        } catch (RuntimeException inventoryStillUnavailable) {
            // Stays PENDING. The next pass retries it, and it expires if the outage outlasts the window.
            return;
        }
        orders.save(order);
    }
}
