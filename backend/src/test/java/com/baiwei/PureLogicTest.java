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

    /** 代付/付清全桌校验：非成员拒绝、已付拒绝重复付、关单拒绝。 */
    @Test
    void payShareRejection() {
        assertNull(PureLogic.payShareRejection(true, "UNPAID", "UNPAID"));
        assertNull(PureLogic.payShareRejection(true, "UNPAID", "PARTIAL"));
        assertEquals("NOT_MEMBER", PureLogic.payShareRejection(false, "UNPAID", "UNPAID"));
        assertEquals("ALREADY_PAID", PureLogic.payShareRejection(true, "PAID", "PARTIAL"));
        assertEquals("ORDER_CLOSED", PureLogic.payShareRejection(true, "UNPAID", "CLOSED"));
        assertEquals("ORDER_NOT_PAYABLE", PureLogic.payShareRejection(true, "UNPAID", "PAID"));
    }

    /** AI房间起名（规则引擎）：3个候选互不重名、长度合规、不再清一色默认名。 */
    @Test
    void roomNameCandidates() {
        var names = PureLogic.roomNameCandidates("川香小馆", "主打川味家常菜，麻辣鲜香",
                4, "DINE_IN", "", 18, 0);
        assertEquals(3, names.size());
        assertEquals(3, names.stream().distinct().count());
        assertTrue(names.stream().allMatch(n -> n.length() >= 2 && n.length() <= 12));
        assertTrue(names.stream().noneMatch("周末聚餐"::equals));
        // 生日场景带场景词；换seed（换一批）候选会变
        var birthday = PureLogic.roomNameCandidates("川香小馆", "主打川味家常菜",
                6, "DINE_IN", "朋友过生日", 19, 0);
        assertTrue(birthday.stream().anyMatch(n -> n.contains("生日")));
        assertEquals(3, birthday.stream().distinct().count());
        var anotherBatch = PureLogic.roomNameCandidates("川香小馆", "主打川味家常菜，麻辣鲜香",
                4, "DINE_IN", "", 18, 5);
        assertNotEquals(names, anotherBatch);
        // LLM候选清洗：去引号空格、超长与敏感词拒绝
        assertEquals("辣味江湖局", PureLogic.cleanRoomName("“辣味 江湖局”"));
        assertNull(PureLogic.cleanRoomName("这是一个超过十二个字的房间名字啊"));
        assertNull(PureLogic.cleanRoomName("赌博局"));
        assertNull(PureLogic.cleanRoomName(""));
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
