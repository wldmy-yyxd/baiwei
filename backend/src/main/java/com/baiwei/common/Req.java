package com.baiwei.common;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/** Lenient extraction from JSON request maps with clear 400 messages. */
public final class Req {
    private Req() {}
    public static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public static String str(Map<String, Object> m, String k) {
        Object v = m == null ? null : m.get(k);
        return v == null ? null : String.valueOf(v).trim();
    }
    public static String requireStr(Map<String, Object> m, String k, String label) {
        String v = str(m, k);
        if (v == null || v.isEmpty()) throw BizException.bad(label + "不能为空");
        return v;
    }
    public static Long lng(Map<String, Object> m, String k) {
        Object v = m == null ? null : m.get(k);
        if (v == null) return null;
        try {
            if (v instanceof Number n) {
                // Reject fractional ids like 1.9 instead of silently truncating.
                if (n.doubleValue() != Math.floor(n.doubleValue())) throw new NumberFormatException();
                return n.longValue();
            }
            return Long.valueOf(String.valueOf(v).trim());
        } catch (Exception e) { throw BizException.bad(k + "格式不正确"); }
    }
    public static Long requireLng(Map<String, Object> m, String k, String label) {
        Long v = lng(m, k);
        if (v == null) throw BizException.bad(label + "不能为空");
        return v;
    }
    public static Integer integer(Map<String, Object> m, String k) {
        Object v = m == null ? null : m.get(k);
        if (v == null) return null;
        try {
            if (v instanceof Number n) {
                if (n.doubleValue() != Math.floor(n.doubleValue())) throw new NumberFormatException();
                return n.intValue();
            }
            return Integer.valueOf(String.valueOf(v).trim());
        } catch (Exception e) { throw BizException.bad(k + "格式不正确"); }
    }
    public static BigDecimal decimal(Map<String, Object> m, String k) {
        Object v = m == null ? null : m.get(k);
        if (v == null) return null;
        try { return new BigDecimal(String.valueOf(v).trim()); }
        catch (Exception e) { throw BizException.bad(k + "格式不正确"); }
    }
    public static Boolean bool(Map<String, Object> m, String k) {
        Object v = m == null ? null : m.get(k);
        if (v == null) return null;
        if (v instanceof Boolean b) return b;
        // Strict: 1/"yes" must not silently become false (e.g. an oppose vote).
        String s = String.valueOf(v).trim();
        if ("true".equalsIgnoreCase(s)) return Boolean.TRUE;
        if ("false".equalsIgnoreCase(s)) return Boolean.FALSE;
        throw BizException.bad(k + "须为布尔值");
    }
    public static LocalDateTime dateTime(Map<String, Object> m, String k) {
        String v = str(m, k);
        if (v == null || v.isEmpty()) return null;
        try {
            String s = v.replace('T', ' ');
            if (s.length() == 16) s += ":00";
            return LocalDateTime.parse(s, FMT);
        } catch (Exception e) { throw BizException.bad(k + "时间格式应为 yyyy-MM-dd HH:mm:ss"); }
    }
    public static String fmt(LocalDateTime t) { return t == null ? null : t.format(FMT); }
}
