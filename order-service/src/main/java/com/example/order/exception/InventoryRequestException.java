package com.example.order.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Inventory rejected our request with a client error (for example, an expired token). This is a bug or a
 * misconfiguration on our side, not an outage, so it is neither retried nor counted by the circuit breaker.
 */
@ResponseStatus(HttpStatus.BAD_GATEWAY)
public class InventoryRequestException extends RuntimeException {

    public InventoryRequestException(String message) {
        super(message);
    }
}
