package com.baiwei.config;

import com.baiwei.entity.SysUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Date;

/**
 * JWT signing/verification.
 *
 * Security policy: there is NO built-in default secret.
 * JWT_SECRET must be set (>=32 chars, not a previously published value);
 * otherwise the application refuses to start.
 */
@Component
public class JwtUtil {
    /** A previously published default value; never accept it. */
    private static final String KNOWN_PUBLIC_DEFAULT = "baiwei-course-demo-secret-key-change-me-0123456789";

    private final SecretKey key;
    private final long expireMillis;

    public JwtUtil(@Value("${baiwei.jwt.secret:}") String secret,
                   @Value("${baiwei.jwt.expire-hours:2}") long expireHours) throws Exception {
        String s = secret == null ? "" : secret.trim();
        if (s.isEmpty() || s.equals(KNOWN_PUBLIC_DEFAULT) || s.length() < 32) {
            throw new IllegalStateException(
                    "JWT_SECRET 未设置、过短或仍为旧公开默认值，拒绝启动。请设置环境变量 JWT_SECRET（至少32位随机字符串）。");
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
