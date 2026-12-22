package com.baiwei.common;

import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Single-node sliding-window rate limiter (in-memory).
 * Keys are namespaced by callers, e.g. "login:ip:1.2.3.4", "ai:user:42".
 * Suitable for the course/demo single-instance deployment; move to Redis
 * when running multiple instances.
 */
@Component
public class RateLimiter {
    private final Map<String, Deque<Long>> windows = new ConcurrentHashMap<>();

    /** Returns true if the call is allowed (and records it), false if over limit. */
    public boolean tryAcquire(String key, int maxCalls, long windowMillis) {
        long now = System.currentTimeMillis();
        Deque<Long> q = windows.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() > windowMillis) q.pollFirst();
            if (q.size() >= maxCalls) return false;
            q.addLast(now);
            return true;
        }
    }

    public void check(String key, int maxCalls, long windowMillis, String message) {
        if (!tryAcquire(key, maxCalls, windowMillis)) throw new BizException(429, message);
    }

    /** Best-effort client IP; only trusts the socket address (no XFF spoofing). */
    public static String clientIp(jakarta.servlet.http.HttpServletRequest req) {
        return req == null ? "unknown" : req.getRemoteAddr();
    }
}
