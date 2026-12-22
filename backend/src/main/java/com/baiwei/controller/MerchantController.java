package com.baiwei.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baiwei.common.*;
import com.baiwei.entity.*;
import com.baiwei.service.CoreService;
import com.baiwei.service.Views;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/api/merchant")
public class MerchantController {
    private final CoreService core;
    public MerchantController(CoreService core) { this.core = core; }

    @GetMapping("/profile")
    public ApiResponse<Object> profile() { return ApiResponse.ok(Views.merchant(core.myMerchant())); }

    @PutMapping("/profile")
    public ApiResponse<Object> updateProfile(@RequestBody Map<String, Object> body) {
        Merchant m = core.myMerchant();
        if (body.containsKey("name")) {
            String name = Req.requireStr(body, "name", "商家名称");
            m.setName(name);
        }
        if (body.containsKey("intro")) m.setIntro(Req.str(body, "intro"));
        if (body.containsKey("phone")) m.setPhone(Req.str(body, "phone"));
        if (body.containsKey("open")) m.setOpen(Boolean.TRUE.equals(Req.bool(body, "open")));
        if (body.containsKey("diningTypes")) m.setDiningTypes(parseDiningTypes(body.get("diningTypes")));
        if (body.containsKey("packagingFee")) {
            BigDecimal fee = Req.decimal(body, "packagingFee");
            if (fee == null || fee.signum() < 0) throw BizException.bad("包装费不能为负数");
            m.setPackagingFee(SplitCalculator.money(fee));
        }
        core.merchants().updateById(m);
        return ApiResponse.ok(Views.merchant(m));
    }

    static String parseDiningTypes(Object v) {
        List<String> types = new ArrayList<>();
        if (v instanceof List<?> list) for (Object o : list) types.add(String.valueOf(o).trim());
        else if (v != null) for (String s : String.valueOf(v).split(",")) types.add(s.trim());
        types.removeIf(s -> !Set.of("DINE_IN", "TAKEAWAY").contains(s));
        if (types.isEmpty()) throw BizException.bad("用餐方式至少选择一种（堂食/到店自提）");
        return String.join(",", new LinkedHashSet<>(types));
    }

    // ---------- categories ----------
    @GetMapping("/categories")
    public ApiResponse<Object> categories() {
        Merchant m = core.myMerchant();
        List<Map<String, Object>> rs = new ArrayList<>();
        for (DishCategory c : core.categories().selectList(new LambdaQueryWrapper<DishCategory>()
                .eq(DishCategory::getMerchantId, m.getId()).orderByAsc(DishCategory::getSort).orderByAsc(DishCategory::getId)))
            rs.add(Views.category(c));
        return ApiResponse.ok(rs);
    }

    @PostMapping("/categories")
    public ApiResponse<Object> createCategory(@RequestBody Map<String, Object> body) {
        Merchant m = core.myMerchant();
        DishCategory c = new DishCategory();
        c.setMerchantId(m.getId());
        c.setName(Req.requireStr(body, "name", "分类名称"));
        Integer sort = Req.integer(body, "sort");
        c.setSort(sort == null ? 0 : sort);
        core.categories().insert(c);
        return ApiResponse.ok(Views.category(c));
    }

    @PutMapping("/categories/{id}")
    public ApiResponse<Object> updateCategory(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        DishCategory c = ownCategory(id);
        if (body.containsKey("name")) c.setName(Req.requireStr(body, "name", "分类名称"));
        if (body.containsKey("sort")) c.setSort(Req.integer(body, "sort"));
        core.categories().updateById(c);
        return ApiResponse.ok(Views.category(c));
    }

    @DeleteMapping("/categories/{id}")
    public ApiResponse<Object> deleteCategory(@PathVariable Long id) {
        ownCategory(id);
        core.categories().deleteById(id);
        return ApiResponse.ok();
    }

    private DishCategory ownCategory(Long id) {
        Merchant m = core.myMerchant();
        DishCategory c = core.categories().selectById(id);
        if (c == null) throw BizException.notFound("分类不存在");
        if (!c.getMerchantId().equals(m.getId())) throw BizException.forbidden();
        return c;
    }

