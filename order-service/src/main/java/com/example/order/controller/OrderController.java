package com.example.order.controller;

import com.example.order.dto.OrderResponse;
import com.example.order.dto.PlaceOrderRequest;
import com.example.order.model.Order;
import com.example.order.service.OrderService;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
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
    @Operation(summary = "Place an order",
            description = "Reserves stock as a hold and confirms it in one call. The order is CONFIRMED or REJECTED. "
                    + "It stays PENDING only if inventory is unreachable; the service finishes it later. A PENDING "
                    + "order expires after 15 minutes. Use a new Idempotency-Key for each new purchase, and reuse it "
                    + "only to retry the same purchase.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Order created. Read its status field."),
            @ApiResponse(responseCode = "400", description = "Missing or invalid Idempotency-Key, or invalid body"),
            @ApiResponse(responseCode = "404", description = "Unknown SKU"),
            @ApiResponse(responseCode = "409", description = "The same Idempotency-Key is still being processed"),
            @ApiResponse(responseCode = "422", description = "The Idempotency-Key was already used for a different order"),
            @ApiResponse(responseCode = "503", description = "Inventory is unavailable. The order is kept PENDING.")
    })
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse place(@AuthenticationPrincipal Jwt jwt,
                               @Parameter(description = "Unique per checkout attempt. Reuse it only to retry the same purchase.",
                                       required = true)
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
