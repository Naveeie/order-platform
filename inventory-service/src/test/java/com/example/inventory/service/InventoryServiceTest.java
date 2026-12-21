package com.example.inventory.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.inventory.model.InventoryItem;
import com.example.inventory.repository.InventoryRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class InventoryServiceTest {

    private final InventoryRepository repo = mock(InventoryRepository.class);
    private final InventoryService service = new InventoryService(repo);

    @Test
    void reserveSucceedsWhenStockIsDecremented() {
        when(repo.decrementIfAvailable("ABC", 2)).thenReturn(1);

        assertThatCode(() -> service.reserve("ABC", 2)).doesNotThrowAnyException();
    }

    @Test
    void reserveReturnsConflictWhenStockIsInsufficient() {
        when(repo.decrementIfAvailable(anyString(), anyInt())).thenReturn(0);
        when(repo.findById("ABC")).thenReturn(Optional.of(new InventoryItem("ABC", 1, 500)));

        assertThatThrownBy(() -> service.reserve("ABC", 5))
                .isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode")
                .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void reserveReturnsNotFoundForUnknownSku() {
        when(repo.decrementIfAvailable(anyString(), anyInt())).thenReturn(0);
        when(repo.findById("NOPE")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reserve("NOPE", 1))
                .isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode")
                .isEqualTo(HttpStatus.NOT_FOUND);
    }
}
