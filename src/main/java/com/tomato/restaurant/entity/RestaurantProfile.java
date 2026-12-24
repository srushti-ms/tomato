package com.tomato.restaurant.entity;




import com.tomato.user.entity.*;
import com.tomato.restaurant.entity.*;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "restaurant_profiles")
public class RestaurantProfile {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;
    @Column(name = "restaurant_name", nullable = false, length = 200)
    private String restaurantName;
    @Column(length = 1000)
    private String description;

    @Column(nullable = false)
    private boolean active = true;

    protected RestaurantProfile() {}
    public RestaurantProfile(User user, String restaurantName, String description) {
        this.user = user;
        this.restaurantName = restaurantName;
        this.description = description;
    }
    public Double getPickupLatitude() { return user.getLatitude(); }
    public Double getPickupLongitude() { return user.getLongitude(); }
    public void updatePickupLocation(double latitude,double longitude) { user.updateLocation(latitude,longitude); }
    public UUID getId() { return id; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public String getRestaurantName() { return restaurantName; }
}