    // ---------- dishes ----------
    @GetMapping("/dishes")
    public ApiResponse<Object> dishes() {
        Merchant m = core.myMerchant();
        List<Map<String, Object>> rs = new ArrayList<>();
        for (Dish d : core.dishes().selectList(new LambdaQueryWrapper<Dish>()
                .eq(Dish::getMerchantId, m.getId()).orderByAsc(Dish::getCategoryId).orderByAsc(Dish::getId)))
            rs.add(Views.dish(d, specsOf(d.getId())));
        return ApiResponse.ok(rs);
    }

    @PostMapping("/dishes")
    @Transactional
    public ApiResponse<Object> createDish(@RequestBody Map<String, Object> body) {
        Merchant m = core.myMerchant();
        Dish d = new Dish();
        d.setMerchantId(m.getId());
        applyDish(d, body, m);
        core.dishes().insert(d);
        saveSpecs(d.getId(), body);
        return ApiResponse.ok(Views.dish(d, specsOf(d.getId())));
    }

    @PutMapping("/dishes/{id}")
    @Transactional
    public ApiResponse<Object> updateDish(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Merchant m = core.myMerchant();
        Dish d = ownDish(id, m);
        applyDish(d, body, m);
        core.dishes().updateById(d);
        if (body.containsKey("specs")) saveSpecs(d.getId(), body);
        return ApiResponse.ok(Views.dish(d, specsOf(d.getId())));
    }

    @DeleteMapping("/dishes/{id}")
    public ApiResponse<Object> deleteDish(@PathVariable Long id) {
        Merchant m = core.myMerchant();
        ownDish(id, m);
        core.dishes().deleteById(id);
        return ApiResponse.ok();
    }

    @PostMapping("/dishes/{id}/toggle-sale")
    public ApiResponse<Object> toggleSale(@PathVariable Long id) {
        Merchant m = core.myMerchant();
        Dish d = ownDish(id, m);
        d.setOnSale(!Boolean.TRUE.equals(d.getOnSale()));
        core.dishes().updateById(d);
        return ApiResponse.ok(Views.dish(d, specsOf(d.getId())));
    }

    private Dish ownDish(Long id, Merchant m) {
        Dish d = core.dishes().selectById(id);
        if (d == null) throw BizException.notFound("菜品不存在");
        if (!d.getMerchantId().equals(m.getId())) throw BizException.forbidden();
        return d;
    }

    private void applyDish(Dish d, Map<String, Object> body, Merchant m) {
        if (body.containsKey("name") || d.getId() == null) d.setName(Req.requireStr(body, "name", "菜品名称"));
        Long categoryId = Req.lng(body, "categoryId");
        if (categoryId != null || d.getId() == null) {
            if (categoryId == null) throw BizException.bad("菜品分类不能为空");
            DishCategory c = core.categories().selectById(categoryId);
            if (c == null || !c.getMerchantId().equals(m.getId())) throw BizException.bad("菜品分类不存在");
            d.setCategoryId(categoryId);
        }
        if (body.containsKey("description")) d.setDescription(Req.str(body, "description"));
        if (body.containsKey("tags")) d.setTags(Req.str(body, "tags"));
        if (body.containsKey("onSale")) d.setOnSale(Boolean.TRUE.equals(Req.bool(body, "onSale")));
        else if (d.getId() == null) d.setOnSale(true);
        if (body.containsKey("stockEnabled")) d.setStockEnabled(Boolean.TRUE.equals(Req.bool(body, "stockEnabled")));
        else if (d.getId() == null) d.setStockEnabled(false);
        if (body.containsKey("stock")) {
            Integer stock = Req.integer(body, "stock");
            if (stock != null && stock < 0) throw BizException.bad("库存不能为负数");
            d.setStock(stock == null ? 0 : stock);
        } else if (d.getId() == null) d.setStock(0);
    }

