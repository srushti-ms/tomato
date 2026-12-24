package com.tomato.order.entity;




import com.tomato.menu.entity.*;
import com.tomato.order.entity.*;
import com.tomato.order.dto.*;
import com.tomato.menu.entity.MenuItem;
import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name="order_items")
public class OrderItem extends OrderRecord {
    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="order_id", nullable=false) private FoodOrder order;
    @ManyToOne(fetch=FetchType.LAZY, optional=false)
    @JoinColumn(name="menu_item_id", nullable=false) private MenuItem menuItem;
    @Column(name="item_name", nullable=false, length=200) private String itemName;
    @Column(name="unit_price", nullable=false, precision=12, scale=2) private BigDecimal unitPrice;
    @Column(nullable=false) private int quantity;
    protected OrderItem() {}
    OrderItem(FoodOrder order, MenuItem item, int quantity) {
        this.order=order; this.menuItem=item; this.itemName=item.getName();
        this.unitPrice=item.getPrice(); this.quantity=quantity;
    }
    public MenuItem getMenuItem() { return menuItem; }
    public String getItemName() { return itemName; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public int getQuantity() { return quantity; }
}
