package com.example.order.controller;

import com.example.order.dto.PaymentResponse;
import com.example.order.service.PaymentService;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/orders/{orderId}/payments")
public class PaymentController {

    private final PaymentService payments;

    public PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    /**
     * Pays for a CONFIRMED order. Send an Idempotency-Key header to make retries safe:
     * a repeated key returns the original payment without charging again.
     * Returns 201 with status APPROVED or DECLINED. A declined order can be retried.
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse pay(@AuthenticationPrincipal Jwt jwt,
                               @PathVariable UUID orderId,
                               @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return PaymentResponse.from(payments.pay(orderId, jwt.getSubject(), idempotencyKey));
    }

    @GetMapping
    public List<PaymentResponse> list(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID orderId) {
        return payments.listForOrder(orderId, jwt.getSubject()).stream().map(PaymentResponse::from).toList();
    }
}
