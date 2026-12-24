package com.tomato.order.service;





import com.tomato.order.service.*;
import com.tomato.order.repository.*;
import com.tomato.order.entity.*;
import com.tomato.order.dto.*;
import com.tomato.order.repository.RiderOrderCountRepository;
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
