package com.example.order.dto;

import com.example.order.model.Order;
import com.example.order.model.OrderStatus;
import java.time.Instant;
import java.util.UUID;

public record OrderResponse(UUID id, String sku, int quantity, long totalCents, OrderStatus status,
                            Instant createdAt) {

    public static OrderResponse from(Order order) {
        return new OrderResponse(order.getId(), order.getSku(), order.getQuantity(), order.getTotalCents(),
                order.getStatus(), order.getCreatedAt());
    }
}
