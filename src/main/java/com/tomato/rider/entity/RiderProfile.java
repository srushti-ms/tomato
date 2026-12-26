package com.tomato.rider.entity;




import com.tomato.user.entity.*;
import com.tomato.rider.entity.*;
import com.tomato.rider.dto.*;
import jakarta.persistence.*;
import java.util.UUID;
import java.time.Instant;

@Entity
@Table(name = "rider_profiles")
public class RiderProfile {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;
    @Column(nullable = false)
    private int capacity = 2;
    @Column(nullable = false)
    private boolean available = true;
    @Column(name="last_location_at") private Instant lastLocationAt;
    @Column(name="online_since") private Instant onlineSince=Instant.now();

    protected RiderProfile() {}
    public RiderProfile(User user) { this.user = user; }
    public UUID getId() { return id; }
    public Instant getLastLocationAt() { return lastLocationAt; }
    public void setAvailability(boolean available, Instant now) {
        this.available=available; this.onlineSince=available ? now : null;
    }
    public void recordLocation(Instant now) { lastLocationAt=now; }
    public int getCapacity() { return capacity; }
    public void setCapacity(int capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("Capacity must be positive");
        this.capacity = capacity;
    }
    public boolean isAvailable() { return available; }
}
