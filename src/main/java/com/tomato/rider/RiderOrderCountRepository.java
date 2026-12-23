package com.tomato.rider;

import com.tomato.order.FoodOrder;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface RiderOrderCountRepository extends JpaRepository<FoodOrder, UUID> {
    @Query("select count(o) from FoodOrder o where o.assignedRider.id=:id and o.status in " +
           "(com.tomato.order.OrderStatus.PLACED, com.tomato.order.OrderStatus.ACCEPTED, " +
           "com.tomato.order.OrderStatus.READY, com.tomato.order.OrderStatus.PICKED_UP)")
    long activeCount(@Param("id") UUID riderId);
    boolean existsByIdAndAssignedRider_User_Id(UUID id, UUID userId);
}
