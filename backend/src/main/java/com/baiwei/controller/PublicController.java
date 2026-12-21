package com.baiwei.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baiwei.common.ApiResponse;
import com.baiwei.common.BizException;
import com.baiwei.entity.*;
import com.baiwei.service.CoreService;
import com.baiwei.service.Views;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api")
public class PublicController {
    private final CoreService core;
    public PublicController(CoreService core) { this.core = core; }

    @GetMapping("/merchants")
    public ApiResponse<Object> merchants(@RequestParam(required = false) String keyword) {
        LambdaQueryWrapper<Merchant> q = new LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getEnabled, true).orderByAsc(Merchant::getId);
        if (keyword != null && !keyword.isBlank()) q.like(Merchant::getName, keyword.trim());
        List<Map<String, Object>> rs = new ArrayList<>();
        for (Merchant m : core.merchants().selectList(q)) rs.add(Views.merchant(m));
        return ApiResponse.ok(rs);
    }

    @GetMapping("/merchants/{id}")
    public ApiResponse<Object> merchant(@PathVariable Long id) {
        Merchant m = core.merchants().selectById(id);
        if (m == null || !Boolean.TRUE.equals(m.getEnabled())) throw BizException.notFound("商家不存在");
        return ApiResponse.ok(Views.merchant(m));
    }

    @GetMapping("/merchants/{id}/menu")
    public ApiResponse<Object> menu(@PathVariable Long id) {
        Merchant m = core.merchants().selectById(id);
        if (m == null || !Boolean.TRUE.equals(m.getEnabled())) throw BizException.notFound("商家不存在");
        List<DishCategory> cats = core.categories().selectList(new LambdaQueryWrapper<DishCategory>()
                .eq(DishCategory::getMerchantId, id).orderByAsc(DishCategory::getSort).orderByAsc(DishCategory::getId));
        List<Dish> dishList = core.dishes().selectList(new LambdaQueryWrapper<Dish>()
                .eq(Dish::getMerchantId, id).orderByAsc(Dish::getCategoryId).orderByAsc(Dish::getId));
        List<Map<String, Object>> catViews = new ArrayList<>();
        for (DishCategory c : cats) catViews.add(Views.category(c));
        List<Map<String, Object>> dishViews = new ArrayList<>();
        for (Dish d : dishList) dishViews.add(Views.dish(d, specsOf(d.getId())));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("merchant", Views.merchant(m));
        data.put("categories", catViews);
        data.put("dishes", dishViews);
        return ApiResponse.ok(data);
    }

    public List<DishSpec> specsOf(Long dishId) {
        return core.specs().selectList(new LambdaQueryWrapper<DishSpec>()
                .eq(DishSpec::getDishId, dishId).orderByAsc(DishSpec::getId));
    }

    @GetMapping("/announcements")
    public ApiResponse<Object> announcements() {
        List<Announcement> list = core.announcements().selectList(new LambdaQueryWrapper<Announcement>()
                .orderByDesc(Announcement::getId));
        List<Map<String, Object>> rs = new ArrayList<>();
        for (Announcement a : list) rs.add(Views.announcement(a));
        return ApiResponse.ok(rs);
    }
}
