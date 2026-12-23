package com.example.order.service;

import com.example.order.gateway.PaymentGateway;
import com.example.order.model.Order;
import com.example.order.model.OrderStatus;
import com.example.order.model.Payment;
import com.example.order.model.PaymentStatus;
import com.example.order.repository.OrderRepository;
import com.example.order.repository.PaymentRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PaymentService {

    private final OrderRepository orders;
    private final PaymentRepository payments;
    private final PaymentGateway gateway;
    private final MeterRegistry metrics;

    public PaymentService(OrderRepository orders, PaymentRepository payments,
                          PaymentGateway gateway, MeterRegistry metrics) {
        this.orders = orders;
        this.payments = payments;
        this.gateway = gateway;
        this.metrics = metrics;
    }

    /**
     * Charges a CONFIRMED order. The order row is locked first, so concurrent requests for the
     * same order run one at a time and cannot both charge. The gateway call runs inside the lock,
     * which is the trade-off for that guarantee.
     */
    @Transactional
    public Payment pay(UUID orderId, String ownerId, String idempotencyKey) {
        Order order = orders.findByIdAndOwnerIdForUpdate(orderId, ownerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));

        if (idempotencyKey != null) {
            var replay = payments.findByIdempotencyKey(idempotencyKey);
            if (replay.isPresent()) {
                if (!replay.get().getOrderId().equals(orderId)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Idempotency-Key used for another order");
                }
                return replay.get();
            }
        }
        if (payments.existsByOrderIdAndStatus(orderId, PaymentStatus.APPROVED)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Order is already paid");
        }
        if (order.getStatus() != OrderStatus.CONFIRMED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only CONFIRMED orders can be paid; this order is " + order.getStatus());
        }

        PaymentGateway.ChargeResult result = gateway.charge(orderId, order.getTotalCents());
        PaymentStatus status = result.approved() ? PaymentStatus.APPROVED : PaymentStatus.DECLINED;
        Payment payment = payments.save(new Payment(orderId, ownerId, order.getTotalCents(), status,
                idempotencyKey, result.reference()));

        if (result.approved()) {
            order.setStatus(OrderStatus.PAID);
        }
        metrics.counter("payments.processed", "status", status.name()).increment();
        return payment;
    }

    @Transactional(readOnly = true)
    public List<Payment> listForOrder(UUID orderId, String ownerId) {
        orders.findByIdAndOwnerId(orderId, ownerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        return payments.findByOrderIdAndOwnerIdOrderByCreatedAtDesc(orderId, ownerId);
    }
}
