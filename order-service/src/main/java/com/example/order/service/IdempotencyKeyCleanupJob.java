package com.example.order.service;

import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Releases idempotency keys older than the retention window. Runs hourly. */
@Component
public class IdempotencyKeyCleanupJob {

    private final OrderService orders;
    private final Duration retention;

    public IdempotencyKeyCleanupJob(OrderService orders,
                                    @Value("${app.idempotency.retention}") Duration retention) {
        this.orders = orders;
        this.retention = retention;
    }

    @Scheduled(fixedDelayString = "PT1H")
    public void clearExpiredKeys() {
        orders.clearExpiredIdempotencyKeys(Instant.now().minus(retention));
    }
}
