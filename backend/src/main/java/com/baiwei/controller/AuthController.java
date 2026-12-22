package com.baiwei.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baiwei.common.ApiResponse;
import com.baiwei.common.BizException;
import com.baiwei.common.RateLimiter;
import com.baiwei.common.Req;
import com.baiwei.config.JwtUtil;
import com.baiwei.config.TokenBlacklist;
import com.baiwei.entity.AfterSale;
import com.baiwei.entity.OrderMaster;
import com.baiwei.entity.OrderShare;
import com.baiwei.entity.SysUser;
import com.baiwei.service.CoreService;
import com.baiwei.service.Views;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api")
public class AuthController {
    private final CoreService core;
    private final JwtUtil jwt;
    private final TokenBlacklist blacklist;
    private final PasswordEncoder encoder;
    private final RateLimiter rateLimiter;
    /** Precomputed hash so unknown usernames cost the same BCrypt time (anti-enumeration). */
    private final String dummyHash;

    public AuthController(CoreService core, JwtUtil jwt, TokenBlacklist blacklist, PasswordEncoder encoder,
                          RateLimiter rateLimiter) {
        this.core = core; this.jwt = jwt; this.blacklist = blacklist; this.encoder = encoder;
        this.rateLimiter = rateLimiter;
        this.dummyHash = encoder.encode("dummy-password-for-timing");
    }

    public static void validateUsername(String username) {
        if (username == null || !username.matches("^[\\u4e00-\\u9fa5A-Za-z0-9_]{4,20}$"))
            throw BizException.bad("用户名须为4-20位中文、字母、数字或下划线");
    }
    public static void validatePassword(String password) {
        if (password == null || password.length() < 8 || password.length() > 20
                || !password.matches(".*[A-Za-z].*") || !password.matches(".*\\d.*"))
            throw BizException.bad("密码须为8-20位且包含字母和数字");
    }

    @PostMapping("/auth/register")
    public ApiResponse<Object> register(@RequestBody Map<String, Object> body, HttpServletRequest req) {
        // Anti bulk-registration (which would also multiply AI quota): per-IP cap.
        rateLimiter.check("register:ip:" + RateLimiter.clientIp(req), 30, 3600_000L,
                "注册过于频繁，请稍后再试");
        String username = Req.requireStr(body, "username", "用户名");
        String password = Req.requireStr(body, "password", "密码");
        validateUsername(username);
        validatePassword(password);
        Long exist = core.users().selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
        if (exist != null && exist > 0) throw BizException.bad("用户名已存在");
        SysUser u = new SysUser();
        u.setUsername(username);
        u.setPassword(encoder.encode(password));
        String nickname = Req.str(body, "nickname");
        if (nickname != null && nickname.length() > 50) throw BizException.bad("昵称不能超过50个字符");
        u.setNickname(nickname == null || nickname.isBlank() ? username : nickname);
        u.setRole("USER"); u.setTaste("ANY"); u.setEnabled(true); u.setFailCount(0);
        core.users().insert(u);
        return ApiResponse.ok(Views.user(u));
    }

    @PostMapping("/auth/login")
    public ApiResponse<Object> login(@RequestBody Map<String, Object> body, HttpServletRequest req) {
        String username = Req.requireStr(body, "username", "用户名");
        String password = Req.requireStr(body, "password", "密码");
        rateLimiter.check("login:ip:" + RateLimiter.clientIp(req), 60, 600_000L,
                "登录尝试过于频繁，请稍后再试");
        SysUser u = core.users().selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
        if (u == null) {
            encoder.matches(password, dummyHash); // equalize timing, avoid username enumeration
            throw BizException.bad("用户名或密码错误");
        }
        if (!Boolean.TRUE.equals(u.getEnabled())) throw new BizException(403, "账号已被停用，请联系管理员");
        LocalDateTime now = LocalDateTime.now();
        if (u.getLockUntil() != null && now.isBefore(u.getLockUntil())) {
            long minutes = Math.max(1, (long) Math.ceil(Duration.between(now, u.getLockUntil()).toSeconds() / 60.0));
            throw BizException.bad("账号已锁定，请" + minutes + "分钟后再试");
        }
        if (!encoder.matches(password, u.getPassword())) {
            // Atomic increment: concurrent wrong-password requests cannot each
            // read the same failCount and overwrite each other to dodge lockout.
            core.users().update(null, new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<SysUser>()
                    .eq("id", u.getId()).setSql("fail_count = COALESCE(fail_count,0) + 1"));
            SysUser fresh = core.users().selectById(u.getId());
            int fails = fresh == null || fresh.getFailCount() == null ? 1 : fresh.getFailCount();
            if (fails >= 5) {
                core.users().update(null, new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<SysUser>()
                        .eq("id", u.getId()).set("lock_until", now.plusMinutes(15)).set("fail_count", 0));
                throw BizException.bad("连续登录失败5次，账号已锁定15分钟");
            }
            throw BizException.bad("用户名或密码错误");
        }
        u.setFailCount(0);
        u.setLockUntil(null);
        core.users().updateById(u);
        return ApiResponse.ok(Map.of("token", jwt.create(u), "user", Views.user(u)));
    }

