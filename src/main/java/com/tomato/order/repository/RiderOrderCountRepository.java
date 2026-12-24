package com.tomato.order.repository;



import com.tomato.order.repository.*;
import com.tomato.order.entity.*;
import com.tomato.order.entity.FoodOrder;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface RiderOrderCountRepository extends JpaRepository<FoodOrder, UUID>, com.tomato.rider.service.ActiveRiderOrderCounter {
    @Query("select count(o) from FoodOrder o where o.assignedRider.id=:id and o.status in " +
           "(com.tomato.order.entity.OrderStatus.PLACED, com.tomato.order.entity.OrderStatus.ACCEPTED, " +
           "com.tomato.order.entity.OrderStatus.READY, com.tomato.order.entity.OrderStatus.PICKED_UP)")
    long activeCount(@Param("id") UUID riderId);
    boolean existsByIdAndAssignedRider_User_Id(UUID id, UUID userId);
}
