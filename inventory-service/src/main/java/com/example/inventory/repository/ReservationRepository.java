package com.example.inventory.repository;

import com.example.inventory.model.Reservation;
import com.example.inventory.model.ReservationStatus;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReservationRepository extends JpaRepository<Reservation, String> {

    /** Confirms only while the hold is still live. Returns 1 if confirmed, 0 otherwise. */
    @Modifying(clearAutomatically = true)
    @Query("update Reservation r set r.status = com.example.inventory.model.ReservationStatus.CONFIRMED, "
            + "r.expiresAt = null where r.idempotencyKey = :key "
            + "and r.status = com.example.inventory.model.ReservationStatus.HELD and r.expiresAt > :now")
    int confirmIfLive(@Param("key") String key, @Param("now") Instant now);

    /** Releases only an expired hold. Returns 1 if this call released it, 0 if it was already settled. */
    @Modifying(clearAutomatically = true)
    @Query("update Reservation r set r.status = com.example.inventory.model.ReservationStatus.RELEASED "
            + "where r.idempotencyKey = :key "
            + "and r.status = com.example.inventory.model.ReservationStatus.HELD and r.expiresAt <= :now")
    int releaseIfExpired(@Param("key") String key, @Param("now") Instant now);

    List<Reservation> findTop50ByStatusAndExpiresAtBefore(ReservationStatus status, Instant now);

    long countByStatus(ReservationStatus status);
}
