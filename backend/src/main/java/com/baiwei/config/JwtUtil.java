package com.baiwei.config;

import com.baiwei.entity.SysUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Date;

/**
 * JWT signing/verification.
 *
 * Security policy: there is NO built-in default secret (the repo is public,
 * a shipped default would let anyone forge an admin token).
 * - JWT_SECRET set (>=32 chars, not the old public demo value): use it.
 * - Not set + prod profile: refuse to start.
 * - Not set + local/demo: generate an ephemeral random secret and warn loudly.
 *   Tokens stop working after a restart (users just log in again), but nobody
 *   can forge tokens from the public source code.
 */
@Component
public class JwtUtil {
    private static final Logger log = LoggerFactory.getLogger(JwtUtil.class);
    /** The previously shipped public demo default; never accept it again. */
    private static final String KNOWN_PUBLIC_DEFAULT = "baiwei-course-demo-secret-key-change-me-0123456789";

    private final SecretKey key;
    private final long expireMillis;

    public JwtUtil(@Value("${baiwei.jwt.secret:}") String secret,
                   @Value("${baiwei.jwt.expire-hours:2}") long expireHours,
                   Environment env) throws Exception {
        boolean prod = Arrays.stream(env.getActiveProfiles())
                .anyMatch(p -> p.equalsIgnoreCase("prod") || p.equalsIgnoreCase("production"));
        String s = secret == null ? "" : secret.trim();
        if (s.isEmpty() || s.equals(KNOWN_PUBLIC_DEFAULT) || s.length() < 32) {
            if (prod) {
                throw new IllegalStateException(
                        "JWT_SECRET 未设置、过短或仍为公开演示默认值，生产环境拒绝启动。请设置环境变量 JWT_SECRET（至少32位随机字符串）。");
            }
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            this.key = Keys.hmacShaKeyFor(random);
            log.warn("============================================================");
            log.warn("警告：未设置 JWT_SECRET，已生成临时随机密钥。");
            log.warn("本地演示可正常使用，但重启后所有登录令牌失效，需重新登录。");
            log.warn("正式部署请设置环境变量 JWT_SECRET（至少32位随机字符串）。");
            log.warn("============================================================");
        } else {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            this.key = Keys.hmacShaKeyFor(digest);
        }
        this.expireMillis = expireHours * 3600_000L;
    }

    public String create(SysUser user) {
        Date now = new Date();
        return Jwts.builder()
                .subject(String.valueOf(user.getId()))
                .claim("username", user.getUsername())
                .claim("role", user.getRole())
                .issuedAt(now)
                .expiration(new Date(now.getTime() + expireMillis))
                .signWith(key)
                .compact();
    }

    public Claims parse(String token) {
        try {
            Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            // Reject tokens claiming an absurd lifetime (forged exp far in the future).
            if (c.getIssuedAt() != null && c.getExpiration() != null
                    && c.getExpiration().getTime() - c.getIssuedAt().getTime() > expireMillis + 300_000L) {
                return null;
            }
            return c;
        } catch (Exception e) {
            return null;
        }
    }

    public long expiryMillis(String token) {
        Claims c = parse(token);
        return c == null || c.getExpiration() == null ? System.currentTimeMillis() : c.getExpiration().getTime();
    }
}