    @SuppressWarnings("unchecked")
    private void saveSpecs(Long dishId, Map<String, Object> body) {
        Object raw = body.get("specs");
        if (!(raw instanceof List<?> list) || list.isEmpty())
            throw BizException.bad("菜品至少需要一个规格");
        List<DishSpec> existing = specsOf(dishId);
        Set<Long> keep = new HashSet<>();
        for (Object o : list) {
            if (!(o instanceof Map)) throw BizException.bad("规格格式不正确");
            Map<String, Object> sm = (Map<String, Object>) o;
            String name = Req.requireStr(sm, "name", "规格名称");
            BigDecimal price = Req.decimal(sm, "price");
            if (price == null || price.signum() < 0) throw BizException.bad("规格价格不能为负数");
            Long specId = Req.lng(sm, "id");
            DishSpec spec = null;
            if (specId != null) for (DishSpec e : existing) if (e.getId().equals(specId)) spec = e;
            if (spec == null) {
                spec = new DishSpec();
                spec.setDishId(dishId); spec.setName(name); spec.setPrice(SplitCalculator.money(price));
                core.specs().insert(spec);
            } else {
                spec.setName(name); spec.setPrice(SplitCalculator.money(price));
                core.specs().updateById(spec);
            }
            keep.add(spec.getId());
        }
        for (DishSpec e : existing) if (!keep.contains(e.getId())) core.specs().deleteById(e.getId());
    }

    public List<DishSpec> specsOf(Long dishId) {
        return core.specs().selectList(new LambdaQueryWrapper<DishSpec>()
                .eq(DishSpec::getDishId, dishId).orderByAsc(DishSpec::getId));
    }

    // ---------- orders / fulfillment ----------
    @GetMapping("/orders")
    public ApiResponse<Object> orders() {
        Merchant m = core.myMerchant();
        List<OrderMaster> list = core.orders().selectList(new LambdaQueryWrapper<OrderMaster>()
                .eq(OrderMaster::getMerchantId, m.getId())
                .in(OrderMaster::getPayStatus, "PAID", "MERCHANT_TIMEOUT", "CLOSED")
                .orderByDesc(OrderMaster::getId));
        List<Map<String, Object>> rs = new ArrayList<>();
        for (OrderMaster o : list) {
            core.checkOrderTimeouts(o);
            rs.add(orderDetail(o));
        }
        return ApiResponse.ok(rs);
    }

    @GetMapping("/orders/{id}")
    public ApiResponse<Object> order(@PathVariable Long id) {
        return ApiResponse.ok(orderDetail(ownOrder(id)));
    }

    private OrderMaster ownOrder(Long id) {
        Merchant m = core.myMerchant();
        OrderMaster o = core.orders().selectById(id);
        if (o == null) throw BizException.notFound("订单不存在");
        if (!o.getMerchantId().equals(m.getId())) throw BizException.forbidden();
        core.checkOrderTimeouts(o);
        // Merchant sees fully-paid orders plus closed ones (e.g. own rejections
        // for history); unpaid/partial orders stay invisible.
        if (!Set.of("PAID", "MERCHANT_TIMEOUT", "CLOSED").contains(o.getPayStatus()))
            throw BizException.forbidden();
        return core.orders().selectById(id);
    }

