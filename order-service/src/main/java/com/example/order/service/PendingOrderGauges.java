package com.example.order.service;

import com.example.order.model.Order;
import com.example.order.model.OrderStatus;
import com.example.order.repository.OrderRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** Live view of unsettled orders: how many are PENDING, and how long the oldest one has waited. */
@Component
public class PendingOrderGauges {

    public PendingOrderGauges(OrderRepository orders, MeterRegistry registry) {
        Gauge.builder("orders.pending", orders, o -> o.countByStatus(OrderStatus.PENDING)).register(registry);
        Gauge.builder("orders.pending.oldest.age.seconds", orders, PendingOrderGauges::oldestAgeSeconds)
                .register(registry);
    }

    private static double oldestAgeSeconds(OrderRepository orders) {
        return orders.findTop1ByStatusOrderByCreatedAtAsc(OrderStatus.PENDING)
                .map(Order::getCreatedAt)
                .map(createdAt -> Duration.between(createdAt, Instant.now()).toSeconds())
                .orElse(0L);
    }
}
