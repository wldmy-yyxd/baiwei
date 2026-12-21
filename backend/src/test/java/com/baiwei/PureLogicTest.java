package com.baiwei;

import com.baiwei.common.PureLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PureLogicTest {
    /** AT-03: 4 voters, 2 support not passed, 3 support passed. */
    @Test
    void voteThreshold() {
        assertFalse(PureLogic.votePassed(2, 4));
        assertTrue(PureLogic.votePassed(3, 4));
        assertFalse(PureLogic.votePassed(1, 2));
        assertTrue(PureLogic.votePassed(2, 3));
        assertNull(PureLogic.voteDecided(2, 0, 4));
        assertEquals("PASSED", PureLogic.voteDecided(3, 0, 4));
        assertEquals("REJECTED", PureLogic.voteDecided(2, 2, 4));
        assertEquals("REJECTED", PureLogic.voteDecided(0, 2, 4));
        assertEquals("PASSED", PureLogic.voteDecided(2, 1, 3));
    }

    /** AT-08: fulfill WAITING->COOKING->COMPLETED, no skipping or rollback. */
    @Test
    void fulfillStateMachine() {
        assertTrue(PureLogic.canFulfill("WAITING", "COOKING"));
        assertTrue(PureLogic.canFulfill("WAITING", "REJECTED"));
        assertTrue(PureLogic.canFulfill("COOKING", "COMPLETED"));
        assertFalse(PureLogic.canFulfill("WAITING", "COMPLETED"));
        assertFalse(PureLogic.canFulfill("COMPLETED", "COOKING"));
        assertFalse(PureLogic.canFulfill("COOKING", "WAITING"));
        assertFalse(PureLogic.canFulfill("REJECTED", "COOKING"));
    }

    @Test
    void afterSaleStateMachine() {
        assertTrue(PureLogic.canAfterSale("PENDING", "PROCESSING"));
        assertTrue(PureLogic.canAfterSale("PROCESSING", "DONE"));
        assertTrue(PureLogic.canAfterSale("PENDING", "REJECTED"));
        assertFalse(PureLogic.canAfterSale("DONE", "PROCESSING"));
        assertFalse(PureLogic.canAfterSale("REJECTED", "DONE"));
    }
}
