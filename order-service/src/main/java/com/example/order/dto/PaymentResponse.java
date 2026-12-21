package com.example.order.dto;

import com.example.order.model.Payment;
import com.example.order.model.PaymentStatus;
import java.time.Instant;
import java.util.UUID;

public record PaymentResponse(UUID id, UUID orderId, long amountCents, PaymentStatus status,
                              String gatewayReference, Instant createdAt) {

    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(payment.getId(), payment.getOrderId(), payment.getAmountCents(),
                payment.getStatus(), payment.getGatewayReference(), payment.getCreatedAt());
    }
}
