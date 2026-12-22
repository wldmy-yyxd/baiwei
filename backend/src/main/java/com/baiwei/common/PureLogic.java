package com.baiwei.common;

import java.util.ArrayList;
import java.util.List;

/** Pure, unit-testable business rules: voting threshold and state machines. */
public final class PureLogic {
    private PureLogic() {}

    /** Strictly more than 50% support passes. 4 voters need at least 3. */
    public static boolean votePassed(int support, int voterCount) {
        return voterCount > 0 && support * 2 > voterCount;
    }

    /** Outcome already determined before deadline / all votes cast. Returns "PASSED", "REJECTED" or null. */
    public static String voteDecided(int support, int oppose, int voterCount) {
        if (voterCount <= 0) return "REJECTED";
        if (votePassed(support, voterCount)) return "PASSED";
        int remaining = voterCount - support - oppose;
        if (remaining <= 0) return "REJECTED";
        // even if every remaining voter supports, threshold unreachable
        if ((support + remaining) * 2 <= voterCount) return "REJECTED";
        return null;
    }

    /**
     * Whether a share may be paid now (by its owner or by another member
     * paying on their behalf). Returns null when allowed, else the reason.
     * Payer must be a member of the same order; the share must be unpaid
     * and the order still awaiting payment.
     */
    public static String payShareRejection(boolean payerIsMember, String sharePayStatus,
                                           String orderPayStatus) {
        if (!payerIsMember) return "NOT_MEMBER";
        if ("PAID".equals(sharePayStatus)) return "ALREADY_PAID";
        if ("CLOSED".equals(orderPayStatus)) return "ORDER_CLOSED";
        if (!"UNPAID".equals(orderPayStatus) && !"PARTIAL".equals(orderPayStatus))
            return "ORDER_NOT_PAYABLE";
        return null;
    }

    /** Fulfill state machine: WAITING -> COOKING -> COMPLETED, WAITING -> REJECTED. No skipping/rollback. */
    public static boolean canFulfill(String from, String to) {
        return ("WAITING".equals(from) && ("COOKING".equals(to) || "REJECTED".equals(to)))
                || ("COOKING".equals(from) && "COMPLETED".equals(to));
    }

    /** After-sale: PENDING -> PROCESSING -> DONE/REJECTED; PENDING may go directly to DONE/REJECTED. */
    public static boolean canAfterSale(String from, String to) {
        return ("PENDING".equals(from) && ("PROCESSING".equals(to) || "DONE".equals(to) || "REJECTED".equals(to)))
                || ("PROCESSING".equals(from) && ("DONE".equals(to) || "REJECTED".equals(to)));
    }

    // ---- AI room naming (rule engine; LLM output is cleaned by cleanRoomName) ----

    private static final List<String> NAME_BLOCKLIST = List.of(
            "赌博", "博彩", "色情", "毒品", "诈骗", "裸聊", "代开发票", "刷单");

    /**
     * Clean one candidate room name (e.g. from the LLM): strip quotes,
     * spaces and trailing punctuation; accept only 2-12 chars with no
     * blocklisted word. Returns null when unusable.
     */
    public static String cleanRoomName(String raw) {
        if (raw == null) return null;
        String name = raw.trim()
                .replaceAll("^[\"'“”‘’《【\\[（(]+", "")
                .replaceAll("[\"'“”‘’》】\\]）)。．.！!？?，,、：:；;]+$", "")
                .replaceAll("\\s+", "");
        if (name.length() < 2 || name.length() > 12) return null;
        for (String bad : NAME_BLOCKLIST) if (name.contains(bad)) return null;
        return name;
    }

