package com.tomato.order.entity;




import com.tomato.user.entity.*;
import com.tomato.order.entity.*;
import com.tomato.order.dto.*;
import com.tomato.user.entity.User;
import jakarta.persistence.*;

@Entity
@Table(name="idempotency_records", uniqueConstraints=@UniqueConstraint(columnNames={"customer_id","request_key"}))
public class IdempotencyRecord extends OrderRecord {
    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="customer_id", nullable=false) private User customer;
    @Column(name="request_key", nullable=false, length=128) private String requestKey;
    @Column(name="payload_hash", nullable=false, length=64) private String payloadHash;
    @OneToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="order_id", nullable=false, unique=true) private FoodOrder order;
    protected IdempotencyRecord() {}
    public IdempotencyRecord(User customer, String key, String hash, FoodOrder order) {
        this.customer=customer; requestKey=key; payloadHash=hash; this.order=order;
    }
    public String getPayloadHash() { return payloadHash; }
    public FoodOrder getOrder() { return order; }
}
