package dev.erebus.client.module.combat;

import org.junit.jupiter.api.Test;

import static dev.erebus.client.module.combat.StunSlamMath.Call.FIRE;
import static dev.erebus.client.module.combat.StunSlamMath.Call.NO;
import static dev.erebus.client.module.combat.StunSlamMath.Call.WAIT;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When the stun slam's axe goes out, and when a shield faces you. */
class StunSlamMathTest {
    /** In the air with them in reach for the first {@code n} ticks (0 = this tick), the fall growing as given. */
    private static boolean[] okFor(int n, int length) {
        boolean[] ok = new boolean[length];
        for (int i = 0; i < n && i < length; i++) ok[i] = true;
        return ok;
    }

    private static double[] fall(double start, double step, int length) {
        double[] f = new double[length];
        for (int i = 0; i < length; i++) f[i] = start + step * i;
        return f;
    }

    @Test
    void earlyFiresAsSoonAsTheMaceFits() {
        assertEquals(FIRE, StunSlamMath.decide(okFor(6, 13), fall(3, 0.5, 13), 1, false, 2));
    }

    @Test
    void lateWaitsForTheLastTickThatLeavesRoomForTheMace() {
        // in the air and in reach on ticks 0 to 5: with the mace a tick after the axe, the axe's last chance is tick 4
        boolean[] ok = okFor(6, 13);
        assertEquals(WAIT, StunSlamMath.decide(ok, fall(3, 0.5, 13), 1, true, 2));
        // four ticks on, only ticks 0 and 1 are left: fire now
        assertEquals(FIRE, StunSlamMath.decide(okFor(2, 13), fall(5, 0.5, 13), 1, true, 2));
    }

    @Test
    void aLongerDelayNeedsMoreTimeInTheAir() {
        assertEquals(FIRE, StunSlamMath.decide(okFor(3, 13), fall(3, 0.5, 13), 2, true, 2));
        assertEquals(NO, StunSlamMath.decide(okFor(2, 13), fall(3, 0.5, 13), 2, false, 2));
    }

    @Test
    void aShortFallWaitsUntilTheMaceWouldSmash() {
        // 0.5 blocks fallen and 0.4 more a tick: the mace a tick on would have 0.9, not past 1.5; later ones would
        assertEquals(WAIT, StunSlamMath.decide(okFor(8, 13), fall(0.5, 0.4, 13), 1, false, 1.5));
        // and Min fall above the smash's own threshold is waited for too
        assertEquals(WAIT, StunSlamMath.decide(okFor(13, 13), fall(2, 0.4, 13), 1, false, 4));
    }

    @Test
    void theSameTickNeedsOnlyOneTickInReach() {
        // a fast dive: in reach for one tick only. Two ticks apart there is no slam; in the same tick there is
        assertEquals(NO, StunSlamMath.decide(okFor(1, 13), fall(40, 2.4, 13), 1, false, 2));
        assertEquals(FIRE, StunSlamMath.decide(okFor(1, 13), fall(40, 2.4, 13), 0, false, 2));
        // late with gap 0 still takes the last tick in reach
        assertEquals(WAIT, StunSlamMath.decide(okFor(3, 13), fall(10, 1, 13), 0, true, 2));
        assertEquals(FIRE, StunSlamMath.decide(okFor(1, 13), fall(12, 1, 13), 0, true, 2));
        // and the smash still needs its fall
        assertEquals(NO, StunSlamMath.decide(okFor(1, 13), fall(1, 0.2, 13), 0, false, 1.5));
    }

    @Test
    void noSlamWhenYouLandOrPassThemFirst() {
        assertEquals(NO, StunSlamMath.decide(okFor(1, 13), fall(3, 0.5, 13), 1, false, 2));
        assertEquals(NO, StunSlamMath.decide(okFor(0, 13), fall(3, 0.5, 13), 1, false, 2));
        // the fall never gets long enough before the ground
        assertEquals(NO, StunSlamMath.decide(okFor(3, 13), fall(0.2, 0.2, 13), 1, false, 1.5));
    }

