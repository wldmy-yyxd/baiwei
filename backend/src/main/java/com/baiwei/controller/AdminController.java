package com.baiwei.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baiwei.common.ApiResponse;
import com.baiwei.common.BizException;
import com.baiwei.common.Req;
import com.baiwei.common.SplitCalculator;
import com.baiwei.entity.*;
import com.baiwei.service.CoreService;
import com.baiwei.service.Views;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.*;

@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final CoreService core;
    private final PasswordEncoder encoder;
    public AdminController(CoreService core, PasswordEncoder encoder) { this.core = core; this.encoder = encoder; }

    private SysUser admin() { return core.requireRole("ADMIN"); }

    /** If page param is present return {records,total,page,size}, otherwise a plain list. */
    static Object paged(List<Map<String, Object>> all, Integer page, Integer size) {
        if (page == null) return all;
        int p = Math.max(1, page);
        int s = size == null || size <= 0 ? 20 : size;
        int from = Math.min(all.size(), (p - 1) * s);
        int to = Math.min(all.size(), from + s);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("records", all.subList(from, to));
        data.put("total", all.size());
        data.put("page", p);
        data.put("size", s);
        return data;
    }

    @GetMapping("/stats")
    public ApiResponse<Object> stats() {
        admin();
        long userCount = core.users().selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getRole, "USER"));
        long merchantCount = core.merchants().selectCount(null);
        long roomCount = core.rooms().selectCount(null);
        List<OrderMaster> allOrders = core.orders().selectList(null);
        BigDecimal amount = allOrders.stream()
                .filter(o -> !"CLOSED".equals(o.getPayStatus()))
                .map(o -> o.getTotalAmount() == null ? BigDecimal.ZERO : o.getTotalAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("userCount", userCount);
        data.put("merchantCount", merchantCount);
        data.put("roomCount", roomCount);
        data.put("orderCount", allOrders.size());
        data.put("orderAmount", SplitCalculator.money(amount));
        return ApiResponse.ok(data);
    }

    @GetMapping("/users")
    public ApiResponse<Object> users(@RequestParam(required = false) String keyword,
                                     @RequestParam(required = false) Integer page,
                                     @RequestParam(required = false) Integer size) {
        admin();
        LambdaQueryWrapper<SysUser> q = new LambdaQueryWrapper<SysUser>().orderByAsc(SysUser::getId);
        if (keyword != null && !keyword.isBlank()) q.like(SysUser::getUsername, keyword.trim());
        List<Map<String, Object>> rs = new ArrayList<>();
        for (SysUser u : core.users().selectList(q)) rs.add(Views.user(u));
        return ApiResponse.ok(paged(rs, page, size));
    }

    @PostMapping("/users/{id}/toggle")
    public ApiResponse<Object> toggleUser(@PathVariable Long id) {
        SysUser me = admin();
        SysUser u = core.users().selectById(id);
        if (u == null) throw BizException.notFound("用户不存在");
        if (u.getId().equals(me.getId())) throw BizException.bad("不能停用自己的账号");
        u.setEnabled(!Boolean.TRUE.equals(u.getEnabled()));
        core.users().updateById(u);
        core.audit(me.getId(), "TOGGLE_USER", "user:" + id, Boolean.TRUE.equals(u.getEnabled()) ? "ENABLED" : "DISABLED");
        return ApiResponse.ok(Views.user(u));
    }

    @GetMapping("/merchants")
    public ApiResponse<Object> merchants(@RequestParam(required = false) Integer page,
                                         @RequestParam(required = false) Integer size) {
        admin();
        List<Map<String, Object>> rs = new ArrayList<>();
        for (Merchant m : core.merchants().selectList(new LambdaQueryWrapper<Merchant>().orderByAsc(Merchant::getId))) {
            Map<String, Object> v = Views.merchant(m);
            SysUser owner = core.users().selectById(m.getOwnerUserId());
            v.put("username", owner == null ? null : owner.getUsername());
            v.put("userId", m.getOwnerUserId());
            rs.add(v);
        }
        return ApiResponse.ok(paged(rs, page, size));
    }

    @PostMapping("/merchants")
    @Transactional
    public ApiResponse<Object> createMerchant(@RequestBody Map<String, Object> body) {
        SysUser me = admin();
        String username = Req.requireStr(body, "username", "商家账号");
        String password = Req.requireStr(body, "password", "密码");
        String merchantName = Req.requireStr(body, "merchantName", "商家名称");
        AuthController.validateUsername(username);
        AuthController.validatePassword(password);
        Long exist = core.users().selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
        if (exist != null && exist > 0) throw BizException.bad("用户名已存在");
        SysUser u = new SysUser();
        u.setUsername(username);
        u.setPassword(encoder.encode(password));
        u.setNickname(merchantName);
        u.setRole("MERCHANT"); u.setTaste("ANY"); u.setEnabled(true); u.setFailCount(0);
        u.setPhone(Req.str(body, "phone"));
        core.users().insert(u);
        Merchant m = new Merchant();
        m.setOwnerUserId(u.getId());
        m.setName(merchantName);
        m.setIntro(Req.str(body, "intro"));
        m.setPhone(Req.str(body, "phone"));
        m.setOpen(true);
        m.setDiningTypes("DINE_IN,TAKEAWAY");
        m.setPackagingFee(BigDecimal.ZERO);
        m.setEnabled(true);
        core.merchants().insert(m);
        core.audit(me.getId(), "CREATE_MERCHANT", "merchant:" + m.getId(), "SUCCESS");
        Map<String, Object> v = Views.merchant(m);
        v.put("username", username);
        v.put("userId", u.getId());
        return ApiResponse.ok(v);
    }

    @PostMapping("/merchants/{id}/toggle")
    @Transactional
    public ApiResponse<Object> toggleMerchant(@PathVariable Long id) {
        SysUser me = admin();
        Merchant m = core.merchants().selectById(id);
        if (m == null) throw BizException.notFound("商家不存在");
        boolean enabled = !Boolean.TRUE.equals(m.getEnabled());
        m.setEnabled(enabled);
        core.merchants().updateById(m);
        SysUser owner = core.users().selectById(m.getOwnerUserId());
        if (owner != null) { owner.setEnabled(enabled); core.users().updateById(owner); }
        core.audit(me.getId(), "TOGGLE_MERCHANT", "merchant:" + id, enabled ? "ENABLED" : "DISABLED");
        return ApiResponse.ok(Views.merchant(m));
    }

    // ---------- announcements ----------
    @GetMapping("/announcements")
    public ApiResponse<Object> announcements() {
        admin();
        List<Map<String, Object>> rs = new ArrayList<>();
        for (Announcement a : core.announcements().selectList(new LambdaQueryWrapper<Announcement>()
                .orderByDesc(Announcement::getId))) rs.add(Views.announcement(a));
        return ApiResponse.ok(rs);
    }

    @PostMapping("/announcements")
    public ApiResponse<Object> createAnnouncement(@RequestBody Map<String, Object> body) {
        SysUser me = admin();
        Announcement a = new Announcement();
        a.setTitle(Req.requireStr(body, "title", "公告标题"));
        a.setContent(Req.str(body, "content"));
        core.announcements().insert(a);
        core.audit(me.getId(), "CREATE_ANNOUNCEMENT", "announcement:" + a.getId(), "SUCCESS");
        return ApiResponse.ok(Views.announcement(a));
    }

    @PutMapping("/announcements/{id}")
    public ApiResponse<Object> updateAnnouncement(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        SysUser me = admin();
        Announcement a = core.announcements().selectById(id);
        if (a == null) throw BizException.notFound("公告不存在");
        if (body.containsKey("title")) a.setTitle(Req.requireStr(body, "title", "公告标题"));
        if (body.containsKey("content")) a.setContent(Req.str(body, "content"));
        core.announcements().updateById(a);
        core.audit(me.getId(), "UPDATE_ANNOUNCEMENT", "announcement:" + id, "SUCCESS");
        return ApiResponse.ok(Views.announcement(a));
    }

    @DeleteMapping("/announcements/{id}")
    public ApiResponse<Object> deleteAnnouncement(@PathVariable Long id) {
        SysUser me = admin();
        if (core.announcements().selectById(id) == null) throw BizException.notFound("公告不存在");
        core.announcements().deleteById(id);
        core.audit(me.getId(), "DELETE_ANNOUNCEMENT", "announcement:" + id, "SUCCESS");
        return ApiResponse.ok();
    }

    // ---------- help docs (AI knowledge base) ----------
    @GetMapping("/help-docs")
    public ApiResponse<Object> helpDocs() {
        admin();
        List<Map<String, Object>> rs = new ArrayList<>();
        for (HelpDocument h : core.helpDocs().selectList(new LambdaQueryWrapper<HelpDocument>()
                .orderByAsc(HelpDocument::getId))) rs.add(Views.helpDoc(h));
        return ApiResponse.ok(rs);
    }

    @PostMapping("/help-docs")
    public ApiResponse<Object> createHelpDoc(@RequestBody Map<String, Object> body) {
        SysUser me = admin();
        HelpDocument h = new HelpDocument();
        h.setTitle(Req.requireStr(body, "title", "文档标题"));
        h.setKeywords(Req.str(body, "keywords"));
        h.setContent(Req.str(body, "content"));
        core.helpDocs().insert(h);
        core.audit(me.getId(), "CREATE_HELP_DOC", "helpDoc:" + h.getId(), "SUCCESS");
        return ApiResponse.ok(Views.helpDoc(h));
    }

    @PutMapping("/help-docs/{id}")
    public ApiResponse<Object> updateHelpDoc(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        SysUser me = admin();
        HelpDocument h = core.helpDocs().selectById(id);
        if (h == null) throw BizException.notFound("帮助文档不存在");
        if (body.containsKey("title")) h.setTitle(Req.requireStr(body, "title", "文档标题"));
        if (body.containsKey("keywords")) h.setKeywords(Req.str(body, "keywords"));
        if (body.containsKey("content")) h.setContent(Req.str(body, "content"));
        core.helpDocs().updateById(h);
        core.audit(me.getId(), "UPDATE_HELP_DOC", "helpDoc:" + id, "SUCCESS");
        return ApiResponse.ok(Views.helpDoc(h));
    }

    @DeleteMapping("/help-docs/{id}")
    public ApiResponse<Object> deleteHelpDoc(@PathVariable Long id) {
        SysUser me = admin();
        if (core.helpDocs().selectById(id) == null) throw BizException.notFound("帮助文档不存在");
        core.helpDocs().deleteById(id);
        core.audit(me.getId(), "DELETE_HELP_DOC", "helpDoc:" + id, "SUCCESS");
        return ApiResponse.ok();
    }

    @GetMapping("/audit-logs")
    public ApiResponse<Object> auditLogs(@RequestParam(required = false) Integer page,
                                         @RequestParam(required = false) Integer size) {
        admin();
        List<Map<String, Object>> rs = new ArrayList<>();
        for (AuditLog a : core.auditLogs().selectList(new LambdaQueryWrapper<AuditLog>()
                .orderByDesc(AuditLog::getId).last("LIMIT 500"))) rs.add(Views.auditLog(a));
        return ApiResponse.ok(paged(rs, page == null ? 1 : page, size));
    }

    @GetMapping("/after-sales")
    public ApiResponse<Object> afterSales() {
        admin();
        List<Map<String, Object>> rs = new ArrayList<>();
        for (AfterSale a : core.afterSales().selectList(new LambdaQueryWrapper<AfterSale>()
                .orderByDesc(AfterSale::getId))) rs.add(Views.afterSale(a));
        return ApiResponse.ok(rs);
    }

    @PostMapping("/after-sales/{id}/handle")
    public ApiResponse<Object> handleAfterSale(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        SysUser me = admin();
        AfterSale a = core.afterSales().selectById(id);
        if (a == null) throw BizException.notFound("售后申请不存在");
        AfterSale handled = core.handleAfterSale(a, Req.str(body, "action"), Req.str(body, "opinion"), me.getId());
        return ApiResponse.ok(Views.afterSale(handled));
    }
}
