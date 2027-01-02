package dev.erebus.arena.client;

import dev.erebus.arena.client.ResetPlan.Act;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure: when a fighter leaves, when it eats, and when it fights. */
class ResetPlanTest {
    private static final double CLOSE = 2, FAR = 20;

    @Test
    void unhurtFights() {
        assertEquals(Act.FIGHT, ResetPlan.next(20, 0, CLOSE, false));
        assertEquals(Act.FIGHT, ResetPlan.next(20, 0, FAR, false));
    }

    @Test
    void lowAndCloseLeaves() {
        assertEquals(Act.LEAVE, ResetPlan.next(9.5f, 0, CLOSE, false));
        assertEquals(Act.LEAVE, ResetPlan.next(9.5f, 0, 5.9, false), "no room to eat yet");
        assertEquals(Act.FIGHT, ResetPlan.next(10, 0, CLOSE, false), "ten is enough");
    }

    @Test
    void hurtWithRoomEats() {
        assertEquals(Act.EAT, ResetPlan.next(14, 0, 6, false));
        assertEquals(Act.EAT, ResetPlan.next(5, 0, FAR, false), "the room is there, so it needn't leave first");
        assertEquals(Act.FIGHT, ResetPlan.next(14, 0, 5.9, false));
    }

    @Test
    void absorptionCountsForLeavingOnly() {
        assertEquals(Act.FIGHT, ResetPlan.next(7, 4, CLOSE, false));
        assertEquals(Act.EAT, ResetPlan.next(7, 8, FAR, false));
    }

    @Test
    void healingLeavesButDoesntEat() {
        assertEquals(Act.LEAVE, ResetPlan.next(1, 8, CLOSE, true));
        assertEquals(Act.FIGHT, ResetPlan.next(8, 0, FAR, true), "away already");
    }
}