    @Test
    void aShieldBlocksWithinNinetyDegreesOfWhereTheyLook() {
        // yaw 0 looks toward +z
        assertTrue(StunSlamMath.facing(0f, 0, 3, 90));
        assertTrue(StunSlamMath.facing(0f, 2.9, 3, 90)); // well to the side, still in front
        assertFalse(StunSlamMath.facing(0f, 3, -0.1, 90)); // just behind their shoulder
        assertFalse(StunSlamMath.facing(0f, 0, -3, 90));
        assertTrue(StunSlamMath.facing(90f, -3, 0, 90)); // yaw 90 looks toward -x
        assertTrue(StunSlamMath.facing(0f, 0, 0, 90)); // straight above them: the shield's edge, which still blocks
    }

    /** One tick in reach has no room for a mace a tick later: the slam goes out in one tick instead of being lost. */
    @Test
    void aGapThatDoesNotFitFallsBackToAShorterOne() {
        boolean[] ok = {true, false, false, false, false};
        double[] fall = {9, 10, 11, 12, 13};
        assertEquals(new StunSlamMath.Fit(StunSlamMath.Call.FIRE, 0), StunSlamMath.fit(ok, fall, 2, 0, false, 2));
        // but never below the shortest gap asked for
        assertEquals(StunSlamMath.Call.NO, StunSlamMath.fit(ok, fall, 2, 1, false, 2).call());
    }

    @Test
    void aGapThatFitsIsKept() {
        boolean[] ok = {true, true, true, false, false};
        double[] fall = {9, 10, 11, 12, 13};
        assertEquals(new StunSlamMath.Fit(StunSlamMath.Call.FIRE, 2), StunSlamMath.fit(ok, fall, 2, 0, false, 2));
        assertEquals(new StunSlamMath.Fit(StunSlamMath.Call.FIRE, 0), StunSlamMath.fit(ok, fall, 0, 0, false, 2));
    }

    @Test
    void theGapIsRolledEvenlyOverTheWholeRange() {
        int[] seen = new int[5];
        for (int i = 0; i < 300; i++) seen[StunSlamMath.rollGap(0, 2, i / 300.0)]++;
        assertArrayEquals(new int[]{100, 100, 100, 0, 0}, seen);
        assertEquals(0, StunSlamMath.rollGap(0, 0, 0.99));
        assertEquals(4, StunSlamMath.rollGap(1, 4, 1.0));
    }

    @Test
    void bothHitsGoInOneTickOnlyInPlainReach() {
        double[] fall = {5, 6, 7, 8, 9};
        boolean[] roomy = {true, true, true, true, false};
        // the axe's pick came from a spear: the mace after it in the same tick would be a 3 block hit from too far
        assertEquals(new StunSlamMath.Fit(StunSlamMath.Call.FIRE, 1),
                StunSlamMath.fit(roomy, fall, 0, 0, false, 2, false));
        assertEquals(new StunSlamMath.Fit(StunSlamMath.Call.FIRE, 0),
                StunSlamMath.fit(roomy, fall, 0, 0, false, 2, true));
        // a longer gap was never in question
        assertEquals(new StunSlamMath.Fit(StunSlamMath.Call.FIRE, 2),
                StunSlamMath.fit(roomy, fall, 2, 0, false, 2, false));
        // one tick in reach and no more: nothing but a same-tick slam fits, and that one isn't allowed
        boolean[] brief = {true, false, false, false, false};
        assertEquals(StunSlamMath.Call.NO, StunSlamMath.fit(brief, fall, 1, 0, false, 2, false).call());
        // in plain reach a tick from now: the same-tick slam waits for it
        boolean[] soon = {false, true, false, false, false};
        assertEquals(new StunSlamMath.Fit(StunSlamMath.Call.WAIT, 0),
                StunSlamMath.fit(soon, fall, 0, 0, false, 2, false));
    }
}
