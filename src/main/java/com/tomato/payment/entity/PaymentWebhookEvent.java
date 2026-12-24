package com.tomato.payment.entity;



import com.tomato.payment.entity.*;
import com.tomato.payment.dto.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(name="payment_webhook_events")
public class PaymentWebhookEvent {
    @Id @Column(name="event_id", length=200) private String id;
    @Column(name="order_id", nullable=false) private UUID orderId;
    @Column(name="event_type", nullable=false, length=30) private String type;
    @Column(name="amount_minor", nullable=false) private long amount;
    @Column(nullable=false, length=30) private String outcome;
    @CreationTimestamp @Column(name="created_at", nullable=false, updatable=false) private Instant createdAt;
    protected PaymentWebhookEvent() {}
    public boolean matches(UUID orderId, String type, long amount) {
        return this.orderId.equals(orderId) && this.type.equals(type) && this.amount == amount;
    }
}
