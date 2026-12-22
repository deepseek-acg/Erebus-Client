package dev.erebus.client.module.combat.clicker;

import dev.erebus.client.module.combat.clicker.ClickerMath.Action;
import dev.erebus.client.module.combat.clicker.ClickerMath.Aim;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: closing speed, ticks to reach, key actions, the click floor, and whether a click is due. */
class ClickerMathTest {
    private static final double INF = Double.POSITIVE_INFINITY;

    @Test
    void closingIsTheRelativeVelocityAlongTheLineToThem() {
        // 3 blocks straight ahead on +Z, running at us on -Z at 0.3 a tick
        assertEquals(0.3, ClickerMath.closing(0, 0, 3, 0, 0, -0.3), 1e-9);
        // the same run, but we are running at them too: the speeds add
        assertEquals(0.5, ClickerMath.closing(0, 0, 3, 0, 0, -0.5), 1e-9);
        // across the line rather than along it: the gap does not change
        assertEquals(0, ClickerMath.closing(3, 0, 0, 0, 0, -0.3), 1e-9);
        // 3 ahead and 3 up: only their share of the line closes (0.3 * 3 / sqrt(18))
        assertEquals(0.3 * 3 / Math.sqrt(18), ClickerMath.closing(0, 3, 3, 0, 0, -0.3), 1e-9);
        // 2 units away on the x axis (no height): 0.2 of it a tick
        assertEquals(0.2, ClickerMath.closing(2, 0, 0, -0.2, 0, 0), 1e-9);
    }

    @Test
    void closingOnlyCountsMovementTowardsThem() {
        assertEquals(-0.3, ClickerMath.closing(0, 0, 3, 0, 0, 0.3), 1e-9);  // backing away
        assertEquals(0, ClickerMath.closing(0, 0, 3, 0.4, 0, 0), 1e-9);     // strafing: the gap is the same
        assertEquals(0, ClickerMath.closing(0, 0, 0, 1, 0, 0), 1e-9);       // no direction to close along
        // a 45° approach: only the 0.2 along +Z closes the line to them, the sideways 0.2 does not
        assertEquals(0.2, ClickerMath.closing(0, 0, 2, -0.2, 0, -0.2), 1e-9);
    }

    @Test
    void ticksToCloseCountsDownOnlyWhileClosing() {
        assertEquals(5, ClickerMath.ticksToClose(1, 0.2), 1e-9);
        assertEquals(0, ClickerMath.ticksToClose(0, 0.2), 1e-9);          // already inside reach
        assertEquals(0, ClickerMath.ticksToClose(-0.4, 0.2), 1e-9);       // well inside reach
        assertEquals(INF, ClickerMath.ticksToClose(1, 0));                // standing still
        assertEquals(INF, ClickerMath.ticksToClose(1, -0.2));             // walking away
        assertEquals(INF, ClickerMath.ticksToClose(1, Double.NaN));       // no reading: never worth waiting for
        assertEquals(20, ClickerMath.ticksToClose(1, 0.05), 1e-9);        // a slow walk still gets there
    }

    @Test
    void theClickFloorFollowsTheFastestSetSpeed() {
        // 20 CPS: 50 ms between clicks
        assertEquals(1_050_000_000L, ClickerMath.earliest(1_000_000_000L, 1_020_000_000L, 20));
        // 8 CPS: 125 ms, so a flicker back on target has to wait it out
        assertEquals(1_125_000_000L, ClickerMath.earliest(1_000_000_000L, 1_020_000_000L, 8));
        // already past the floor: now is fine
        assertEquals(1_200_000_000L, ClickerMath.earliest(1_000_000_000L, 1_200_000_000L, 8));
        // nothing clicked yet: no floor
        assertEquals(1_200_000_000L, ClickerMath.earliest(0, 1_200_000_000L, 8));
        // a hand-edited config can't produce a zero or negative speed
        assertTrue(ClickerMath.earliest(1_000_000_000L, 1_001_000_000L, 0) > 1_001_000_000L);
    }

    @Test
    void clicksAnywhereExceptOnABlockInReach() {
        assertEquals(Action.CLICK, ClickerMath.action(Aim.NOTHING, false, false)); // air, or a block past reach
        assertEquals(Action.CLICK, ClickerMath.action(Aim.ENTITY, false, false));
        assertEquals(Action.PAUSE, ClickerMath.action(Aim.BLOCK, false, false));   // the held key breaks it
    }

