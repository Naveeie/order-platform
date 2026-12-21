package com.example.inventory.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.inventory.model.InventoryItem;
import com.example.inventory.model.Reservation;
import com.example.inventory.repository.InventoryRepository;
import com.example.inventory.repository.ReservationRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;

class InventoryServiceTest {

    private final InventoryRepository inventory = mock(InventoryRepository.class);
    private final ReservationRepository reservations = mock(ReservationRepository.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final InventoryService service = new InventoryService(inventory, reservations, transactions);

    @Test
    void reserveDecrementsStockAndRecordsTheKey() {
        when(reservations.findById("key-1")).thenReturn(Optional.empty());
        when(inventory.decrementIfAvailable("ABC", 2)).thenReturn(1);

        assertThatCode(() -> service.reserve("ABC", 2, "key-1")).doesNotThrowAnyException();

        verify(reservations).saveAndFlush(any(Reservation.class));
    }

    @Test
    void repeatWithSameKeyDoesNotDecrementAgain() {
        when(reservations.findById("key-1")).thenReturn(Optional.of(new Reservation("key-1", "ABC", 2)));

        assertThatCode(() -> service.reserve("ABC", 2, "key-1")).doesNotThrowAnyException();

        verify(inventory, never()).decrementIfAvailable(anyString(), anyInt());
        verify(reservations, never()).saveAndFlush(any(Reservation.class));
    }

    @Test
    void sameKeyWithDifferentBodyIsUnprocessable() {
        when(reservations.findById("key-1")).thenReturn(Optional.of(new Reservation("key-1", "ABC", 2)));

        assertThatThrownBy(() -> service.reserve("ABC", 3, "key-1"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode")
                .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @Test
    void insufficientStockIsConflictAndRecordsNothing() {
        when(reservations.findById("key-2")).thenReturn(Optional.empty());
        when(inventory.decrementIfAvailable("ABC", 5)).thenReturn(0);
        when(inventory.findById("ABC")).thenReturn(Optional.of(new InventoryItem("ABC", 1, 500)));

        assertThatThrownBy(() -> service.reserve("ABC", 5, "key-2"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode")
                .isEqualTo(HttpStatus.CONFLICT);

        verify(reservations, never()).saveAndFlush(any(Reservation.class));
    }

    @Test
    void unknownSkuIsNotFound() {
        when(reservations.findById("key-3")).thenReturn(Optional.empty());
        when(inventory.decrementIfAvailable("NOPE", 1)).thenReturn(0);
        when(inventory.findById("NOPE")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reserve("NOPE", 1, "key-3"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode")
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void concurrentDuplicateInsertIsTreatedAsSuccess() {
        when(reservations.findById("key-4")).thenReturn(Optional.empty());
        when(inventory.decrementIfAvailable("ABC", 1)).thenReturn(1);
        when(reservations.saveAndFlush(any(Reservation.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertThatCode(() -> service.reserve("ABC", 1, "key-4")).doesNotThrowAnyException();
    }

    @Test
    void duplicateThatFindsStockGoneIsStillSuccess() {
        // The concurrent request with this key committed its reservation and took the last unit,
        // so the decrement matches nothing. The committed reservation is the answer, not a conflict.
        Reservation committed = new Reservation("key-5", "ABC", 1);
        when(reservations.findById("key-5")).thenReturn(Optional.empty(), Optional.of(committed));
        when(inventory.decrementIfAvailable("ABC", 1)).thenReturn(0);

        assertThatCode(() -> service.reserve("ABC", 1, "key-5")).doesNotThrowAnyException();
    }

    @Test
    void blankKeyIsBadRequest() {
        assertThatThrownBy(() -> service.reserve("ABC", 1, " "))
                .isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode")
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