    @PutMapping("/users/me/password")
    public ApiResponse<Object> changePassword(@RequestBody Map<String, Object> body, HttpServletRequest req) {
        SysUser u = core.currentUser();
        String oldPw = Req.requireStr(body, "oldPassword", "原密码");
        String newPw = Req.requireStr(body, "newPassword", "新密码");
        validatePassword(newPw);
        if (!encoder.matches(oldPw, u.getPassword())) throw BizException.bad("原密码不正确");
        u.setPassword(encoder.encode(newPw));
        core.users().updateById(u);
        // Revoke the current token so a leaked old token dies with the password change.
        String header = req.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7).trim();
            blacklist.revoke(token, jwt.expiryMillis(token));
        }
        core.audit(u.getId(), "CHANGE_PASSWORD", "user:" + u.getId(), "SUCCESS");
        return ApiResponse.ok(Map.of("message", "密码已修改，请重新登录"));
    }

    @PostMapping("/auth/logout")
    public ApiResponse<Object> logout(HttpServletRequest req) {
        core.currentUserId();
        String header = req.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7).trim();
            blacklist.revoke(token, jwt.expiryMillis(token));
        }
        return ApiResponse.ok();
    }

    @GetMapping("/auth/me")
    public ApiResponse<Object> me() {
        return ApiResponse.ok(Views.user(core.currentUser()));
    }

    @PutMapping("/users/me/profile")
    public ApiResponse<Object> profile(@RequestBody Map<String, Object> body) {
        SysUser u = core.currentUser();
        if (body.containsKey("nickname")) u.setNickname(Req.str(body, "nickname"));
        if (body.containsKey("phone")) u.setPhone(Req.str(body, "phone"));
        if (body.containsKey("avatar")) u.setAvatar(Req.str(body, "avatar"));
        if (body.containsKey("taste")) {
            String taste = Req.str(body, "taste");
            if (taste != null && !Set.of("LIGHT", "MILD", "MEDIUM", "HOT", "ANY").contains(taste))
                throw BizException.bad("口味取值不正确");
            u.setTaste(taste);
        }
        if (body.containsKey("avoidTags")) u.setAvoidTags(Req.str(body, "avoidTags"));
        if (body.containsKey("allergyTags")) u.setAllergyTags(Req.str(body, "allergyTags"));
        if (body.containsKey("prefRemark")) u.setPrefRemark(Req.str(body, "prefRemark"));
        core.users().updateById(u);
        return ApiResponse.ok(Views.user(u));
    }

    @PostMapping("/users/me/cancel")
    public ApiResponse<Object> cancel(HttpServletRequest req) {
        SysUser u = core.currentUser();
        List<OrderShare> unpaid = core.shares().selectList(new LambdaQueryWrapper<OrderShare>()
                .eq(OrderShare::getUserId, u.getId()).eq(OrderShare::getPayStatus, "UNPAID"));
        for (OrderShare s : unpaid) {
            OrderMaster o = core.orders().selectById(s.getOrderId());
            if (o != null && ("UNPAID".equals(o.getPayStatus()) || "PARTIAL".equals(o.getPayStatus())))
                throw BizException.bad("存在待支付账单，无法注销账号");
        }
        Long processing = core.afterSales().selectCount(new LambdaQueryWrapper<AfterSale>()
                .eq(AfterSale::getUserId, u.getId()).in(AfterSale::getStatus, "PENDING", "PROCESSING"));
        if (processing != null && processing > 0) throw BizException.bad("存在处理中的售后，无法注销账号");
        core.users().deleteById(u.getId()); // logical delete
        core.audit(u.getId(), "CANCEL_ACCOUNT", "user:" + u.getId(), "SUCCESS");
        String header = req.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7).trim();
            blacklist.revoke(token, jwt.expiryMillis(token));
        }
        return ApiResponse.ok();
    }
}
