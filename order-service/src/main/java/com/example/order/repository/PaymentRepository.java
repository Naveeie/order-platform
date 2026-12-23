package com.example.order.repository;

import com.example.order.model.Payment;
import com.example.order.model.PaymentStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    Optional<Payment> findByIdempotencyKey(String idempotencyKey);

    boolean existsByOrderIdAndStatus(UUID orderId, PaymentStatus status);

    List<Payment> findByOrderIdAndOwnerIdOrderByCreatedAtDesc(UUID orderId, String ownerId);
}
