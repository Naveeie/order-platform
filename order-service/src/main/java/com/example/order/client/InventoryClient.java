package com.example.order.client;

import com.example.order.exception.InventoryUnavailableException;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

@Component
public class InventoryClient {

    private final RestClient restClient;

    public InventoryClient(RestClient.Builder builder, @Value("${app.inventory.base-url}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    /** Looks up stock and price. Empty when the SKU does not exist. */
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
                        throw new InventoryUnavailableException("Inventory returned " + response.getStatusCode());
                    });
        } catch (ResourceAccessException e) {
            throw new InventoryUnavailableException("Inventory service unreachable", e);
        }
    }

    /**
     * Asks inventory to reserve stock, forwarding the caller's token. The idempotency key (the order id)
     * makes a repeat of the same call reserve only once.
     * Returns true when reserved, false when inventory rejects it (409 insufficient, 404 unknown SKU).
     */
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
            throw new InventoryUnavailableException("Inventory service unreachable", e);
        }
    }

    record ReservationRequest(int quantity) {}

    public record Stock(String sku, int quantity, int priceCents) {}
}
