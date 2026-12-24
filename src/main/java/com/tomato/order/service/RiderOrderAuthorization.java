package com.tomato.order.service;





import com.tomato.order.service.*;
import com.tomato.order.repository.*;
import com.tomato.order.entity.*;
import com.tomato.order.dto.*;
import java.util.UUID;

/** Assignment is introduced in a later phase. Deny access until an assignment can be verified. */
public interface RiderOrderAuthorization {
    boolean isAssigned(UUID riderId, UUID orderId);
}
