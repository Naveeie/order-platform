package com.example.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.order.client.InventoryClient;
import com.example.order.model.Order;
import com.example.order.model.OrderStatus;
import com.example.order.repository.OrderRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class OrderServiceTest {

    private final OrderRepository orders = mock(OrderRepository.class);
    private final InventoryClient inventory = mock(InventoryClient.class);
    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
    private final OrderService service = new OrderService(orders, inventory, metrics);

    @Test
    void confirmsOrderWhenInventoryReserves() {
        when(orders.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(inventory.find(eq("ABC"), anyString())).thenReturn(Optional.of(new InventoryClient.Stock("ABC", 5, 1000)));
        when(inventory.reserve(eq("ABC"), eq(2), anyString())).thenReturn(true);

        Order order = service.place("user-1", "token", "ABC", 2);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(metrics.counter("orders.placed", "status", "CONFIRMED").count()).isEqualTo(1.0);
    }

    @Test
    void rejectsOrderWhenInventoryDeclines() {
        when(orders.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(inventory.find(eq("ABC"), anyString())).thenReturn(Optional.of(new InventoryClient.Stock("ABC", 5, 1000)));
        when(inventory.reserve(eq("ABC"), eq(10), anyString())).thenReturn(false);

        Order order = service.place("user-1", "token", "ABC", 10);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.REJECTED);
    }

    @Test
    void pricesTheOrderFromInventory() {
        when(orders.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(inventory.find(eq("ABC"), anyString())).thenReturn(Optional.of(new InventoryClient.Stock("ABC", 5, 1250)));
        when(inventory.reserve(eq("ABC"), eq(3), anyString())).thenReturn(true);

        Order order = service.place("user-1", "token", "ABC", 3);

        assertThat(order.getTotalCents()).isEqualTo(3750L);
    }

    @Test
    void returnsNotFoundForAnotherUsersOrder() {
        java.util.UUID id = java.util.UUID.randomUUID();
        when(orders.findByIdAndOwnerId(id, "intruder")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findForOwner(id, "intruder"))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .extracting("statusCode")
                .isEqualTo(org.springframework.http.HttpStatus.NOT_FOUND);
    }
}
