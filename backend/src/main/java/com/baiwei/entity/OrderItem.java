package com.baiwei.entity;
import com.baomidou.mybatisplus.annotation.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("order_item")
public class OrderItem {
    @TableId(type = IdType.AUTO) private Long id;
    private Long orderId;
    private Long dishId;
    private Long specId;
    private String dishName;
    private String specName;
    private BigDecimal price;
    private Integer quantity;
    private BigDecimal amount;
    private Long ownerId;
    private Boolean publicItem;
    /** Stock actually deducted at lock time; release restores exactly this. */
    private Integer stockDeducted;
    private LocalDateTime createdAt;
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public Long getDishId() { return dishId; }
    public void setDishId(Long dishId) { this.dishId = dishId; }
    public Long getSpecId() { return specId; }
    public void setSpecId(Long specId) { this.specId = specId; }
    public String getDishName() { return dishName; }
    public void setDishName(String dishName) { this.dishName = dishName; }
    public String getSpecName() { return specName; }
    public void setSpecName(String specName) { this.specName = specName; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public Integer getQuantity() { return quantity; }
    public void setQuantity(Integer quantity) { this.quantity = quantity; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public Long getOwnerId() { return ownerId; }
    public void setOwnerId(Long ownerId) { this.ownerId = ownerId; }
    public Boolean getPublicItem() { return publicItem; }
    public void setPublicItem(Boolean publicItem) { this.publicItem = publicItem; }
    public Integer getStockDeducted() { return stockDeducted; }
    public void setStockDeducted(Integer stockDeducted) { this.stockDeducted = stockDeducted; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
