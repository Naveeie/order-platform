package com.example.order.gateway;

import java.util.UUID;

/**
 * Seam for a real payment provider (Stripe, Adyen, ...). Only the mock below exists today,
 * so no real money moves and no card data is handled.
 */
public interface PaymentGateway {

    ChargeResult charge(UUID orderId, long amountCents);

    record ChargeResult(boolean approved, String reference) {}
}