    public Map<String, Object> orderDetail(OrderMaster o) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (OrderItem i : core.orderItems().selectList(new LambdaQueryWrapper<OrderItem>()
                .eq(OrderItem::getOrderId, o.getId()).orderByAsc(OrderItem::getId))) {
            Map<String, Object> v = Views.orderItem(i);
            v.put("ownerName", i.getOwnerId() == null ? "公共菜品" : core.nickname(i.getOwnerId()));
            items.add(v);
        }
        List<Map<String, Object>> shareViews = new ArrayList<>();
        for (OrderShare s : core.sharesOf(o.getId()))
            shareViews.add(Views.share(s, core.nickname(s.getUserId()), s.getPayerId() == null ? null : core.nickname(s.getPayerId())));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("order", Views.order(o));
        data.put("items", items);
        data.put("shares", shareViews);
        data.put("id", o.getId());
        data.put("orderNo", o.getOrderNo());
        data.put("payStatus", o.getPayStatus());
        data.put("fulfillStatus", o.getFulfillStatus());
        data.put("totalAmount", SplitCalculator.money(o.getTotalAmount()));
        data.put("createdAt", Req.fmt(o.getCreatedAt()));
        return data;
    }

    @PostMapping("/orders/{id}/accept")
    public ApiResponse<Object> accept(@PathVariable Long id) {
        OrderMaster o = ownOrder(id);
        if (!PureLogic.canFulfill(o.getFulfillStatus(), "COOKING"))
            throw BizException.bad("订单当前状态不允许接单（" + o.getFulfillStatus() + "）");
        int claimed = core.orders().update(null,
                new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<OrderMaster>()
                        .eq("id", id).eq("fulfill_status", o.getFulfillStatus())
                        .in("pay_status", "PAID", "MERCHANT_TIMEOUT")
                        .set("fulfill_status", "COOKING").set("pay_status", "PAID"));
        if (claimed == 0) throw BizException.bad("订单状态已变化，请刷新后重试");
        o.setFulfillStatus("COOKING"); o.setPayStatus("PAID");
        for (OrderShare s : core.sharesOf(id))
            core.notify(s.getUserId(), "ORDER_ACCEPTED", "商家已接单", "订单 " + o.getOrderNo() + " 已接单，制作中");
        core.audit(core.currentUserId(), "ACCEPT_ORDER", "order:" + id, "SUCCESS");
        core.pusher().push(o.getRoomId(), "ORDER_CHANGED");
        return ApiResponse.ok(orderDetail(o));
    }

    @PostMapping("/orders/{id}/reject")
    @Transactional
    public ApiResponse<Object> reject(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        OrderMaster o = ownOrder(id);
        String reason = Req.requireStr(body, "reason", "拒单原因");
        if (reason.length() < 5 || reason.length() > 200) throw BizException.bad("拒单原因须为5-200字");
        if (!PureLogic.canFulfill(o.getFulfillStatus(), "REJECTED"))
            throw BizException.bad("订单当前状态不允许拒单（" + o.getFulfillStatus() + "）");
        int claimed = core.orders().update(null,
                new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<OrderMaster>()
                        .eq("id", id).eq("fulfill_status", o.getFulfillStatus())
                        .in("pay_status", "PAID", "MERCHANT_TIMEOUT")
                        .set("fulfill_status", "REJECTED").set("reject_reason", reason));
        if (claimed == 0) throw BizException.bad("订单状态已变化，请刷新后重试");
        o.setFulfillStatus("REJECTED"); o.setRejectReason(reason);
        core.closeOrder(o, "商家拒单：" + reason); // pay CLOSED + simulated revoke + stock release
        core.audit(core.currentUserId(), "REJECT_ORDER", "order:" + id, "SUCCESS");
        return ApiResponse.ok(orderDetail(core.orders().selectById(id)));
    }

    @PostMapping("/orders/{id}/complete")
    public ApiResponse<Object> complete(@PathVariable Long id) {
        OrderMaster o = ownOrder(id);
        if (!PureLogic.canFulfill(o.getFulfillStatus(), "COMPLETED"))
            throw BizException.bad("订单当前状态不允许完成（" + o.getFulfillStatus() + "）");
        int claimed = core.orders().update(null,
                new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<OrderMaster>()
                        .eq("id", id).eq("fulfill_status", o.getFulfillStatus())
                        .set("fulfill_status", "COMPLETED").set("completed_time", LocalDateTime.now()));
        if (claimed == 0) throw BizException.bad("订单状态已变化，请刷新后重试");
        o.setFulfillStatus("COMPLETED"); o.setCompletedTime(LocalDateTime.now());
        for (OrderShare s : core.sharesOf(id))
            core.notify(s.getUserId(), "ORDER_COMPLETED", "订单已完成", "订单 " + o.getOrderNo() + " 已完成");
        core.audit(core.currentUserId(), "COMPLETE_ORDER", "order:" + id, "SUCCESS");
        core.pusher().push(o.getRoomId(), "ORDER_CHANGED");
        return ApiResponse.ok(orderDetail(o));
    }

    // ---------- after-sales ----------
    @GetMapping("/after-sales")
    public ApiResponse<Object> afterSales() {
        Merchant m = core.myMerchant();
        List<Map<String, Object>> rs = new ArrayList<>();
        for (AfterSale a : core.afterSales().selectList(new LambdaQueryWrapper<AfterSale>()
                .eq(AfterSale::getMerchantId, m.getId()).orderByDesc(AfterSale::getId)))
            rs.add(Views.afterSale(a));
        return ApiResponse.ok(rs);
    }

    @PostMapping("/after-sales/{id}/handle")
    public ApiResponse<Object> handleAfterSale(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Merchant m = core.myMerchant();
        AfterSale a = core.afterSales().selectById(id);
        if (a == null) throw BizException.notFound("售后申请不存在");
        if (!a.getMerchantId().equals(m.getId())) throw BizException.forbidden();
        AfterSale handled = core.handleAfterSale(a, Req.str(body, "action"), Req.str(body, "opinion"), core.currentUserId());
        return ApiResponse.ok(Views.afterSale(handled));
    }
}
