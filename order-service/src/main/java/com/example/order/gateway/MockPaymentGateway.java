package com.example.order.gateway;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Approves every charge up to a limit and declines anything above it, so both paths can be tested. */
@Component
public class MockPaymentGateway implements PaymentGateway {

    private final long declineAboveCents;

    public MockPaymentGateway(@Value("${app.payments.mock-decline-above-cents}") long declineAboveCents) {
        this.declineAboveCents = declineAboveCents;
    }

    @Override
    public ChargeResult charge(UUID orderId, long amountCents) {
        boolean approved = amountCents <= declineAboveCents;
        return new ChargeResult(approved, "mock_" + UUID.randomUUID());
    }
}
