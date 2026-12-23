package com.example.inventory.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.inventory.model.InventoryItem;
import com.example.inventory.model.Reservation;
import com.example.inventory.model.ReservationStatus;
import com.example.inventory.repository.InventoryRepository;
import com.example.inventory.repository.ReservationRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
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
    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
    private final InventoryService service =
            new InventoryService(inventory, reservations, transactions, Duration.ofMinutes(15), metrics);

    private static Reservation liveHold(String key, String sku, int quantity) {
        return new Reservation(key, sku, quantity, ReservationStatus.HELD, Instant.now().plusSeconds(600));
    }

    private static Reservation expiredHold(String key, String sku, int quantity) {
        return new Reservation(key, sku, quantity, ReservationStatus.HELD, Instant.now().minusSeconds(60));
    }

    @Test
    void reserveDecrementsStockAndPlacesAHold() {
        when(reservations.findById("key-1")).thenReturn(Optional.empty());
        when(inventory.decrementIfAvailable("ABC", 2)).thenReturn(1);

        assertThatCode(() -> service.reserve("ABC", 2, "key-1")).doesNotThrowAnyException();

        verify(reservations).saveAndFlush(any(Reservation.class));
    }

    @Test
    void repeatWithLiveHoldDoesNotDecrementAgain() {
        when(reservations.findById("key-1")).thenReturn(Optional.of(liveHold("key-1", "ABC", 2)));

        assertThatCode(() -> service.reserve("ABC", 2, "key-1")).doesNotThrowAnyException();

        verify(inventory, never()).decrementIfAvailable(anyString(), anyInt());
    }

    @Test
    void repeatWithExpiredHoldIsGoneAndDoesNotTakeStockAgain() {
        when(reservations.findById("key-1")).thenReturn(Optional.of(expiredHold("key-1", "ABC", 2)));

        assertThatThrownBy(() -> service.reserve("ABC", 2, "key-1"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode")
                .isEqualTo(HttpStatus.GONE);
        verify(inventory, never()).decrementIfAvailable(anyString(), anyInt());
    }

    @Test
    void sameKeyWithDifferentBodyIsUnprocessable() {
        when(reservations.findById("key-1")).thenReturn(Optional.of(liveHold("key-1", "ABC", 2)));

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
        // The concurrent request with this key committed its hold and took the last unit,
        // so the decrement matches nothing. The committed hold is the answer, not a conflict.
        when(reservations.findById("key-5")).thenReturn(Optional.empty(), Optional.of(liveHold("key-5", "ABC", 1)));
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

    @Test
    void confirmSucceedsWhileHoldIsLive() {
        when(reservations.confirmIfLive(eq("key-6"), any(Instant.class))).thenReturn(1);

        assertThatCode(() -> service.confirm("key-6")).doesNotThrowAnyException();
    }

    @Test
    void confirmAfterExpiryIsGone() {
        when(reservations.confirmIfLive(eq("key-7"), any(Instant.class))).thenReturn(0);
        when(reservations.findById("key-7")).thenReturn(Optional.of(expiredHold("key-7", "ABC", 1)));

        assertThatThrownBy(() -> service.confirm("key-7"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode")
                .isEqualTo(HttpStatus.GONE);
    }

    @Test
    void confirmingAnAlreadyConfirmedReservationIsIdempotent() {
        when(reservations.confirmIfLive(eq("key-8"), any(Instant.class))).thenReturn(0);
        when(reservations.findById("key-8")).thenReturn(Optional.of(
                new Reservation("key-8", "ABC", 1, ReservationStatus.CONFIRMED, null)));

        assertThatCode(() -> service.confirm("key-8")).doesNotThrowAnyException();
    }

    @Test
    void releaseReturnsStockOfExpiredHolds() {
        Reservation hold = expiredHold("key-9", "ABC", 3);
        when(reservations.findTop50ByStatusAndExpiresAtBefore(eq(ReservationStatus.HELD), any(Instant.class)))
                .thenReturn(List.of(hold));
        when(reservations.releaseIfExpired(eq("key-9"), any(Instant.class))).thenReturn(1);

        int released = service.releaseExpiredHolds();

        assertThatCode(() -> verify(inventory).restore("ABC", 3)).doesNotThrowAnyException();
        org.assertj.core.api.Assertions.assertThat(released).isEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(
                metrics.counter("inventory.holds", "event", "released").count()).isEqualTo(1.0);
    }

    @Test
    void releaseSkipsHoldsSettledInTheMeantime() {
        Reservation hold = expiredHold("key-10", "ABC", 3);
        when(reservations.findTop50ByStatusAndExpiresAtBefore(eq(ReservationStatus.HELD), any(Instant.class)))
                .thenReturn(List.of(hold));
        when(reservations.releaseIfExpired(eq("key-10"), any(Instant.class))).thenReturn(0);

        int released = service.releaseExpiredHolds();

        verify(inventory, never()).restore(anyString(), anyInt());
        org.assertj.core.api.Assertions.assertThat(released).isZero();
    }
}
