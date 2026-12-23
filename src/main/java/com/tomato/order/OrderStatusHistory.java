package com.tomato.order;

import com.tomato.user.Role;
import com.tomato.user.User;
import jakarta.persistence.*;

@Entity
@Table(name="order_status_history")
public class OrderStatusHistory extends OrderRecord {
    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="order_id", nullable=false) private FoodOrder order;
    @Enumerated(EnumType.STRING) @Column(name="previous_status", length=20) private OrderStatus previousStatus;
    @Enumerated(EnumType.STRING) @Column(name="new_status", nullable=false, length=20) private OrderStatus newStatus;
    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="actor_id", nullable=false) private User actor;
    @Enumerated(EnumType.STRING) @Column(name="actor_role", nullable=false, length=20) private Role actorRole;
    protected OrderStatusHistory() {}
    OrderStatusHistory(FoodOrder order, OrderStatus previous, OrderStatus next, User actor, Role role) {
        this.order=order; previousStatus=previous; newStatus=next; this.actor=actor; actorRole=role;
    }
    public OrderStatus getPreviousStatus() { return previousStatus; }
    public OrderStatus getNewStatus() { return newStatus; }
    public User getActor() { return actor; }
    public Role getActorRole() { return actorRole; }
}
