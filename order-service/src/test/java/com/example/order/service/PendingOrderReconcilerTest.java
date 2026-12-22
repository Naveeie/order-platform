package com.example.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.order.client.InventoryClient;
import com.example.order.client.ServiceTokenProvider;
import com.example.order.exception.InventoryUnavailableException;
import com.example.order.model.Order;
import com.example.order.model.OrderStatus;
import com.example.order.repository.OrderRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PendingOrderReconcilerTest {

    private final OrderRepository orders = mock(OrderRepository.class);
    private final InventoryClient inventory = mock(InventoryClient.class);
    private final ServiceTokenProvider serviceToken = mock(ServiceTokenProvider.class);
    private final OrderSettlement settlement = new OrderSettlement(inventory);
    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();

    private PendingOrderReconciler reconciler(Duration expireAfter) {
        return new PendingOrderReconciler(orders, settlement, serviceToken, expireAfter, Duration.ofSeconds(30),
                metrics);
    }

    @BeforeEach
    void serviceTokenIsAvailable() {
        when(serviceToken.get()).thenReturn("service-token");
    }

    /** A stale PENDING order. Its createdAt is now, so it is inside a 15-minute window. */
    private Order stalePendingOrder() {
        Order order = new Order("user-1", "ABC", 2, 2000L);
        when(orders.findTop20ByStatusAndCreatedAtBeforeOrderByCreatedAtAsc(
                eq(OrderStatus.PENDING), any(Instant.class))).thenReturn(List.of(order));
        return order;
    }

    @Test
    void confirmsWhenInventoryHoldsAndConfirms() {
        Order order = stalePendingOrder();
        when(inventory.reserve(eq("ABC"), eq(2), eq("service-token"), anyString())).thenReturn(true);
        when(inventory.confirm(anyString(), eq("service-token"))).thenReturn(true);

        reconciler(Duration.ofMinutes(15)).reconcile();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        verify(orders).save(order);
    }

    @Test
    void rejectsWhenInventoryDeclines() {
        Order order = stalePendingOrder();
        when(inventory.reserve(eq("ABC"), eq(2), eq("service-token"), anyString())).thenReturn(false);

        reconciler(Duration.ofMinutes(15)).reconcile();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.REJECTED);
        verify(inventory, never()).confirm(anyString(), anyString());
    }

    @Test
    void staysPendingWhenInventoryIsStillDown() {
        Order order = stalePendingOrder();
        when(inventory.reserve(anyString(), anyInt(), anyString(), anyString()))
                .thenThrow(new InventoryUnavailableException("down", new RuntimeException()));

        reconciler(Duration.ofMinutes(15)).reconcile();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        verify(orders, never()).save(order);
    }

    @Test
    void expiresOrdersPastTheWindowWithoutCallingInventory() {
        Order order = stalePendingOrder();

        // A zero-length window means every order is already past it.
        reconciler(Duration.ZERO).reconcile();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.EXPIRED);
        verify(inventory, never()).reserve(anyString(), anyInt(), anyString(), anyString());
        verify(orders).save(order);
        assertThat(metrics.counter("orders.reconciled", "outcome", "expired").count()).isEqualTo(1.0);
    }
}
