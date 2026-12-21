package com.baiwei.entity;
import com.baomidou.mybatisplus.annotation.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("order_master")
public class OrderMaster {
    @TableId(type = IdType.AUTO) private Long id;
    private String orderNo;
    private Long roomId;
    private Long merchantId;
    private Long ownerId;
    private String splitType;
    private BigDecimal itemsTotal;
    private BigDecimal publicTotal;
    private BigDecimal packagingFee;
    private BigDecimal discount;
    private BigDecimal totalAmount;
    private String payStatus;
    private String fulfillStatus;
    private LocalDateTime payDeadline;
    private LocalDateTime paidTime;
    private LocalDateTime acceptDeadline;
    private String rejectReason;
    private LocalDateTime completedTime;
    private Boolean stockReleased;
    private String idempotencyKey;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getOrderNo() { return orderNo; }
    public void setOrderNo(String orderNo) { this.orderNo = orderNo; }
    public Long getRoomId() { return roomId; }
    public void setRoomId(Long roomId) { this.roomId = roomId; }
    public Long getMerchantId() { return merchantId; }
    public void setMerchantId(Long merchantId) { this.merchantId = merchantId; }
    public Long getOwnerId() { return ownerId; }
    public void setOwnerId(Long ownerId) { this.ownerId = ownerId; }
    public String getSplitType() { return splitType; }
    public void setSplitType(String splitType) { this.splitType = splitType; }
    public BigDecimal getItemsTotal() { return itemsTotal; }
    public void setItemsTotal(BigDecimal itemsTotal) { this.itemsTotal = itemsTotal; }
    public BigDecimal getPublicTotal() { return publicTotal; }
    public void setPublicTotal(BigDecimal publicTotal) { this.publicTotal = publicTotal; }
    public BigDecimal getPackagingFee() { return packagingFee; }
    public void setPackagingFee(BigDecimal packagingFee) { this.packagingFee = packagingFee; }
    public BigDecimal getDiscount() { return discount; }
    public void setDiscount(BigDecimal discount) { this.discount = discount; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public void setTotalAmount(BigDecimal totalAmount) { this.totalAmount = totalAmount; }
    public String getPayStatus() { return payStatus; }
    public void setPayStatus(String payStatus) { this.payStatus = payStatus; }
    public String getFulfillStatus() { return fulfillStatus; }
    public void setFulfillStatus(String fulfillStatus) { this.fulfillStatus = fulfillStatus; }
    public LocalDateTime getPayDeadline() { return payDeadline; }
    public void setPayDeadline(LocalDateTime payDeadline) { this.payDeadline = payDeadline; }
    public LocalDateTime getPaidTime() { return paidTime; }
    public void setPaidTime(LocalDateTime paidTime) { this.paidTime = paidTime; }
    public LocalDateTime getAcceptDeadline() { return acceptDeadline; }
    public void setAcceptDeadline(LocalDateTime acceptDeadline) { this.acceptDeadline = acceptDeadline; }
    public String getRejectReason() { return rejectReason; }
    public void setRejectReason(String rejectReason) { this.rejectReason = rejectReason; }
    public LocalDateTime getCompletedTime() { return completedTime; }
    public void setCompletedTime(LocalDateTime completedTime) { this.completedTime = completedTime; }
    public Boolean getStockReleased() { return stockReleased; }
    public void setStockReleased(Boolean stockReleased) { this.stockReleased = stockReleased; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
