package com.baiwei;

import com.baiwei.common.SplitCalculator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SplitCalculatorTest {
    private static BigDecimal bd(String s) { return new BigDecimal(s); }
    private static List<SplitCalculator.Member> members(String... personals) {
        java.util.List<SplitCalculator.Member> ms = new java.util.ArrayList<>();
        for (int i = 0; i < personals.length; i++)
            ms.add(new SplitCalculator.Member(i + 1, bd(personals[i]), i));
        return ms;
    }
    private static void assertAmounts(List<SplitCalculator.Result> rs, String... expected) {
        assertEquals(expected.length, rs.size());
        for (int i = 0; i < expected.length; i++)
            assertEquals(0, bd(expected[i]).compareTo(rs.get(i).amount()),
                    "member " + i + " expected " + expected[i] + " got " + rs.get(i).amount());
    }
    private static BigDecimal sum(List<SplitCalculator.Result> rs) {
        return rs.stream().map(SplitCalculator.Result::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Appendix A.1: personal 30/20/10 + public 30 shared by 3 -> 40/30/20. */
    @Test
    void personalWithPublic() {
        var rs = SplitCalculator.personal(members("30", "20", "10"), bd("30"),
                Set.of(1L, 2L, 3L), bd("0"), bd("0"));
        assertAmounts(rs, "40.00", "30.00", "20.00");
        assertEquals(0, bd("90.00").compareTo(sum(rs)));
    }

    /** Appendix A.2: pre-discount 40/30/20, discount 9 -> 4/3/2, payable 36/27/18. */
    @Test
    void discountProportional() {
        var rs = SplitCalculator.personal(members("30", "20", "10"), bd("30"),
                Set.of(1L, 2L, 3L), bd("0"), bd("9"));
        assertAmounts(rs, "36.00", "27.00", "18.00");
        assertEquals(0, bd("4.00").compareTo(rs.get(0).discountAmount()));
        assertEquals(0, bd("3.00").compareTo(rs.get(1).discountAmount()));
        assertEquals(0, bd("2.00").compareTo(rs.get(2).discountAmount()));
        assertEquals(0, bd("81.00").compareTo(sum(rs)));
    }

    /** Section 9.2: pre 60/30/10, discount 10 -> 6/3/1. */
    @Test
    void discountSixtyThirtyTen() {
        var disc = SplitCalculator.allocateDiscount(
                List.of(bd("60"), bd("30"), bd("10")), List.of(0, 1, 2), bd("10"));
        assertEquals(0, bd("6.00").compareTo(disc.get(0)));
        assertEquals(0, bd("3.00").compareTo(disc.get(1)));
        assertEquals(0, bd("1.00").compareTo(disc.get(2)));
    }

    /** Discount tail cents go to higher pre-discount amounts first. */
    @Test
    void discountTailCents() {
        // pre 10/10/10, discount 0.02 -> proportional floor 0 each, tail 1 cent to first two by join order
        var disc = SplitCalculator.allocateDiscount(
                List.of(bd("10"), bd("10"), bd("10")), List.of(0, 1, 2), bd("0.02"));
        assertEquals(0, bd("0.02").compareTo(disc.stream().reduce(BigDecimal.ZERO, BigDecimal::add)));
        assertEquals(0, bd("0.01").compareTo(disc.get(0)));
        assertEquals(0, bd("0.01").compareTo(disc.get(1)));
        assertEquals(0, bd("0.00").compareTo(disc.get(2)));
    }

    /** Appendix A.3: 100 split by 3 -> 33.34/33.33/33.33 by join order. */
    @Test
    void equalHundredByThree() {
        var rs = SplitCalculator.equal(members("0", "0", "0"), bd("100"));
        assertAmounts(rs, "33.34", "33.33", "33.33");
        assertEquals(0, bd("100.00").compareTo(sum(rs)));
        assertEquals(0, bd("0.01").compareTo(rs.get(0).tailAmount()));
    }

    @Test
    void equalTenByFive() {
        var rs = SplitCalculator.equal(members("0", "0", "0", "0", "0"), bd("10"));
        assertAmounts(rs, "2.00", "2.00", "2.00", "2.00", "2.00");
    }

    /** Custom amounts must sum exactly; error message states the difference. */
    @Test
    void customSumMismatchRejected() {
        var ex = assertThrows(IllegalArgumentException.class, () ->
                SplitCalculator.custom(members("0", "0", "0"),
                        Map.of(1L, bd("30"), 2L, bd("30"), 3L, bd("39.99")), bd("100")));
        assertTrue(ex.getMessage().contains("0.01"), ex.getMessage());
    }

    @Test
    void customValidAndNegativeRejected() {
        var rs = SplitCalculator.custom(members("0", "0", "0"),
                Map.of(1L, bd("50"), 2L, bd("30"), 3L, bd("20")), bd("100"));
        assertAmounts(rs, "50.00", "30.00", "20.00");
        assertThrows(IllegalArgumentException.class, () ->
                SplitCalculator.custom(members("0", "0"),
                        Map.of(1L, bd("-1"), 2L, bd("101")), bd("100")));
    }

    /** Packaging fee shared by all with tail cents; total stays exact. */
    @Test
    void packagingFeeTail() {
        // personal 10 each, packaging 2.00 by 3 -> 0.67/0.67/0.66 extra (equal personal -> join order)
        var rs = SplitCalculator.personal(members("10", "10", "10"), bd("0"),
                Set.of(1L, 2L, 3L), bd("2.00"), bd("0"));
        assertAmounts(rs, "10.67", "10.67", "10.66");
        assertEquals(0, bd("32.00").compareTo(sum(rs)));
    }

    /** Public dish only shared by participants. */
    @Test
    void publicOnlyParticipants() {
        var rs = SplitCalculator.personal(members("10", "10", "10"), bd("30"),
                Set.of(1L, 2L), bd("0"), bd("0"));
        assertAmounts(rs, "25.00", "25.00", "10.00");
        assertEquals(0, bd("60.00").compareTo(sum(rs)));
    }

    @Test
    void publicWithoutParticipantsRejected() {
        assertThrows(IllegalArgumentException.class, () ->
                SplitCalculator.personal(members("10", "10"), bd("30"),
                        Set.of(), bd("0"), bd("0")));
    }
}
