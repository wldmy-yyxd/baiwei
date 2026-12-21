package com.baiwei.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baiwei.common.ApiResponse;
import com.baiwei.common.BizException;
import com.baiwei.entity.Notification;
import com.baiwei.service.CoreService;
import com.baiwei.service.Views;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class NotificationController {
    private final CoreService core;
    public NotificationController(CoreService core) { this.core = core; }

    @GetMapping("/notifications")
    public ApiResponse<Object> list() {
        Long userId = core.currentUserId();
        List<Notification> list = core.notifications().selectList(new LambdaQueryWrapper<Notification>()
                .eq(Notification::getUserId, userId).orderByDesc(Notification::getId).last("LIMIT 100"));
        List<Map<String, Object>> rs = new ArrayList<>();
        for (Notification n : list) rs.add(Views.notification(n));
        return ApiResponse.ok(rs);
    }

    @PostMapping("/notifications/{id}/read")
    public ApiResponse<Object> read(@PathVariable Long id) {
        Long userId = core.currentUserId();
        Notification n = core.notifications().selectById(id);
        if (n == null) throw BizException.notFound("通知不存在");
        if (!n.getUserId().equals(userId)) throw BizException.forbidden();
        n.setReadFlag(true);
        core.notifications().updateById(n);
        return ApiResponse.ok(Views.notification(n));
    }
}
