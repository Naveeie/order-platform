package com.example.order.service;

import com.example.order.client.InventoryClient;
import com.example.order.model.Order;
import com.example.order.model.OrderStatus;
import com.example.order.repository.OrderRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrderService {

    private final OrderRepository orders;
    private final InventoryClient inventory;
    private final MeterRegistry metrics;

    public OrderService(OrderRepository orders, InventoryClient inventory, MeterRegistry metrics) {
        this.orders = orders;
        this.inventory = inventory;
        this.metrics = metrics;
    }

    /**
     * Saves the order as PENDING first, so there is a record even if the inventory call fails.
     * No DB transaction is held open during the remote call.
     */
    public Order place(String ownerId, String bearerToken, String sku, int quantity) {
        InventoryClient.Stock stock = inventory.find(sku, bearerToken)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown SKU"));
        long totalCents = (long) stock.priceCents() * quantity;
        Order order = orders.save(new Order(ownerId, sku, quantity, totalCents));

        boolean reserved = inventory.reserve(sku, quantity, bearerToken);
        order.setStatus(reserved ? OrderStatus.CONFIRMED : OrderStatus.REJECTED);

        metrics.counter("orders.placed", "status", order.getStatus().name()).increment();
        return orders.save(order);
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
