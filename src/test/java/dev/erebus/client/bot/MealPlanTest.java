package dev.erebus.client.bot;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: when the bot begins to eat, and when it stops in the middle. */
class MealPlanTest {
    private static final double AT = MealPlan.HEALTH, ROOM = MealPlan.ROOM;

    @Test
    void hurtWithRoomEats() {
        assertTrue(MealPlan.eat(8, AT, 12, ROOM, false));
        assertTrue(MealPlan.eat(14, 14, 6, 6, false), "both just so");
    }

    @Test
    void hurtWithoutRoomWaits() {
        assertFalse(MealPlan.eat(8, AT, 5.9, ROOM, false));
        assertFalse(MealPlan.eat(1, AT, 2, ROOM, false), "however low");
    }

    @Test
    void fullHealthDoesnt() {
        assertFalse(MealPlan.eat(20, AT, 12, ROOM, false));
        assertFalse(MealPlan.eat(14.5, 14, 12, ROOM, false));
    }

    @Test
    void stillRegeneratingWaits() {
        assertFalse(MealPlan.eat(8, AT, 12, ROOM, true));
    }

    @Test
    void somebodyClosingInStopsIt() {
        assertTrue(MealPlan.stop(1, 3.5, false, false));
        assertTrue(MealPlan.stop(21, 2, false, false), "11 ticks to go");
        assertFalse(MealPlan.stop(1, 3.6, false, false), "not near enough yet");
    }

    @Test
    void nearlyDoneIsFinished() {
        assertFalse(MealPlan.stop(22, 2, false, false), "10 ticks to go");
        assertFalse(MealPlan.stop(32, 0.5, false, false));
        assertFalse(MealPlan.stop(36, 0.5, false, false), "the server's word that it is eaten is on its way");
    }

    @Test
    void lostHandsStopIt() {
        assertTrue(MealPlan.stop(5, 12, true, false));
        assertTrue(MealPlan.stop(31, 12, true, false), "also right before the end");
        assertTrue(MealPlan.stop(5, 12, false, true), "a screen takes them too");
        assertFalse(MealPlan.stop(5, 12, false, false));
    }

    @Test
    void aMealThatNeverEndsStops() {
        assertFalse(MealPlan.stop(50, 12, false, false));
        assertTrue(MealPlan.stop(51, 12, false, false));
    }

    /** Whether the apple is eaten on that very tick or eating hasn't begun yet: no item is in use either way. */
    @Test
    void aPressTheGameHandlesItselfOwesNothing() {
        assertFalse(MealPlan.owesHit(true, false));
    }

    @Test
    void aPressInTheMiddleIsSent() {
        assertTrue(MealPlan.owesHit(true, true), "the game drops it");
        assertTrue(MealPlan.sendsHit(false, false));
        assertFalse(MealPlan.owesHit(false, true), "no press, no hit");
    }

    @Test
    void noHitWithSomebodyElsesItem() {
        assertFalse(MealPlan.sendsHit(true, false), "another module has the hands");
        assertFalse(MealPlan.sendsHit(false, true), "a slot key goes first, and a click of its own is enough");
        assertFalse(MealPlan.sendsHit(true, true));
    }
}
