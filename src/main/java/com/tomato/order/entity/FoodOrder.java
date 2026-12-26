package com.tomato.order.entity;




import com.tomato.menu.entity.*;
import com.tomato.order.entity.*;
import com.tomato.order.dto.*;
import com.tomato.menu.entity.MenuItem;
import com.tomato.order.entity.OrderPaymentStatus;
import com.tomato.user.entity.*;
import com.tomato.user.repository.*;
import com.tomato.user.dto.*;
import com.tomato.restaurant.entity.*;
import com.tomato.rider.entity.*;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name="orders")
public class FoodOrder extends OrderRecord {
    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="customer_id", nullable=false) private User customer;
    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="restaurant_id", nullable=false) private RestaurantProfile restaurant;
    @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="assigned_rider_id") private RiderProfile assignedRider;
    @Enumerated(EnumType.STRING) @Column(nullable=false, length=20) private OrderStatus status;
    @Enumerated(EnumType.STRING) @Column(name="payment_status", nullable=false, length=20)
    private OrderPaymentStatus paymentStatus=OrderPaymentStatus.UNPAID;
    @Column(nullable=false, precision=16, scale=2) private BigDecimal total;
    @OneToMany(mappedBy="order", cascade=CascadeType.ALL)
    @OrderBy("id ASC") private List<OrderItem> items = new ArrayList<>();
    @OneToMany(mappedBy="order", cascade=CascadeType.ALL)
    @OrderBy("createdAt ASC, id ASC") private List<OrderStatusHistory> history = new ArrayList<>();

    protected FoodOrder() {}
    public FoodOrder(User customer, RestaurantProfile restaurant) {
        this.customer=customer; this.restaurant=restaurant; status=OrderStatus.PLACED; total=BigDecimal.ZERO;
        history.add(new OrderStatusHistory(this, null, status, customer, Role.CUSTOMER));
    }
    public void addItem(MenuItem item, int quantity) {
        items.add(new OrderItem(this, item, quantity));
        total=total.add(item.getPrice().multiply(BigDecimal.valueOf(quantity)));
    }
    public void changeStatus(OrderStatus next, User actor, Role role) {
        history.add(new OrderStatusHistory(this, status, next, actor, role)); status=next;
    }
    public RiderProfile getAssignedRider() { return assignedRider; }
    public void assignRider(RiderProfile rider) {
        if (assignedRider != null || status != OrderStatus.READY || paymentStatus != OrderPaymentStatus.PAID)
            throw new IllegalStateException("Order cannot be assigned");
        assignedRider=rider;
    }
    public User getCustomer() { return customer; }
    public RestaurantProfile getRestaurant() { return restaurant; }
    public OrderStatus getStatus() { return status; }
    public OrderPaymentStatus getPaymentStatus() { return paymentStatus; }
    public void markPaymentPending() {
        if (paymentStatus != OrderPaymentStatus.UNPAID) throw new IllegalStateException("Invalid payment transition");
        paymentStatus=OrderPaymentStatus.PENDING;
    }
    public void markPaymentPaid() {
        if (paymentStatus != OrderPaymentStatus.PENDING) throw new IllegalStateException("Invalid payment transition");
        paymentStatus=OrderPaymentStatus.PAID;
    }
    public void markPaymentFailed() {
        if (paymentStatus != OrderPaymentStatus.PENDING) throw new IllegalStateException("Invalid payment transition");
        paymentStatus=OrderPaymentStatus.FAILED;
    }
    public void markPaymentRetry() {
        if (paymentStatus != OrderPaymentStatus.FAILED) throw new IllegalStateException("Only a failed payment can be retried");
        paymentStatus=OrderPaymentStatus.PENDING;
    }
    public BigDecimal getTotal() { return total; }
    public List<OrderItem> getItems() { return items; }
    public List<OrderStatusHistory> getHistory() { return history; }
}