    /**
     * Rule-engine room names: combine merchant, cuisine hint, headcount,
     * meal time and the user's scene wish into a pool, then rotate by seed
     * so “换一批” yields different names. Always 3 distinct names, never a
     * one-size-fits-all default.
     */
    public static List<String> roomNameCandidates(String merchantName, String merchantIntro,
                                                  int plannedCount, String diningType,
                                                  String extra, int hour, long seed) {
        String merchant = merchantName == null || merchantName.isBlank() ? "百味" : merchantName.trim();
        String shortName = merchant.replaceAll("(小馆|饭店|餐厅|食堂|酒楼|餐馆)$", "");
        if (shortName.length() > 4) shortName = shortName.substring(0, 4);
        if (shortName.isBlank()) shortName = "百味";
        String hay = merchant + " " + (merchantIntro == null ? "" : merchantIntro)
                + " " + (extra == null ? "" : extra);
        String flavor = flavorWord(hay);
        String scene = sceneWord(extra == null ? "" : extra);
        String meal = hour < 10 ? "早餐局" : hour < 14 ? "午餐局"
                : hour < 17 ? "下午茶局" : hour < 21 ? "晚餐局" : "夜宵局";
        String people = plannedCount + "人";
        String peopleCn = chineseNumeral(plannedCount) + "人";
        boolean takeaway = "TAKEAWAY".equals(diningType);

        List<String> pool = new ArrayList<>();
        if (!scene.isBlank()) {
            pool.add(scene + "·" + shortName);
            pool.add(shortName + scene);
            pool.add(scene + people + "局");
        }
        pool.add(flavor + "江湖局");
        pool.add(shortName + peopleCn + "行");
        pool.add(shortName + people + "局");
        pool.add(flavor + meal);
        pool.add(peopleCn + "成席");
        pool.add(shortName + "小聚");
        pool.add(flavor + "小分队");
        pool.add(takeaway ? shortName + "外带局" : shortName + "堂食局");
        pool.add("百味" + people + "局");
        pool.add(flavor + "干饭局");

        List<String> distinct = new ArrayList<>();
        for (String candidate : pool) {
            String cleaned = cleanRoomName(candidate);
            if (cleaned != null && !distinct.contains(cleaned)) distinct.add(cleaned);
        }
        List<String> out = new ArrayList<>();
        int start = distinct.isEmpty() ? 0 : (int) Math.floorMod(seed, distinct.size());
        for (int i = 0; i < distinct.size() && out.size() < 3; i++)
            out.add(distinct.get((start + i) % distinct.size()));
        // Pool is built to always hold >=3; this is only a safety net.
        for (int i = 1; out.size() < 3; i++) out.add(shortName + "聚餐" + i);
        return out;
    }

    private static String flavorWord(String hay) {
        if (containsAny(hay, "火锅", "涮")) return "火锅";
        if (containsAny(hay, "烧烤", "烤肉", "烤串")) return "烧烤";
        if (containsAny(hay, "寿司", "日料", "刺身")) return "日料";
        if (containsAny(hay, "川", "麻辣", "辣")) return "辣味";
        if (containsAny(hay, "湘")) return "湘味";
        if (containsAny(hay, "粤", "广式", "茶餐厅")) return "粤味";
        if (containsAny(hay, "饺子", "包子", "面馆", "面食")) return "面食";
        if (containsAny(hay, "海鲜", "鱼", "虾", "蟹")) return "海鲜";
        if (containsAny(hay, "素食", "轻食", "沙拉")) return "轻食";
        return "美味";
    }

    private static String sceneWord(String extra) {
        if (extra.contains("生日")) return "生日宴";
        if (containsAny(extra, "部门", "团建", "同事")) return "部门团建";
        if (containsAny(extra, "同学", "校友")) return "同学聚会";
        if (containsAny(extra, "家人", "家庭", "亲戚")) return "家庭聚餐";
        if (containsAny(extra, "庆祝", "庆功", "升职", "上岸")) return "庆功宴";
        if (containsAny(extra, "请客", "招待", "宴请")) return "宴请局";
        if (containsAny(extra, "朋友", "好友", "闺蜜", "兄弟")) return "好友局";
        return "";
    }

    private static String chineseNumeral(int n) {
        String[] numerals = {"零", "一", "二", "三", "四", "五", "六", "七", "八"};
        return n >= 0 && n < numerals.length ? numerals[n] : String.valueOf(n);
    }

    private static boolean containsAny(String text, String... keys) {
        for (String k : keys) if (text.contains(k)) return true;
        return false;
    }
}
