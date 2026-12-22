package dev.erebus.client.module.combat.legacy;

import dev.erebus.client.module.combat.legacy.HealPlan.Way;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure: which healing Heal uses, and when there is room for it. */
class HealPlanTest {
    private static final double FAR = 20;

    private static Way way(double hp, double nearest, boolean head, boolean splash, boolean apple, boolean drink) {
        return HealPlan.choose(hp, 12, 6, nearest, 3.5, 6, head, splash, apple, drink);
    }

    @Test
    void waitsUntilYouNeedIt() {
        assertEquals(Way.NONE, way(12.5, FAR, true, true, true, true));
        assertEquals(Way.NONE, way(5, FAR, false, false, false, false));
    }

    @Test
    void theQuickestComesFirst() {
        assertEquals(Way.HEAD, way(10, FAR, true, true, true, true));
        assertEquals(Way.SPLASH, way(10, FAR, false, true, true, true));
        assertEquals(Way.APPLE, way(10, FAR, false, false, true, true));
        assertEquals(Way.DRINK, way(10, FAR, false, false, false, true));
    }

    @Test
    void needsRoomForWhatItTakes() {
        assertEquals(Way.HEAD, way(10, 1, true, true, true, true)); // a head is one click
        assertEquals(Way.NONE, way(10, 3, false, true, true, true));
        assertEquals(Way.SPLASH, way(10, 4, false, true, true, true));
        assertEquals(Way.NONE, way(10, 4, false, false, true, true)); // eating takes 1.6 seconds
        assertEquals(Way.APPLE, way(10, 6, false, false, true, true));
    }

    @Test
    void anEmergencyDoesNotWaitForRoom() {
        assertEquals(Way.SPLASH, way(6, 1, false, true, true, false));
        assertEquals(Way.APPLE, way(4, 1, false, false, true, false));
    }
}
