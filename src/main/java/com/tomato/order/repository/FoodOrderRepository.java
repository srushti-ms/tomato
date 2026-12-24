package com.tomato.order.repository;



import com.tomato.order.repository.*;
import com.tomato.order.entity.*;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface FoodOrderRepository extends JpaRepository<FoodOrder, UUID> {
    Page<FoodOrder> findByCustomer_Id(UUID customerId, Pageable pageable);
    Page<FoodOrder> findByRestaurant_Id(UUID restaurantId, Pageable pageable);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from FoodOrder o where o.id = :id")
    Optional<FoodOrder> lockById(@Param("id") UUID id);
}
