package com.baiwei.entity;
import com.baomidou.mybatisplus.annotation.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("group_room")
public class GroupRoom {
    @TableId(type = IdType.AUTO) private Long id;
    private String name;
    private Long merchantId;
    private Long ownerId;
    private String diningType;
    private Integer plannedCount;
    private BigDecimal budget;
    private LocalDateTime deadline;
    private String inviteCode;
    private Boolean inviteResetUsed;
    private String status;
    @TableLogic private Integer deleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Long getMerchantId() { return merchantId; }
    public void setMerchantId(Long merchantId) { this.merchantId = merchantId; }
    public Long getOwnerId() { return ownerId; }
    public void setOwnerId(Long ownerId) { this.ownerId = ownerId; }
    public String getDiningType() { return diningType; }
    public void setDiningType(String diningType) { this.diningType = diningType; }
    public Integer getPlannedCount() { return plannedCount; }
    public void setPlannedCount(Integer plannedCount) { this.plannedCount = plannedCount; }
    public BigDecimal getBudget() { return budget; }
    public void setBudget(BigDecimal budget) { this.budget = budget; }
    public LocalDateTime getDeadline() { return deadline; }
    public void setDeadline(LocalDateTime deadline) { this.deadline = deadline; }
    public String getInviteCode() { return inviteCode; }
    public void setInviteCode(String inviteCode) { this.inviteCode = inviteCode; }
    public Boolean getInviteResetUsed() { return inviteResetUsed; }
    public void setInviteResetUsed(Boolean inviteResetUsed) { this.inviteResetUsed = inviteResetUsed; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Integer getDeleted() { return deleted; }
    public void setDeleted(Integer deleted) { this.deleted = deleted; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
