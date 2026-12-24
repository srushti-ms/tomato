package com.tomato.menu.repository;



import com.tomato.menu.repository.*;
import com.tomato.menu.entity.*;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MenuItemRepository extends JpaRepository<MenuItem, UUID> {
    Optional<MenuItem> findByIdAndRestaurant_Id(UUID id, UUID restaurantId);
    List<MenuItem> findByRestaurant_IdOrderByNameAsc(UUID restaurantId);
    List<MenuItem> findByRestaurant_IdAndAvailableTrueOrderByNameAsc(UUID restaurantId);
}
