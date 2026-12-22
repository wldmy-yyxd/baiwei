package com.baiwei.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baiwei.common.*;
import com.baiwei.entity.*;
import com.baiwei.service.CoreService;
import com.baiwei.service.Views;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/api")
public class OrderController {
    private final CoreService core;
    private final RoomController roomController;
    private final String uploadDir;

    public OrderController(CoreService core, RoomController roomController,
                           @Value("${baiwei.upload-dir:uploads}") String uploadDir) {
        this.core = core; this.roomController = roomController; this.uploadDir = uploadDir;
    }

    @GetMapping("/orders/mine")
    public ApiResponse<Object> mine() {
        Long userId = core.currentUserId();
        List<OrderShare> myShares = core.shares().selectList(new LambdaQueryWrapper<OrderShare>()
                .eq(OrderShare::getUserId, userId).orderByDesc(OrderShare::getId));
        List<Map<String, Object>> rs = new ArrayList<>();
        for (OrderShare s : myShares) {
            OrderMaster o = core.orders().selectById(s.getOrderId());
            if (o == null) continue;
            core.checkOrderTimeouts(o);
            o = core.orders().selectById(o.getId());
            Map<String, Object> v = Views.order(o);
            Merchant merchant = core.merchants().selectById(o.getMerchantId());
            v.put("merchantName", merchant == null ? null : merchant.getName());
            v.put("myAmount", SplitCalculator.money(s.getAmount()));
            v.put("myPayStatus", s.getPayStatus());
            rs.add(v);
        }
        return ApiResponse.ok(rs);
    }

    private OrderMaster accessibleOrder(Long orderId, Long userId) {
        OrderMaster o = core.orders().selectById(orderId);
        if (o == null) throw BizException.notFound("订单不存在");
        SysUser me = core.currentUser();
        if ("ADMIN".equals(me.getRole())) return o;
        Long shareCount = core.shares().selectCount(new LambdaQueryWrapper<OrderShare>()
                .eq(OrderShare::getOrderId, orderId).eq(OrderShare::getUserId, userId));
        if (shareCount == null || shareCount == 0) throw BizException.forbidden();
        return o;
    }

    @GetMapping("/orders/{id}")
    public ApiResponse<Object> detail(@PathVariable Long id) {
        Long userId = core.currentUserId();
        OrderMaster o = accessibleOrder(id, userId);
        return ApiResponse.ok(roomController.orderData(o, userId));
    }

    @PostMapping("/orders/{id}/pay")
    public ApiResponse<Object> pay(@PathVariable Long id,
                                   @RequestBody(required = false) Map<String, Object> body) {
        Long userId = core.currentUserId();
        OrderMaster o = accessibleOrder(id, userId);
        core.checkOrderTimeouts(o);
        String key = body == null ? null : Req.str(body, "idempotencyKey");
        try {
            PaymentRecord p = core.payOrder(id, userId, key);
            return ApiResponse.ok(Views.payment(p));
        } catch (DataIntegrityViolationException e) {
            OrderShare share = core.shares().selectOne(new LambdaQueryWrapper<OrderShare>()
                    .eq(OrderShare::getOrderId, id).eq(OrderShare::getUserId, userId));
            if (share != null) {
                PaymentRecord exist = core.payments().selectOne(new LambdaQueryWrapper<PaymentRecord>()
                        .eq(PaymentRecord::getShareId, share.getId()));
                if (exist != null) return ApiResponse.ok(Views.payment(exist));
            }
            throw BizException.bad("支付失败，请重试");
        }
    }

    /** Pay another member's share on their behalf (代付); amount is server-side. */
    @PostMapping("/orders/{id}/pay-for")
    public ApiResponse<Object> payFor(@PathVariable Long id,
                                      @RequestBody Map<String, Object> body) {
        Long userId = core.currentUserId();
        OrderMaster o = accessibleOrder(id, userId);
        core.checkOrderTimeouts(o);
        Long targetUserId = Req.requireLng(body, "targetUserId", "代付成员");
        try {
            PaymentRecord p = core.payForOrder(id, userId, targetUserId,
                    Req.str(body, "idempotencyKey"));
            return ApiResponse.ok(Views.payment(p));
        } catch (DataIntegrityViolationException e) {
            throw BizException.conflict("该成员账单已支付，请勿重复支付");
        }
    }

    /** Pay every still-unpaid share of the table in one go (一次付清全桌). */
    @PostMapping("/orders/{id}/pay-all")
    public ApiResponse<Object> payAll(@PathVariable Long id,
                                      @RequestBody(required = false) Map<String, Object> body) {
        Long userId = core.currentUserId();
        OrderMaster o = accessibleOrder(id, userId);
        core.checkOrderTimeouts(o);
        String key = body == null ? null : Req.str(body, "idempotencyKey");
        try {
            List<PaymentRecord> ps = core.payAllOrder(id, userId, key);
            List<Map<String, Object>> views = new ArrayList<>();
            java.math.BigDecimal total = java.math.BigDecimal.ZERO;
            for (PaymentRecord p : ps) {
                views.add(Views.payment(p));
                total = total.add(p.getAmount());
            }
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("payments", views);
            data.put("count", views.size());
            data.put("totalAmount", SplitCalculator.money(total));
            return ApiResponse.ok(data);
        } catch (DataIntegrityViolationException e) {
            throw BizException.conflict("账单状态已变化，请刷新后重试");
        }
    }

