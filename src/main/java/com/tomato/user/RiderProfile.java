package com.tomato.user;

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
    RiderProfile(User user) { this.user = user; }
    public UUID getId() { return id; }
    public Instant getLastLocationAt() { return lastLocationAt; }
    public void setAvailability(boolean available, Instant now) {
        this.available=available; this.onlineSince=available ? now : null;
    }
    public void recordLocation(Instant now) { lastLocationAt=now; }
    public int getCapacity() { return capacity; }
    public boolean isAvailable() { return available; }
}
