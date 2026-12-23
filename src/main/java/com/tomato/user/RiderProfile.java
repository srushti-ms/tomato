package com.tomato.user;

import jakarta.persistence.*;
import java.util.UUID;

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

    protected RiderProfile() {}
    RiderProfile(User user) { this.user = user; }
    public int getCapacity() { return capacity; }
    public boolean isAvailable() { return available; }
}
