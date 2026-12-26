package com.baiwei.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baiwei.entity.SysUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * First-run administrator bootstrap. No built-in accounts or seed data:
 * set ADMIN_USERNAME and ADMIN_PASSWORD (8+ chars) in the environment and
 * the admin account is created once if it does not exist yet. Existing
 * accounts are never modified, so the variables can stay set across restarts.
 * Merchants are created by the admin; regular users self-register.
 */
@Component
public class DataInitializer implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final CoreService core;
    private final PasswordEncoder encoder;
    private final String adminUsername;
    private final String adminPassword;

    public DataInitializer(CoreService core, PasswordEncoder encoder,
                           @Value("${baiwei.admin.username:}") String adminUsername,
                           @Value("${baiwei.admin.password:}") String adminPassword) {
        this.core = core;
        this.encoder = encoder;
        this.adminUsername = adminUsername == null ? "" : adminUsername.trim();
        this.adminPassword = adminPassword == null ? "" : adminPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (adminUsername.isEmpty() && adminPassword.isEmpty()) {
            log.warn("未设置 ADMIN_USERNAME/ADMIN_PASSWORD，跳过管理员初始化；首次部署请设置后重启创建管理员。");
            return;
        }
        if (adminUsername.isEmpty() || adminPassword.length() < 8) {
            throw new IllegalStateException(
                    "ADMIN_USERNAME 与 ADMIN_PASSWORD 必须同时设置，且密码至少 8 位。");
        }
        SysUser existing = core.users().selectOne(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, adminUsername));
        if (existing != null) return; // already created; never reset its password
        SysUser admin = new SysUser();
        admin.setUsername(adminUsername);
        admin.setPassword(encoder.encode(adminPassword));
        admin.setNickname("管理员");
        admin.setRole("ADMIN");
        admin.setTaste("ANY");
        admin.setEnabled(true);
        admin.setFailCount(0);
        core.users().insert(admin);
        log.info("已创建管理员账号：{}", adminUsername);
    }
}
