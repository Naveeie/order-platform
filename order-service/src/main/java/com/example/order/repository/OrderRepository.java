package com.example.order.repository;

import com.example.order.model.Order;
import com.example.order.model.OrderStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    List<Order> findByOwnerIdOrderByCreatedAtDesc(String ownerId);

    Optional<Order> findByIdAndOwnerId(UUID id, String ownerId);

    /** Row lock, so two payment requests for the same order run one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id and o.ownerId = :ownerId")
    Optional<Order> findByIdAndOwnerIdForUpdate(@Param("id") UUID id, @Param("ownerId") String ownerId);

    Optional<Order> findByOwnerIdAndIdempotencyKey(String ownerId, String idempotencyKey);

    List<Order> findTop20ByStatusAndCreatedAtBeforeOrderByCreatedAtAsc(OrderStatus status, Instant cutoff);

    long countByStatus(OrderStatus status);

    Optional<Order> findTop1ByStatusOrderByCreatedAtAsc(OrderStatus status);

    @Modifying
    @Query("update Order o set o.idempotencyKey = null, o.requestFingerprint = null "
            + "where o.createdAt < :cutoff and o.idempotencyKey is not null")
    int clearIdempotencyKeysCreatedBefore(@Param("cutoff") Instant cutoff);
}
