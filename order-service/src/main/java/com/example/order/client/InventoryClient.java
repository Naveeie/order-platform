package com.example.order.client;

import com.example.order.exception.InventoryRequestException;
import com.example.order.exception.InventoryUnavailableException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.time.Duration;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.ClientHttpRequestFactories;
import org.springframework.boot.web.client.ClientHttpRequestFactorySettings;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * Calls inventory-service. Every call has a connect and read timeout. Calls that fail because inventory
 * is down, slow, or returns 5xx are retried and counted by a circuit breaker. Retries are safe because
 * the order id is the idempotency key for reserve and confirm.
 */
@Component
public class InventoryClient {

    private static final String INVENTORY = "inventory";

    private final RestClient restClient;

    public InventoryClient(RestClient.Builder builder, @Value("${app.inventory.base-url}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl)
                .requestFactory(ClientHttpRequestFactories.get(ClientHttpRequestFactorySettings.DEFAULTS
                        .withConnectTimeout(Duration.ofSeconds(2))
                        .withReadTimeout(Duration.ofSeconds(3))))
                .build();
    }

    /** Looks up stock and price. Empty when the SKU does not exist. */
    @Retry(name = INVENTORY)
    @CircuitBreaker(name = INVENTORY, fallbackMethod = "findFallback")
    public Optional<Stock> find(String sku, String bearerToken) {
        try {
            return restClient.get()
                    .uri("/inventory/{sku}", sku)
                    .headers(headers -> headers.setBearerAuth(bearerToken))
                    .exchange((request, response) -> {
                        if (response.getStatusCode().is2xxSuccessful()) {
                            return Optional.of(response.bodyTo(Stock.class));
                        }
                        if (response.getStatusCode().value() == 404) {
                            return Optional.empty();
                        }
                        if (response.getStatusCode().is4xxClientError()) {
                            throw new InventoryRequestException("Inventory rejected the request: " + response.getStatusCode());
                        }
                        throw new InventoryUnavailableException("Inventory returned " + response.getStatusCode());
                    });
        } catch (ResourceAccessException e) {
            throw new InventoryUnavailableException("Inventory service unreachable or timed out", e);
        }
    }

    /**
     * Places a hold on stock for this order. Returns true when held, false when inventory refuses it
     * (409 insufficient stock, 404 unknown SKU, 410 hold already expired).
     */
    @Retry(name = INVENTORY)
    @CircuitBreaker(name = INVENTORY, fallbackMethod = "reserveFallback")
    public boolean reserve(String sku, int quantity, String bearerToken, String idempotencyKey) {
        try {
            return restClient.post()
                    .uri("/inventory/{sku}/reservations", sku)
                    .headers(headers -> {
                        headers.setBearerAuth(bearerToken);
                        headers.set("Idempotency-Key", idempotencyKey);
                    })
                    .body(new ReservationRequest(quantity))
                    // exchange() skips RestClient's default error handling, so we decide per status.
                    .exchange((request, response) -> {
                        if (response.getStatusCode().is2xxSuccessful()) {
                            return true;
                        }
                        if (response.getStatusCode().is4xxClientError()) {
                            return false;
                        }
                        throw new InventoryUnavailableException("Inventory returned " + response.getStatusCode());
                    });
        } catch (ResourceAccessException e) {
            throw new InventoryUnavailableException("Inventory service unreachable or timed out", e);
        }
    }

    /**
     * Makes the hold permanent. Returns false when the hold expired or was released first (410), so the
     * order must not be confirmed.
     */
    @Retry(name = INVENTORY)
    @CircuitBreaker(name = INVENTORY, fallbackMethod = "confirmFallback")
    public boolean confirm(String idempotencyKey, String bearerToken) {
        try {
            return restClient.post()
                    .uri("/inventory/reservations/{key}/confirm", idempotencyKey)
                    .headers(headers -> headers.setBearerAuth(bearerToken))
                    .exchange((request, response) -> {
                        if (response.getStatusCode().is2xxSuccessful()) {
                            return true;
                        }
                        if (response.getStatusCode().is4xxClientError()) {
                            return false;
                        }
                        throw new InventoryUnavailableException("Inventory returned " + response.getStatusCode());
                    });
        } catch (ResourceAccessException e) {
            throw new InventoryUnavailableException("Inventory service unreachable or timed out", e);
        }
    }

    /** Client errors from inventory are our problem, not an outage, so they pass through unchanged. */
    private static RuntimeException unavailable(Throwable cause) {
        if (cause instanceof InventoryRequestException rejected) {
            return rejected;
        }
        return new InventoryUnavailableException("Inventory is unavailable", cause);
    }

    // Fallbacks run when retries are exhausted or the circuit is open. They turn that into a 503.
    private Optional<Stock> findFallback(String sku, String bearerToken, Throwable cause) {
        throw unavailable(cause);
    }

    private boolean reserveFallback(String sku, int quantity, String bearerToken, String idempotencyKey,
                                    Throwable cause) {
        throw unavailable(cause);
    }

    private boolean confirmFallback(String idempotencyKey, String bearerToken, Throwable cause) {
        throw unavailable(cause);
    }

    record ReservationRequest(int quantity) {}

    public record Stock(String sku, int quantity, int priceCents) {}
}
