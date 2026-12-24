package com.tomato.user.dto;
import com.tomato.user.entity.*;
import com.tomato.user.repository.*;
import com.tomato.user.dto.*;
import com.tomato.restaurant.entity.*;
import com.tomato.rider.entity.*;
import java.util.UUID;
public record UserResponse(UUID id, String email, Role role, String address, Double latitude, Double longitude) {
    public static UserResponse from(User u) {
        return new UserResponse(u.getId(), u.getEmail(), u.getRole(), u.getAddress(), u.getLatitude(), u.getLongitude());
    }
}
