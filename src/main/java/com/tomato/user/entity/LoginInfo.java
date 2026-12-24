package com.tomato.user.entity;



import com.tomato.user.entity.*;
import com.tomato.user.dto.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "login_info")
public class LoginInfo {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;
    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected LoginInfo() {}
    LoginInfo(User user, String passwordHash) {
        this.user = user;
        this.passwordHash = passwordHash;
    }
    public String getPasswordHash() { return passwordHash; }
}
