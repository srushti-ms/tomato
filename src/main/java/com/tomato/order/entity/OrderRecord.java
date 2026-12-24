package com.tomato.order.entity;



import com.tomato.order.entity.*;
import com.tomato.order.dto.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@MappedSuperclass
public abstract class OrderRecord {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @CreationTimestamp @Column(name="created_at", nullable=false, updatable=false) private Instant createdAt;
    @UpdateTimestamp @Column(name="updated_at", nullable=false) private Instant updatedAt;
    public UUID getId() { return id; }
    public Instant getCreatedAt() { return createdAt; }
}
