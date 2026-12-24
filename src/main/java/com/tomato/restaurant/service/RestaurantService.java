package com.tomato.restaurant.service;

import com.tomato.common.exception.ApiException;
import com.tomato.restaurant.entity.RestaurantProfile;
import com.tomato.restaurant.dto.PickupLocationRequest;
import com.tomato.restaurant.repository.RestaurantProfileRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RestaurantService {
    private final RestaurantProfileRepository restaurants;
    public RestaurantService(RestaurantProfileRepository restaurants) { this.restaurants = restaurants; }
    @Transactional public RestaurantProfile requireOwned(UUID userId) {
        return restaurants.lockByUserId(userId).orElseThrow(() -> ApiException.notFound("Restaurant not found"));
    }
    @Transactional(readOnly=true) public Optional<RestaurantProfile> findOwned(UUID userId) { return restaurants.findByUser_Id(userId); }
    @Transactional(readOnly=true) public RestaurantProfile requireActive(UUID id) {
        return restaurants.readLockById(id).filter(RestaurantProfile::isActive)
                .orElseThrow(() -> ApiException.notFound("Active restaurant not found"));
    }
    @Transactional(readOnly=true) public Optional<RestaurantProfile> findActive(UUID id) {
        return restaurants.findById(id).filter(RestaurantProfile::isActive);
    }
    @Transactional public void setActive(UUID id, boolean active) {
        restaurants.lockById(id).orElseThrow(() -> ApiException.notFound("Restaurant not found")).setActive(active);
    }
    @Transactional public PickupLocationRequest updatePickupLocation(UUID userId, PickupLocationRequest request) {
        var restaurant = requireOwned(userId);
        restaurant.updatePickupLocation(request.latitude(), request.longitude());
        return request;
    }
}
