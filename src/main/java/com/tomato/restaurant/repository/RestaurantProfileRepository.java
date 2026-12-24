package com.tomato.restaurant.repository;



import com.tomato.restaurant.repository.*;
import com.tomato.restaurant.entity.*;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface RestaurantProfileRepository extends JpaRepository<RestaurantProfile, UUID> {
    Optional<RestaurantProfile> findByUser_Id(UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RestaurantProfile r where r.user.id = :id")
    Optional<RestaurantProfile> lockByUserId(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RestaurantProfile r where r.id = :id")
    Optional<RestaurantProfile> lockById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select r from RestaurantProfile r where r.id = :id")
    Optional<RestaurantProfile> readLockById(@Param("id") UUID id);
}