    @PostMapping("/orders/{id}/after-sales")
    public ApiResponse<Object> createAfterSale(@PathVariable Long id,
                                               @RequestParam Long orderItemId,
                                               @RequestParam String type,
                                               @RequestParam String description,
                                               @RequestParam(required = false) List<MultipartFile> images) throws IOException {
        Long userId = core.currentUserId();
        OrderMaster o = accessibleOrder(id, userId);
        core.checkOrderTimeouts(o);
        o = core.orders().selectById(id);
        if (!Set.of("COOKING", "COMPLETED").contains(o.getFulfillStatus()))
            throw BizException.bad("订单制作中或已完成后才能申请售后");
        if ("COMPLETED".equals(o.getFulfillStatus()) && o.getCompletedTime() != null
                && LocalDateTime.now().isAfter(o.getCompletedTime().plusHours(24)))
            throw BizException.bad("已超过订单完成后24小时售后期限");
        if (!Set.of("MISSING", "WRONG", "QUALITY", "OTHER").contains(type))
            throw BizException.bad("售后类型不正确");
        if (description == null || description.trim().length() < 10 || description.trim().length() > 500)
            throw BizException.bad("售后描述须为10-500字");
        OrderItem item = core.orderItems().selectById(orderItemId);
        if (item == null || !item.getOrderId().equals(id)) throw BizException.bad("订单项不存在");
        if (!Boolean.TRUE.equals(item.getPublicItem()) && !userId.equals(item.getOwnerId()))
            throw BizException.forbidden();
        // Creator must be an actual payer of this order (admins handle, not create).
        Long myShare = core.shares().selectCount(new LambdaQueryWrapper<OrderShare>()
                .eq(OrderShare::getOrderId, id).eq(OrderShare::getUserId, userId));
        if (myShare == null || myShare == 0) throw BizException.forbidden();
        // One open after-sale per order item: prevents duplicate-ticket flooding.
        Long open = core.afterSales().selectCount(new LambdaQueryWrapper<AfterSale>()
                .eq(AfterSale::getOrderItemId, orderItemId)
                .in(AfterSale::getStatus, "PENDING", "PROCESSING"));
        if (open != null && open > 0) throw BizException.bad("该菜品已有处理中的售后申请，请勿重复提交");
        List<MultipartFile> files = images == null ? List.of()
                : images.stream().filter(f -> f != null && !f.isEmpty()).toList();
        if (files.size() > 3) throw BizException.bad("最多上传3张图片");
        // Validate ALL images first (magic bytes + real decode), re-encode to
        // strip EXIF/metadata, and clean up on any failure: no orphan files,
        // no disguised non-image content hosted under /uploads.
        List<java.awt.image.BufferedImage> decoded = new ArrayList<>();
        List<String> formats = new ArrayList<>();
        for (MultipartFile f : files) {
            if (f.getSize() > 5L * 1024 * 1024) throw BizException.bad("每张图片不能超过5MB");
            byte[] bytes = f.getBytes();
            String fmt = null;
            if (bytes.length > 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) fmt = "jpg";
            else if (bytes.length > 8 && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') fmt = "png";
            if (fmt == null) throw BizException.bad("仅支持JPG/PNG图片");
            java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes));
            if (img == null) throw BizException.bad("图片文件已损坏或格式不正确");
            decoded.add(img); formats.add(fmt);
        }
        List<String> saved = new ArrayList<>();
        Path dir = Paths.get(uploadDir).toAbsolutePath();
        Files.createDirectories(dir);
        try {
            for (int i = 0; i < decoded.size(); i++) {
                String fileName = UUID.randomUUID().toString().replace("-", "") + "." + formats.get(i);
                Path target = dir.resolve(fileName);
                if (!javax.imageio.ImageIO.write(decoded.get(i), formats.get(i), target.toFile()))
                    throw new IOException("image encode failed");
                saved.add("/uploads/" + fileName);
            }
        } catch (IOException | RuntimeException e) {
            for (String s : saved) {
                try { Files.deleteIfExists(dir.resolve(s.substring("/uploads/".length()))); } catch (IOException ignored) {}
            }
            throw e;
        }
        AfterSale a = new AfterSale();
        a.setOrderId(id); a.setOrderItemId(orderItemId); a.setUserId(userId);
        a.setMerchantId(o.getMerchantId()); a.setType(type);
        a.setDescription(description.trim());
        a.setImages(String.join(",", saved));
        a.setStatus("PENDING");
        core.afterSales().insert(a);
        Merchant merchant = core.merchants().selectById(o.getMerchantId());
        if (merchant != null) core.notify(merchant.getOwnerUserId(), "AFTER_SALE", "新的售后申请",
                "订单 " + o.getOrderNo() + " 有新的售后申请待处理");
        core.audit(userId, "CREATE_AFTER_SALE", "afterSale:" + a.getId(), "SUCCESS");
        return ApiResponse.ok(Views.afterSale(a));
    }

    @GetMapping("/after-sales/mine")
    public ApiResponse<Object> myAfterSales() {
        Long userId = core.currentUserId();
        List<Map<String, Object>> rs = new ArrayList<>();
        for (AfterSale a : core.afterSales().selectList(new LambdaQueryWrapper<AfterSale>()
                .eq(AfterSale::getUserId, userId).orderByDesc(AfterSale::getId)))
            rs.add(Views.afterSale(a));
        return ApiResponse.ok(rs);
    }
}
