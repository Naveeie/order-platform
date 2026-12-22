package com.example.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.order.client.InventoryClient;
import com.example.order.model.Order;
import com.example.order.model.OrderStatus;
import com.example.order.repository.OrderRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class OrderServiceTest {

    private final OrderRepository orders = mock(OrderRepository.class);
    private final InventoryClient inventory = mock(InventoryClient.class);
    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
    private final OrderService service =
            new OrderService(orders, inventory, new OrderSettlement(inventory), metrics);

    @BeforeEach
    void inventoryHoldsAndConfirms() {
        when(orders.saveAndFlush(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(orders.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(inventory.find(eq("ABC"), anyString())).thenReturn(Optional.of(new InventoryClient.Stock("ABC", 5, 1000)));
        when(inventory.confirm(anyString(), anyString())).thenReturn(true);
    }

    @Test
    void confirmsOrderWhenInventoryHoldsAndConfirms() {
        when(inventory.reserve(eq("ABC"), eq(2), anyString(), anyString())).thenReturn(true);

        Order order = service.place("user-1", "token", "key-1", "ABC", 2);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(order.getIdempotencyKey()).isEqualTo("key-1");
        assertThat(order.getRequestFingerprint()).isEqualTo("ABC:2");
        assertThat(metrics.counter("orders.placed", "status", "CONFIRMED").count()).isEqualTo(1.0);
    }

    @Test
    void rejectsOrderWhenInventoryDeclines() {
        when(inventory.reserve(eq("ABC"), eq(10), anyString(), anyString())).thenReturn(false);

        Order order = service.place("user-1", "token", "key-2", "ABC", 10);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.REJECTED);
        verify(inventory, never()).confirm(anyString(), anyString());
    }

    @Test
    void rejectsOrderWhenHoldExpiresBeforeConfirm() {
        when(inventory.reserve(eq("ABC"), eq(2), anyString(), anyString())).thenReturn(true);
        when(inventory.confirm(anyString(), anyString())).thenReturn(false);

        Order order = service.place("user-1", "token", "key-2b", "ABC", 2);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.REJECTED);
    }

    @Test
    void pricesTheOrderFromInventory() {
        when(inventory.find(eq("ABC"), anyString())).thenReturn(Optional.of(new InventoryClient.Stock("ABC", 5, 1250)));
        when(inventory.reserve(eq("ABC"), eq(3), anyString(), anyString())).thenReturn(true);

        Order order = service.place("user-1", "token", "key-3", "ABC", 3);

        assertThat(order.getTotalCents()).isEqualTo(3750L);
    }

    @Test
    void reservationAndConfirmationAreKeyedByOrderId() {
        when(inventory.reserve(eq("ABC"), eq(2), anyString(), anyString())).thenReturn(true);

        Order order = service.place("user-1", "token", "key-4", "ABC", 2);

        verify(inventory).reserve("ABC", 2, "token", order.getId().toString());
        verify(inventory).confirm(order.getId().toString(), "token");
    }

    @Test
    void repeatWithSameKeyReturnsExistingOrderWithoutReservingAgain() {
        Order existing = new Order("user-1", "ABC", 2, 2000L, "key-1", "ABC:2");
        existing.setStatus(OrderStatus.CONFIRMED);
        when(orders.findByOwnerIdAndIdempotencyKey("user-1", "key-1")).thenReturn(Optional.of(existing));

        Order replay = service.place("user-1", "token", "key-1", "ABC", 2);

        assertThat(replay).isSameAs(existing);
        verify(inventory, never()).reserve(anyString(), anyInt(), anyString(), anyString());
    }

    @Test
    void sameKeyWithDifferentBodyIsUnprocessable() {
        Order existing = new Order("user-1", "ABC", 2, 2000L, "key-1", "ABC:2");
        existing.setStatus(OrderStatus.CONFIRMED);
        when(orders.findByOwnerIdAndIdempotencyKey("user-1", "key-1")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.place("user-1", "token", "key-1", "ABC", 3))
                .isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode")
                .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @Test
    void repeatWhileFirstRequestIsStillPendingIsConflict() {
        Order pending = new Order("user-1", "ABC", 2, 2000L, "key-1", "ABC:2");
        when(orders.findByOwnerIdAndIdempotencyKey("user-1", "key-1")).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> service.place("user-1", "token", "key-1", "ABC", 2))
                .isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode")
                .isEqualTo(HttpStatus.CONFLICT);
        verify(inventory, never()).reserve(anyString(), anyInt(), anyString(), anyString());
    }

    @Test
    void concurrentInsertWithSameKeyBecomesReplayOfTheWinner() {
        Order winner = new Order("user-1", "ABC", 2, 2000L, "key-1", "ABC:2");
        winner.setStatus(OrderStatus.CONFIRMED);
        when(orders.findByOwnerIdAndIdempotencyKey("user-1", "key-1"))
                .thenReturn(Optional.empty(), Optional.of(winner));
        when(orders.saveAndFlush(any(Order.class))).thenThrow(new DataIntegrityViolationException("duplicate key"));

        Order result = service.place("user-1", "token", "key-1", "ABC", 2);

        assertThat(result).isSameAs(winner);
        verify(inventory, never()).reserve(anyString(), anyInt(), anyString(), anyString());
    }

    @Test
    void blankKeyIsBadRequest() {
        assertThatThrownBy(() -> service.place("user-1", "token", " ", "ABC", 2))
                .isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode")
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void returnsNotFoundForAnotherUsersOrder() {
        UUID id = UUID.randomUUID();
        when(orders.findByIdAndOwnerId(id, "intruder")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findForOwner(id, "intruder"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode")
                .isEqualTo(HttpStatus.NOT_FOUND);
    }
}
