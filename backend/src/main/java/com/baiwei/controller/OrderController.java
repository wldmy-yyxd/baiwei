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
        List<MultipartFile> files = images == null ? List.of()
                : images.stream().filter(f -> f != null && !f.isEmpty()).toList();
        if (files.size() > 3) throw BizException.bad("最多上传3张图片");
        List<String> saved = new ArrayList<>();
        Path dir = Paths.get(uploadDir).toAbsolutePath();
        Files.createDirectories(dir);
        for (MultipartFile f : files) {
            String name = f.getOriginalFilename() == null ? "" : f.getOriginalFilename().toLowerCase();
            String ext = name.endsWith(".jpg") || name.endsWith(".jpeg") ? ".jpg"
                    : name.endsWith(".png") ? ".png" : null;
            String contentType = f.getContentType() == null ? "" : f.getContentType().toLowerCase();
            boolean mimeOk = contentType.equals("image/jpeg") || contentType.equals("image/png")
                    || contentType.equals("image/jpg");
            if (ext == null || !mimeOk) throw BizException.bad("仅支持JPG/PNG图片");
            if (f.getSize() > 5L * 1024 * 1024) throw BizException.bad("每张图片不能超过5MB");
            String fileName = UUID.randomUUID().toString().replace("-", "") + ext;
            f.transferTo(dir.resolve(fileName).toFile());
            saved.add("/uploads/" + fileName);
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
