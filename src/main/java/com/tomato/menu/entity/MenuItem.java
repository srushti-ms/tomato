package com.tomato.menu.entity;




import com.tomato.restaurant.entity.*;
import com.tomato.menu.entity.*;
import com.tomato.menu.dto.*;
import com.tomato.restaurant.entity.RestaurantProfile;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "menu_items")
public class MenuItem {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "restaurant_id", nullable = false) private RestaurantProfile restaurant;
    @Column(nullable = false, length = 200) private String name;
    @Column(length = 1000) private String description;
    @Column(nullable = false, precision = 12, scale = 2) private BigDecimal price;
    @Column(name = "image_url", length = 2048) private String imageUrl;
    @Column(nullable = false) private boolean available;
    @Column(nullable = false, length = 80) private String category;
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @UpdateTimestamp @Column(name = "updated_at", nullable = false) private Instant updatedAt;

    protected MenuItem() {}
    public MenuItem(RestaurantProfile restaurant, MenuDtos.ItemRequest request) {
        this.restaurant = restaurant;
        update(request);
    }
    public void update(MenuDtos.ItemRequest r) {
        name = r.name().trim(); description = r.description(); price = r.price();
        imageUrl = r.imageUrl(); available = r.available() == null || r.available(); category = r.category().trim();
    }
    public void deactivate() { available = false; }
    public UUID getId() { return id; }
    public RestaurantProfile getRestaurant() { return restaurant; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public BigDecimal getPrice() { return price; }
    public String getImageUrl() { return imageUrl; }
    public boolean isAvailable() { return available; }
    public String getCategory() { return category; }
}
