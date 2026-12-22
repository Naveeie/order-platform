package com.example.order.service;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Logs every state change of the inventory circuit breaker, for example CLOSED2OPEN. */
@Component
public class InventoryCircuitLogger {

    private static final Logger log = LoggerFactory.getLogger(InventoryCircuitLogger.class);

    public InventoryCircuitLogger(CircuitBreakerRegistry registry) {
        registry.circuitBreaker("inventory").getEventPublisher()
                .onStateTransition(event -> log.warn("circuit breaker {} changed state: {}",
                        event.getCircuitBreakerName(), event.getStateTransition()));
    }
}
