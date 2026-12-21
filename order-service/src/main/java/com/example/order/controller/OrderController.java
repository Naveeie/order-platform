package com.example.order.controller;

import com.example.order.dto.OrderResponse;
import com.example.order.dto.PlaceOrderRequest;
import com.example.order.model.Order;
import com.example.order.service.OrderService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/orders")
public class OrderController {

    private final OrderService orders;

    public OrderController(OrderService orders) {
        this.orders = orders;
    }

    /**
     * Returns 201 with status CONFIRMED or REJECTED; the client reads the status field.
     * Idempotency-Key is required. Reuse it for retries of the same checkout attempt, and use a new key
     * for a new purchase. A repeat returns the original order. The same key with a different body gets 422.
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse place(@AuthenticationPrincipal Jwt jwt,
                               @RequestHeader("Idempotency-Key") String idempotencyKey,
                               @Valid @RequestBody PlaceOrderRequest request) {
        Order order = orders.place(jwt.getSubject(), jwt.getTokenValue(), idempotencyKey,
                request.sku(), request.quantity());
        return OrderResponse.from(order);
    }

    @GetMapping
    public List<OrderResponse> mine(@AuthenticationPrincipal Jwt jwt) {
        return orders.listForOwner(jwt.getSubject()).stream().map(OrderResponse::from).toList();
    }

    @GetMapping("/{id}")
    public OrderResponse one(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return OrderResponse.from(orders.findForOwner(id, jwt.getSubject()));
    }
}
