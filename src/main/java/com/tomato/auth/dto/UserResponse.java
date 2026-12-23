package com.tomato.auth.dto;
import com.tomato.user.*;
import java.util.UUID;
public record UserResponse(UUID id, String email, Role role, String address, Double latitude, Double longitude) {
    public static UserResponse from(User u) {
        return new UserResponse(u.getId(), u.getEmail(), u.getRole(), u.getAddress(), u.getLatitude(), u.getLongitude());
    }
}
