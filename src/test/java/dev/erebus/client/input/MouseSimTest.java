package dev.erebus.client.input;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The turn's bookkeeping, and how much of the player's own movement counts. */
class MouseSimTest {
    private static final MouseSim.Profile BOWED = new MouseSim.Profile(900, 25, 14, 0.3f, 0f, 0f, 1e9f);
    private static final MouseSim.Profile STRAIGHT = new MouseSim.Profile(900, 25, 14, 0f, 0f, 0f, 1e9f);

    @BeforeEach
    void noRecordedStyle() {
        CameraStyle.forget(); // one left by another test would shape these turns
    }

    @AfterEach
    void letGo() {
        MouseSim.stop();
        MouseSim.handShareOff(this);
        InputLock.release(this);
    }

    @Test
    void aSlowlyDriftingAimIsStillItsCallersTurn() {
        for (float yaw = 10; yaw <= 14; yaw += 0.5f) {
            MouseSim.aim(yaw, yaw / 2, BOWED, false);
            assertTrue(MouseSim.turningTo(yaw, yaw / 2), "lost at " + yaw);
        }
    }

    @Test
    void twoTurnsToTheSameViewCanBeToldApart() {
        MouseSim.aim(10, 0, BOWED, false);
        int first = MouseSim.asked();
        assertEquals(first, MouseSim.asked());
        MouseSim.aim(10, 0, BOWED, false);
        assertNotEquals(first, MouseSim.asked());
    }

    @Test
    void aTurnTakenOverTakesTheNewProfilesBow() {
        MouseSim.aim(10, 0, BOWED, false);
        assertTrue(MouseSim.hand.bend(0.36, 0.1, 0) != 0);
        MouseSim.aim(60, 0, STRAIGHT, false);
        assertEquals(0, MouseSim.hand.bend(0.36, 0.1, 0), 0);
    }

    @Test
    void aWholeShareLeavesTheMouseAlone() {
        assertArrayEquals(new double[]{3, -7.25}, MouseSim.scaledHand(3, -7.25, 1, new double[2]), 0);
    }

    @Test
    void noShareIsNoMovement() {
        double[] carry = {0.4, -0.4};
        for (int i = 0; i < 20; i++) assertArrayEquals(new double[]{0, 0}, MouseSim.scaledHand(9, -9, 0, carry), 0);
        assertArrayEquals(new double[]{0, 0}, carry, 0);
    }

    @Test
    void slowMovementStillAddsUpToItsShare() {
        double[] carry = new double[2];
        double x = 0, y = 0;
        for (int i = 0; i < 400; i++) {
            double[] d = MouseSim.scaledHand(1, -1, 0.25, carry);
            assertEquals(Math.rint(d[0]), d[0], 0, "whole counts only");
            x += d[0];
            y += d[1];
        }
        assertEquals(100, x, 0);
        assertEquals(-100, y, 0);
    }

    @Test
    void aMouseThatStoppedIsNotMovedByWhatWasLeftOver() {
        for (double count : new double[]{1, -1, 2, 3}) {
            double[] carry = new double[2];
            MouseSim.scaledHand(count, 0, 0.5, carry);
            for (int i = 0; i < 5; i++) assertEquals(0, MouseSim.scaledHand(0, 0, 0.5, carry)[0], 0);
        }
    }

    @Test
    void aShareEndsByItselfAndOnlyItsOwnerCanEndItEarly() {
        Object other = new Object();
        MouseSim.handShare(this, 0.3);
        long now = System.nanoTime();
        assertEquals(0.3, MouseSim.handShareAt(now), 0);
        assertEquals(1, MouseSim.handShareAt(now + MouseSim.SHARE_NANOS + 1), 0, "nobody renewed it");
        MouseSim.handShareOff(other);
        assertEquals(0.3, MouseSim.handShareAt(now), 0, "not theirs to end");
        MouseSim.handShareOff(this);
        assertEquals(1, MouseSim.handShareAt(now), 0);

        MouseSim.handShare(other, 0);
        MouseSim.handShare(this, 0.5);
        MouseSim.handShareOff(other);
        assertEquals(0.5, MouseSim.handShareAt(System.nanoTime()), 0, "the latest caller's share counts");
    }

    @Test
    void aShareEndsTheMomentAnotherModuleTakesTheHands() {
        Object other = new Object();
        InputLock.take(this);
        MouseSim.handShare(this, 0);
        assertEquals(0, MouseSim.handShareAt(System.nanoTime()), 0);
        InputLock.take(other);
        try {
            assertEquals(1, MouseSim.handShareAt(System.nanoTime()), 0);
        } finally {
            InputLock.release(other);
        }
    }

    @Test
    void theHandCountsAgainstATurnOnlyWhereItChangesTheGap() {
        assertArrayEquals(new double[]{3, -2}, MouseSim.pendingHand(3, -2, false, false), 0);
        assertArrayEquals(new double[]{0, 0}, MouseSim.pendingHand(3, -2, true, false), 0);
        assertArrayEquals(new double[]{0, 0}, MouseSim.pendingHand(3, -2, false, true), 0);
    }

    @Test
    void aLookBackWithTheHandGoesWhereTheHandTakesItsView() {
        Object me = new Object();
        try {
            MouseSim.returnWithHand(170f, 80f, MouseSim.Profile.DEFAULT, me);
            assertTrue(MouseSim.returningFor(me));
            MouseSim.moveGoal(15, 20);
            assertArrayEquals(new float[]{185f, 90f}, MouseSim.goal(), 1e-4f); // no further up or down than the game goes
            MouseSim.returnTo(0f, 0f, MouseSim.Profile.DEFAULT, 0, me);
            assertFalse(MouseSim.carryReturn(5, 5), "a plain look back still ends with your own mouse");
        } finally {
            MouseSim.stop();
        }
    }

    @Test
    void aStoppedTurnResumesOnlyNearItsViewAndBriefly() {
        long t0 = 5_000_000_000L;
        assertTrue(MouseSim.canResume(t0, t0 + 179_000_000L, 10f, 20f, 29f, 20f));
        assertFalse(MouseSim.canResume(t0, t0 + 181_000_000L, 10f, 20f, 29f, 20f));
        assertFalse(MouseSim.canResume(t0, t0 + 10_000_000L, 10f, 20f, 31f, 20f));
        // yaw wraps: 350 to 9 is 19 degrees, not 341
        assertTrue(MouseSim.canResume(t0, t0 + 10_000_000L, 350f, 20f, 9f, 20f));
        assertFalse(MouseSim.canResume(0L, t0, 10f, 20f, 10f, 20f));
    }

    @Test
    void aTurnNobodyAsksForAnyMoreLetsTheMouseGo() {
        long tick = 50_000_000L;
        // a module that still wants its turn asks again every tick
        assertFalse(MouseSim.abandoned(tick, false, true, false));
        assertFalse(MouseSim.abandoned(2 * tick, true, true, false));
        // one that lost the hands to another module mid-turn doesn't: held, the mouse is dead until this ends it, and
        // whether the turn got there must make no difference
        assertTrue(MouseSim.abandoned(5 * tick, false, true, false), "held and still turning");
        assertTrue(MouseSim.abandoned(5 * tick, true, true, false), "held and landed");
        // one that only adds to the hand gets a little longer to finish, never for good
        assertFalse(MouseSim.abandoned(5 * tick, false, false, false));
        assertTrue(MouseSim.abandoned(11 * tick, false, false, false));
        // a look back is asked for once and ends by itself
        assertFalse(MouseSim.abandoned(60 * tick, false, false, true));
    }
}
