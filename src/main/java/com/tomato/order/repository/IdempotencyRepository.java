package com.tomato.order.repository;



import com.tomato.order.repository.*;
import com.tomato.order.entity.*;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IdempotencyRepository extends JpaRepository<IdempotencyRecord, UUID> {
    Optional<IdempotencyRecord> findByCustomer_IdAndRequestKey(UUID customerId, String key);
}