    @Test
    void clearsAPostMissLockoutBeforeAnythingElse() {
        assertEquals(Action.LIFT, ClickerMath.action(Aim.NOTHING, true, false)); // clear it for the next click
        assertEquals(Action.LIFT, ClickerMath.action(Aim.NOTHING, true, true));  // also while a click is held
        assertEquals(Action.LIFT, ClickerMath.action(Aim.ENTITY, true, true));
        // a block: clear it once, then break. A break the game still has going gets nowhere while the lockout is on
        // (a menu opened mid-break left it on until the key was let go of)
        assertEquals(Action.LIFT, ClickerMath.action(Aim.BLOCK, true, false));
    }

    @Test
    void aClickHeldForSomeoneArrivingIsNotSpentOnAir() {
        assertEquals(Action.HOLD, ClickerMath.action(Aim.NOTHING, false, true));
        assertEquals(Action.CLICK, ClickerMath.action(Aim.ENTITY, false, true)); // they arrived: out it goes
        assertEquals(Action.PAUSE, ClickerMath.action(Aim.BLOCK, false, true));  // a block is still the held key's
    }

    /**
     * Plays an approach tick by tick with the game's own rules (a swing at air locks attacks for 10 ticks, a key let
     * go of clears that) for every moment the rhythm can be in: the hit goes out on the first tick in reach.
     */
    @Test
    void theFirstTickInReachIsHitWhateverTheRhythmWasDoing() {
        long tick = 50_000_000L;
        int entry = 30;
        int armedFor = 6; // the default Look ahead, 300 ms
        for (int cps = 1; cps <= 20; cps++) {
            long gap = 1_000_000_000L / cps;
            for (int phase = 0; phase < 20; phase++) {
                int missTime = 0;
                long due = 1 + phase * tick / 2;
                long lastClick = 0;
                int hit = -1;
                for (int t = 0; t <= entry + 2 && hit < 0; t++) {
                    long now = 1 + t * tick;
                    Aim aim = t >= entry ? Aim.ENTITY : Aim.NOTHING;
                    boolean armed = t >= entry - armedFor;
                    Action action = ClickerMath.action(aim, missTime > 0, armed);
                    if (action == Action.LIFT) missTime = 0;
                    boolean loaded = armed && aim == Aim.ENTITY;
                    if (action == Action.CLICK
                            && ClickerMath.dueNow(loaded, due, now, ClickerMath.earliest(lastClick, now, cps))) {
                        if (aim == Aim.ENTITY) hit = t;
                        else missTime = 10;
                        lastClick = now;
                        due = now + gap;
                    }
                    if (missTime > 0) missTime--;
                }
                assertEquals(entry, hit, cps + " CPS, phase " + phase);
            }
        }
    }

    @Test
    void aLoadedClickGoesOutTheMomentTheyAreInReach() {
        long now = 1_000_000_000L;
        // held for someone who is still closing: the rhythm and the speed do not hold it back, even if they arrive early
        assertTrue(ClickerMath.dueNow(true, 1_400_000_000L, now, 1_300_000_000L));
        assertTrue(ClickerMath.dueNow(true, 0, now, 1_300_000_000L));
    }

    @Test
    void rhythmClicksWaitForTheirTimeAndTheFloor() {
        long now = 1_000_000_000L;
        // the first click of a hold: as soon as the floor allows
        assertTrue(ClickerMath.dueNow(false, 0, now, 900_000_000L));
        assertFalse(ClickerMath.dueNow(false, 0, now, 1_050_000_000L));
        // on the rhythm: not before its time, and not before the floor
        assertFalse(ClickerMath.dueNow(false, 1_100_000_000L, now, 900_000_000L));
        assertTrue(ClickerMath.dueNow(false, 1_100_000_000L, 1_100_000_000L, 900_000_000L));
        assertTrue(ClickerMath.dueNow(false, 950_000_000L, now, 990_000_000L));
        assertFalse(ClickerMath.dueNow(false, 950_000_000L, now, 1_050_000_000L));
    }

    @Test
    void aClickHeldBackIsNotMadeUpForLater() {
        long now = 1_000_000_000L;
        assertEquals(now, ClickerMath.heldBack(800_000_000L, now)); // overdue: due now, no backlog
        assertEquals(1_040_000_000L, ClickerMath.heldBack(1_040_000_000L, now)); // still to come: as it was
        assertEquals(0, ClickerMath.heldBack(0, now)); // no rhythm yet: still none
    }
}
