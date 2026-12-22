package com.baiwei.service;

import com.baiwei.common.Req;
import com.baiwei.common.SplitCalculator;
import com.baiwei.entity.*;

import java.math.BigDecimal;
import java.util.*;

/** Entity -> API view maps (never exposes password hashes). */
public final class Views {
    private Views() {}

    static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(String.valueOf(kv[i]), kv[i + 1]);
        return m;
    }
    static BigDecimal money(BigDecimal v) { return SplitCalculator.money(v); }

    public static Map<String, Object> user(SysUser u) {
        return map("id", u.getId(), "username", u.getUsername(), "nickname", u.getNickname(),
                "role", u.getRole(), "phone", u.getPhone(), "avatar", u.getAvatar(),
                "taste", u.getTaste() == null ? "ANY" : u.getTaste(),
                "avoidTags", u.getAvoidTags(), "allergyTags", u.getAllergyTags(),
                "prefRemark", u.getPrefRemark(), "enabled", Boolean.TRUE.equals(u.getEnabled()),
                "createdAt", Req.fmt(u.getCreatedAt()));
    }

    public static Map<String, Object> merchant(Merchant m) {
        List<String> types = m.getDiningTypes() == null ? List.of()
                : Arrays.stream(m.getDiningTypes().split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        return map("id", m.getId(), "ownerUserId", m.getOwnerUserId(), "name", m.getName(),
                "intro", m.getIntro(), "phone", m.getPhone(), "open", Boolean.TRUE.equals(m.getOpen()),
                "diningTypes", types, "packagingFee", money(m.getPackagingFee()),
                "enabled", Boolean.TRUE.equals(m.getEnabled()));
    }

    public static Map<String, Object> category(DishCategory c) {
        return map("id", c.getId(), "merchantId", c.getMerchantId(), "name", c.getName(), "sort", c.getSort());
    }

    public static Map<String, Object> dish(Dish d, List<DishSpec> specs) {
        List<Map<String, Object>> ss = new ArrayList<>();
        for (DishSpec s : specs) ss.add(map("id", s.getId(), "name", s.getName(), "price", money(s.getPrice())));
        return map("id", d.getId(), "merchantId", d.getMerchantId(), "categoryId", d.getCategoryId(),
                "name", d.getName(), "description", d.getDescription(), "tags", d.getTags(),
                "onSale", Boolean.TRUE.equals(d.getOnSale()),
                "stockEnabled", Boolean.TRUE.equals(d.getStockEnabled()),
                "stock", d.getStock() == null ? 0 : d.getStock(), "specs", ss);
    }

    public static Map<String, Object> room(GroupRoom r) {
        return map("id", r.getId(), "name", r.getName(), "merchantId", r.getMerchantId(),
                "ownerId", r.getOwnerId(), "diningType", r.getDiningType(),
                "plannedCount", r.getPlannedCount(), "budget", money(r.getBudget()),
                "deadline", Req.fmt(r.getDeadline()), "inviteCode", r.getInviteCode(),
                "inviteResetUsed", Boolean.TRUE.equals(r.getInviteResetUsed()),
                "status", r.getStatus(), "createdAt", Req.fmt(r.getCreatedAt()));
    }

    public static Map<String, Object> cartItem(CartItem c, Dish dish, DishSpec spec) {
        BigDecimal price = spec == null ? money(c.getAddPrice()) : money(spec.getPrice());
        return map("id", c.getId(), "roomId", c.getRoomId(), "dishId", c.getDishId(),
                "dishName", dish == null ? null : dish.getName(),
                "specId", c.getSpecId(), "specName", spec == null ? null : spec.getName(),
                "price", price, "addPrice", money(c.getAddPrice()),
                "priceChanged", price.compareTo(money(c.getAddPrice())) != 0,
                "quantity", c.getQuantity(), "remark", c.getRemark(), "version", c.getVersion(),
                "ownerId", c.getOwnerId(), "publicItem", Boolean.TRUE.equals(c.getPublicItem()),
                "subtotal", money(price.multiply(BigDecimal.valueOf(c.getQuantity()))));
    }

    public static Map<String, Object> proposal(RoomProposal p, Dish dish, DishSpec spec, String proposerName,
                                               int voterCount, int support, int oppose, Boolean myVote) {
        return map("id", p.getId(), "roomId", p.getRoomId(), "proposerId", p.getProposerId(),
                "proposerName", proposerName, "dishId", p.getDishId(),
                "dishName", dish == null ? null : dish.getName(),
                "specId", p.getSpecId(), "specName", spec == null ? null : spec.getName(),
                "price", spec == null ? null : money(spec.getPrice()), "quantity", p.getQuantity(),
                "status", p.getStatus(), "deadline", Req.fmt(p.getDeadline()),
                "voterCount", voterCount, "supportCount", support, "opposeCount", oppose, "myVote", myVote);
    }

    public static Map<String, Object> order(OrderMaster o) {
        return map("id", o.getId(), "orderNo", o.getOrderNo(), "roomId", o.getRoomId(),
                "merchantId", o.getMerchantId(), "ownerId", o.getOwnerId(), "splitType", o.getSplitType(),
                "itemsTotal", money(o.getItemsTotal()), "publicTotal", money(o.getPublicTotal()),
                "packagingFee", money(o.getPackagingFee()), "discount", money(o.getDiscount()),
                "totalAmount", money(o.getTotalAmount()), "payStatus", o.getPayStatus(),
                "fulfillStatus", o.getFulfillStatus(), "payDeadline", Req.fmt(o.getPayDeadline()),
                "paidTime", Req.fmt(o.getPaidTime()), "acceptDeadline", Req.fmt(o.getAcceptDeadline()),
                "rejectReason", o.getRejectReason(), "completedTime", Req.fmt(o.getCompletedTime()),
                "createdAt", Req.fmt(o.getCreatedAt()));
    }

    public static Map<String, Object> orderItem(OrderItem i) {
        return map("id", i.getId(), "orderId", i.getOrderId(), "dishId", i.getDishId(), "specId", i.getSpecId(),
                "dishName", i.getDishName(), "specName", i.getSpecName(), "price", money(i.getPrice()),
                "quantity", i.getQuantity(), "amount", money(i.getAmount()),
                "ownerId", i.getOwnerId(), "publicItem", Boolean.TRUE.equals(i.getPublicItem()));
    }

    public static Map<String, Object> share(OrderShare s, String nickname, String payerNickname) {
        return map("id", s.getId(), "orderId", s.getOrderId(), "userId", s.getUserId(), "nickname", nickname,
                "amount", money(s.getAmount()), "discountAmount", money(s.getDiscountAmount()),
                "tailAmount", money(s.getTailAmount()), "payStatus", s.getPayStatus(),
                "payerId", s.getPayerId(), "payerNickname", payerNickname,
                "paidByOther", s.getPayerId() != null && !s.getPayerId().equals(s.getUserId()));
    }

    public static Map<String, Object> payment(PaymentRecord p) {
        return map("id", p.getId(), "orderId", p.getOrderId(), "shareId", p.getShareId(),
                "userId", p.getUserId(), "payerId", p.getUserId(),
                "paymentNo", p.getPaymentNo(), "amount", money(p.getAmount()), "status", p.getStatus(),
                "payTime", Req.fmt(p.getPayTime()));
    }

    public static Map<String, Object> afterSale(AfterSale a) {
        List<String> imgs = a.getImages() == null || a.getImages().isBlank() ? List.of()
                : Arrays.stream(a.getImages().split(",")).toList();
        return map("id", a.getId(), "orderId", a.getOrderId(), "orderItemId", a.getOrderItemId(),
                "userId", a.getUserId(), "merchantId", a.getMerchantId(), "type", a.getType(),
                "description", a.getDescription(), "images", imgs, "status", a.getStatus(),
                "opinion", a.getOpinion(), "handlerId", a.getHandlerId(), "createdAt", Req.fmt(a.getCreatedAt()));
    }

    public static Map<String, Object> notification(Notification n) {
        return map("id", n.getId(), "userId", n.getUserId(), "type", n.getType(), "title", n.getTitle(),
                "content", n.getContent(), "read", Boolean.TRUE.equals(n.getReadFlag()),
                "readFlag", Boolean.TRUE.equals(n.getReadFlag()), "createdAt", Req.fmt(n.getCreatedAt()));
    }

    public static Map<String, Object> announcement(Announcement a) {
        return map("id", a.getId(), "title", a.getTitle(), "content", a.getContent(), "createdAt", Req.fmt(a.getCreatedAt()));
    }

    public static Map<String, Object> helpDoc(HelpDocument h) {
        return map("id", h.getId(), "title", h.getTitle(), "keywords", h.getKeywords(),
                "content", h.getContent(), "createdAt", Req.fmt(h.getCreatedAt()));
    }

    public static Map<String, Object> auditLog(AuditLog a) {
        return map("id", a.getId(), "userId", a.getUserId(), "action", a.getAction(),
                "resource", a.getResource(), "result", a.getResult(), "createdAt", Req.fmt(a.getCreatedAt()));
    }
}
