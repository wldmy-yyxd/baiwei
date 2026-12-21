package com.baiwei.config;

import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Token invalidation list. Default in-memory implementation;
 * Redis is optional (baiwei.redis.enabled=false) and never blocks startup.
 */
@Component
public class TokenBlacklist {
    private final ConcurrentHashMap<String, Long> revoked = new ConcurrentHashMap<>();

    public void revoke(String token, long expiryMillis) {
        revoked.put(token, expiryMillis);
        long now = System.currentTimeMillis();
        revoked.entrySet().removeIf(e -> e.getValue() < now);
    }

    public boolean isRevoked(String token) {
        Long exp = revoked.get(token);
        if (exp == null) return false;
        if (exp < System.currentTimeMillis()) { revoked.remove(token); return false; }
        return true;
    }
}
