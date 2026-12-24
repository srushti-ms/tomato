package com.tomato.user.entity;





import com.tomato.rider.entity.*;
import com.tomato.restaurant.entity.*;
import com.tomato.user.entity.*;
import com.tomato.user.dto.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "users")
public class User {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    @Convert(converter = RoleConverter.class)
    @Column(nullable = false)
    private Role role;

    @Column(length = 500)
    private String address;
    private Double latitude;
    private Double longitude;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToOne(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private LoginInfo login;
    @OneToOne(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private RestaurantProfile restaurantProfile;
    @OneToOne(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private RiderProfile riderProfile;

    protected User() {}

    public User(String email, Role role, String address, Double latitude, Double longitude) {
        this.email = email;
        this.role = role;
        this.address = address;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public void initializeLogin(String hash) { login = new LoginInfo(this, hash); }
    public void initializeRestaurant(String name, String description) {
        restaurantProfile = new RestaurantProfile(this, name, description);
    }
    public void initializeRider() { riderProfile = new RiderProfile(this); }

    public UUID getId() { return id; }
    public String getEmail() { return email; }
    public Role getRole() { return role; }
    public String getAddress() { return address; }
    public void updateLocation(double latitude, double longitude) { this.latitude=latitude; this.longitude=longitude; }
    public Double getLatitude() { return latitude; }
    public Double getLongitude() { return longitude; }
    public LoginInfo getLogin() { return login; }
    public RestaurantProfile getRestaurantProfile() { return restaurantProfile; }
    public RiderProfile getRiderProfile() { return riderProfile; }
}
