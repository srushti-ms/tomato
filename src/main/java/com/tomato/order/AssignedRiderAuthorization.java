package com.tomato.order;

import com.tomato.rider.RiderOrderCountRepository;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class AssignedRiderAuthorization implements RiderOrderAuthorization {
    private final RiderOrderCountRepository orders;
    public AssignedRiderAuthorization(RiderOrderCountRepository orders) { this.orders=orders; }
    @Override public boolean isAssigned(UUID riderId, UUID orderId) {
        return orders.existsByIdAndAssignedRider_User_Id(orderId,riderId);
    }
}
