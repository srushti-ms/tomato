package com.tomato.payment.repository;



import com.tomato.payment.repository.*;
import com.tomato.payment.entity.*;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    Optional<Payment> findByOrder_IdAndStatus(UUID orderId, PaymentStatus status);
}
