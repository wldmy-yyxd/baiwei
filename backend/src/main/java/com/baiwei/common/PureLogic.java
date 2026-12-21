package com.baiwei.common;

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
}
