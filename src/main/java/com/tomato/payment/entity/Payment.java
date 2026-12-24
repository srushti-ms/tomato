package com.tomato.payment.entity;




import com.tomato.order.entity.*;
import com.tomato.payment.entity.*;
import com.tomato.payment.dto.*;
import com.tomato.order.entity.FoodOrder;
import com.tomato.order.entity.OrderRecord;
import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name="payments")
public class Payment extends OrderRecord {
    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="order_id", nullable=false) private FoodOrder order;
    @Column(name="provider_reference", nullable=false, unique=true, length=100) private String reference;
    @Enumerated(EnumType.STRING) @Column(nullable=false, length=20) private PaymentStatus status;
    @Column(name="amount_minor", nullable=false) private long amountMinor;

    protected Payment() {}
    public Payment(FoodOrder order, long amountMinor) {
        this.order=order; this.amountMinor=amountMinor;
        this.reference="mock_" + UUID.randomUUID(); this.status=PaymentStatus.PENDING;
    }
    public void complete(boolean success) {
        if (status != PaymentStatus.PENDING) throw new IllegalStateException("Payment is already completed");
        status=success ? PaymentStatus.SUCCEEDED : PaymentStatus.FAILED;
    }
    public String getReference() { return reference; }
    public PaymentStatus getStatus() { return status; }
    public long getAmountMinor() { return amountMinor; }
}
