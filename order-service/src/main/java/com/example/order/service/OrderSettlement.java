package com.example.order.service;

import com.example.order.client.InventoryClient;
import com.example.order.model.Order;
import com.example.order.model.OrderStatus;
import org.springframework.stereotype.Component;

/**
 * Moves an order out of PENDING. It places a hold on the stock and then confirms it. The order id is
 * the idempotency key for both calls, so settling the same order again is safe.
 *
 * Throws InventoryUnavailableException when inventory cannot be reached. The order then stays PENDING.
 * The caller saves the order.
 */
@Component
public class OrderSettlement {

    private final InventoryClient inventory;

    public OrderSettlement(InventoryClient inventory) {
        this.inventory = inventory;
    }

    public void settle(Order order, String bearerToken) {
        String key = order.getId().toString();
        if (!inventory.reserve(order.getSku(), order.getQuantity(), bearerToken, key)) {
            order.setStatus(OrderStatus.REJECTED);
            return;
        }
        // The hold can expire between reserve and confirm. Then confirm is refused and the order is rejected.
        boolean confirmed = inventory.confirm(key, bearerToken);
        order.setStatus(confirmed ? OrderStatus.CONFIRMED : OrderStatus.REJECTED);
    }
}
