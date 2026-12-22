package com.baiwei.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Deterministic money splitting. All arithmetic is done in cents so that
 * member amounts always sum exactly to the order total.
 * Tail cents: EQUAL -> join order; PERSONAL public/packaging -> higher
 * personal amount first, ties by join order; discount remainder -> higher
 * pre-discount amount first, ties by join order, at most 0.01 per member per round.
 */
public final class SplitCalculator {
    private SplitCalculator() {
    }

    public record Member(long userId, BigDecimal personal, int joinOrder) {
    }

    public record Result(long userId, BigDecimal amount, BigDecimal discountAmount, BigDecimal tailAmount) {
    }

    public static BigDecimal money(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP);
    }

    static long cents(BigDecimal v) {
        return money(v).movePointRight(2).longValueExact();
    }

    static BigDecimal fromCents(long c) {
        return BigDecimal.valueOf(c, 2);
    }

    /**
     * Distribute totalCents equally over priority-ordered indices; first `remainder` get +1 cent. Returns cents per index and tail cents per index.
     */
    private static void distribute(long totalCents, List<Integer> priority, long[] out, long[] tail) {
        if (priority.isEmpty()) {
            if (totalCents != 0) throw new IllegalArgumentException("没有参与分摊的成员");
            return;
        }
        long base = Math.floorDiv(totalCents, priority.size());
        long rem = totalCents - base * priority.size();
        for (int i = 0; i < priority.size(); i++) {
            int idx = priority.get(i);
            long extra = i < rem ? 1 : 0;
            out[idx] += base + extra;
            if (tail != null) tail[idx] += extra;
        }
    }

    private static List<Integer> priorityByAmount(List<Member> members, long[] amounts, Collection<Integer> subset) {
        List<Integer> idx = new ArrayList<>(subset);
        idx.sort((a, b) -> {
            int c = Long.compare(amounts[b], amounts[a]);
            return c != 0 ? c : Integer.compare(members.get(a).joinOrder(), members.get(b).joinOrder());
        });
        return idx;
    }

    /**
     * PERSONAL: personal dishes own; public dishes shared by participants; packaging shared by all; then discount.
     */
    public static List<Result> personal(List<Member> members, BigDecimal publicTotal,
                                        Set<Long> publicParticipantIds, BigDecimal packagingFee, BigDecimal discount) {
        int n = members.size();
        long[] pre = new long[n];
        long[] tail = new long[n];
        for (int i = 0; i < n; i++) pre[i] = cents(members.get(i).personal());
        List<Integer> participants = new ArrayList<>();
        for (int i = 0; i < n; i++) if (publicParticipantIds.contains(members.get(i).userId())) participants.add(i);
        if (cents(publicTotal) > 0 && participants.isEmpty())
            throw new IllegalArgumentException("公共菜品需要至少一名成员参与公共分摊");
        distribute(cents(publicTotal), priorityByAmount(members, pre, participants), pre, tail);
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < n; i++) all.add(i);
        distribute(cents(packagingFee), priorityByAmount(members, pre, all), pre, tail);
        long[] disc = discountCents(members, pre, cents(discount));
        List<Result> rs = new ArrayList<>();
        for (int i = 0; i < n; i++)
            rs.add(new Result(members.get(i).userId(), fromCents(pre[i] - disc[i]), fromCents(disc[i]), fromCents(tail[i])));
        return rs;
    }

    /**
     * EQUAL: total shared equally, tail cents by join order (100/3 -> 33.34, 33.33, 33.33).
     */
    public static List<Result> equal(List<Member> members, BigDecimal total) {
        int n = members.size();
        long[] amt = new long[n];
        long[] tail = new long[n];
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < n; i++) idx.add(i);
        idx.sort(Comparator.comparingInt(i -> members.get(i).joinOrder()));
        distribute(cents(total), idx, amt, tail);
        List<Result> rs = new ArrayList<>();
        for (int i = 0; i < n; i++)
            rs.add(new Result(members.get(i).userId(), fromCents(amt[i]), fromCents(0), fromCents(tail[i])));
        return rs;
    }

    /**
     * CUSTOM: non-negative and sum must equal total exactly.
     */
    public static List<Result> custom(List<Member> members, Map<Long, BigDecimal> amounts, BigDecimal total) {
        long sum = 0;
        List<Result> rs = new ArrayList<>();
        for (Member m : members) {
            BigDecimal a = amounts.get(m.userId());
            if (a == null) throw new IllegalArgumentException("自定义金额缺少成员金额");
            if (a.signum() < 0) throw new IllegalArgumentException("自定义金额不能为负数");
            long c = cents(a);
            sum += c;
            rs.add(new Result(m.userId(), fromCents(c), fromCents(0), fromCents(0)));
        }
        long diff = cents(total) - sum;
        if (diff != 0) {
            throw new IllegalArgumentException("自定义金额合计与订单应付金额相差 "
                    + fromCents(Math.abs(diff)).toPlainString() + " 元（合计 "
                    + fromCents(sum).toPlainString() + " 元，订单应付 "
                    + money(total).toPlainString() + " 元）");
        }
        return rs;
    }

    /**
     * Proportional discount allocation in cents with tail distribution. Public for tests/reuse.
     */
    public static List<BigDecimal> allocateDiscount(List<BigDecimal> preAmounts, List<Integer> joinOrders, BigDecimal discount) {
        List<Member> ms = new ArrayList<>();
        long[] pre = new long[preAmounts.size()];
        for (int i = 0; i < preAmounts.size(); i++) {
            ms.add(new Member(i, preAmounts.get(i), joinOrders.get(i)));
            pre[i] = cents(preAmounts.get(i));
        }
        long[] disc = discountCents(ms, pre, cents(discount));
        List<BigDecimal> rs = new ArrayList<>();
        for (long d : disc) rs.add(fromCents(d));
        return rs;
    }

    private static long[] discountCents(List<Member> members, long[] pre, long discountCents) {
        long[] disc = new long[pre.length];
        if (discountCents <= 0) return disc;
        long totalPre = Arrays.stream(pre).sum();
        if (totalPre <= 0) return disc;
        if (discountCents > totalPre) discountCents = totalPre;
        long allocated = 0;
        for (int i = 0; i < pre.length; i++) {
            disc[i] = discountCents * pre[i] / totalPre; // floor to cent
            allocated += disc[i];
        }
        long rem = discountCents - allocated;
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < pre.length; i++) all.add(i);
        List<Integer> priority = priorityByAmount(members, pre, all);
        // each member at most 0.01 per round
        while (rem > 0) {
            for (int idx : priority) {
                if (rem == 0) break;
                if (disc[idx] < pre[idx]) {
                    disc[idx]++;
                    rem--;
                }
            }
        }
        return disc;
    }
}
