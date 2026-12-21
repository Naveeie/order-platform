package com.example.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.order.gateway.PaymentGateway;
import com.example.order.model.Order;
import com.example.order.model.OrderStatus;
import com.example.order.model.Payment;
import com.example.order.model.PaymentStatus;
import com.example.order.repository.OrderRepository;
import com.example.order.repository.PaymentRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class PaymentServiceTest {

    private final OrderRepository orders = mock(OrderRepository.class);
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final PaymentGateway gateway = mock(PaymentGateway.class);
    private final PaymentService service = new PaymentService(orders, payments, gateway, new SimpleMeterRegistry());

    private final UUID orderId = UUID.randomUUID();
    private Order order;

    @BeforeEach
    void confirmedOrder() {
        order = new Order("user-1", "ABC", 2, 2500L);
        order.setStatus(OrderStatus.CONFIRMED);
        when(orders.findByIdAndOwnerIdForUpdate(orderId, "user-1")).thenReturn(Optional.of(order));
        when(payments.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void approvedChargeMarksOrderPaid() {
        when(gateway.charge(orderId, 2500L)).thenReturn(new PaymentGateway.ChargeResult(true, "ref-1"));

        Payment payment = service.pay(orderId, "user-1", null);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(payment.getAmountCents()).isEqualTo(2500L);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
    }

    @Test
    void declinedChargeLeavesOrderConfirmedSoItCanBeRetried() {
        when(gateway.charge(orderId, 2500L)).thenReturn(new PaymentGateway.ChargeResult(false, "ref-2"));

        Payment payment = service.pay(orderId, "user-1", null);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.DECLINED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
    }

    @Test
    void sameIdempotencyKeyReturnsOriginalPaymentWithoutChargingAgain() {
        Payment original = new Payment(orderId, "user-1", 2500L, PaymentStatus.APPROVED, "key-1", "ref-3");
        when(payments.findByIdempotencyKey("key-1")).thenReturn(Optional.of(original));

        Payment replay = service.pay(orderId, "user-1", "key-1");

        assertThat(replay).isSameAs(original);
        verify(gateway, never()).charge(any(), anyLong());
    }

    @Test
    void cannotPayAnAlreadyPaidOrder() {
        when(payments.existsByOrderIdAndStatus(orderId, PaymentStatus.APPROVED)).thenReturn(true);

        assertThatThrownBy(() -> service.pay(orderId, "user-1", null))
                .isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode")
                .isEqualTo(HttpStatus.CONFLICT);
        verify(gateway, never()).charge(any(), anyLong());
    }

    @Test
    void cannotPayAnOrderThatWasNotConfirmed() {
        order.setStatus(OrderStatus.REJECTED);

        assertThatThrownBy(() -> service.pay(orderId, "user-1", null))
                .isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode")
                .isEqualTo(HttpStatus.CONFLICT);
        verify(gateway, never()).charge(any(), anyLong());
    }

    @Test
    void unknownOrderOrWrongOwnerIsNotFound() {
        when(orders.findByIdAndOwnerIdForUpdate(eq(orderId), anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.pay(orderId, "intruder", null))
                .isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode")
                .isEqualTo(HttpStatus.NOT_FOUND);
    }
}
