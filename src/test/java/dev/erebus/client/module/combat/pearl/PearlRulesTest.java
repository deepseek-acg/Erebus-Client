package dev.erebus.client.module.combat.pearl;

import dev.erebus.client.module.combat.pearl.PearlRules.Drop;
import dev.erebus.client.module.combat.pearl.PearlRules.Kit;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: which kit it is, what a landing is worth, and the fall between the landing and the smash. */
class PearlRulesTest {
    /** Someone standing right below the landing, always in reach. */
    private static final PearlRules.Them NEAR = (x, y, z, tick) -> 1;

    private static Drop drop(double above, double wanted, PearlRules.Them them) {
        return PearlRules.drop(0, above, 0, 0, 0, 0, 1.62, wanted, 2.9, them);
    }

    @Test
    void theHotbarTellsTheKit() {
        assertEquals(Kit.CHASE, PearlRules.kit(false, false, true));
        assertEquals(Kit.MACE, PearlRules.kit(false, true, false));
        assertEquals(Kit.CHASE, PearlRules.kit(false, true, true)); // crystals with a spare mace
        assertEquals(Kit.MACE, PearlRules.kit(true, true, true)); // unless the mace is what they are holding
        assertEquals(Kit.CHASE, PearlRules.kit(false, false, false));
    }

    @Test
    void theSpreadSamplesKeepTheThrowsRealScatter() {
        double sum = 0, a = 0, b = 0, varA = 0;
        for (double[] s : PearlRules.SPREAD) {
            sum += s[2];
            a += s[0] * s[2];
            b += s[1] * s[2];
            varA += s[0] * s[0] * s[2];
        }
        assertEquals(1, sum, 1e-9);
        assertEquals(0, a, 1e-9);
        assertEquals(0, b, 1e-9);
        assertEquals(1 / 6.0, varA, 1e-9); // the game's triangle: the difference of two rolls, each of 0..1
    }

    @Test
    void theHeadIsHighEnoughForASmash() {
        // measured in the game: .078 .157 .312 .542 .847 1.223 1.671 2.188 blocks of fall in the first eight ticks
        Drop d = drop(1.9, 2.5, NEAR);
        assertNotNull(d);
        assertEquals(7, d.ticks());
        assertEquals(1.671, d.fall(), 0.001);
        assertEquals(false, d.crit()); // the server has you on the ground already
    }

    @Test
    void aCriticalSmashIsTakenBeforeALaterPlainOne() {
        Drop d = drop(2.4, 2.5, NEAR); // the eighth tick has more fall, and no crit
        assertEquals(7, d.ticks());
        assertTrue(d.crit());
    }

    @Test
    void theServerIsATickAheadOfYourFall() {
        // measured: a landing 2.21 blocks up smashed after 1.671 of fall, with the server's ground flag already on
        assertEquals(false, drop(2.21, 2.5, NEAR).crit());
        assertTrue(drop(2.28, 2.5, NEAR).crit());
    }

    @Test
    void theFeetAreNot() {
        assertNull(drop(1.2, 2, NEAR));
    }

    @Test
    void itWaitsForTheFallAskedForAndNoLonger() {
        Drop d = drop(8, 3, NEAR);
        assertTrue(d.fall() >= 3 && d.fall() < 3.8, "fell " + d.fall());
    }

    @Test
    void itTakesTheLastTickInReachWhenTheFallAskedForNeverComes() {
        // out of reach from the eighth tick on
        Drop d = drop(20, 6, (x, y, z, tick) -> tick < 8 ? 2 : 4);
        assertEquals(7, d.ticks());
    }

    @Test
    void noSmashOnSomeoneOutOfReach() {
        assertNull(drop(6, 2, (x, y, z, tick) -> 5));
    }

    @Test
    void theHitWaitsOnlyWhileALaterTickIsBetter() {
        assertTrue(PearlRules.hitNow(2.6, 2.5, true)); // enough
        assertTrue(PearlRules.hitNow(1.6, 2.5, false)); // the last chance
        assertEquals(false, PearlRules.hitNow(1.6, 2.5, true)); // the next tick is in reach too, and further down
        assertEquals(false, PearlRules.hitNow(1.5, 1.0, false)); // the game needs more than 1.5
    }

    @Test
    void aFasterPearlWinsUntilItLandsTooFarAway() {
        double near = PearlRules.chaseCost(12, 1.5, 0), far = PearlRules.chaseCost(9, 6, 0);
        assertTrue(near < far);
        assertTrue(PearlRules.chaseCost(10, 1.5, 0) < PearlRules.chaseCost(14, 0.5, 0)); // near enough is near enough
        assertTrue(PearlRules.chaseCost(20, 1.5, 0) < PearlRules.chaseCost(10, 1.5, 9)); // beside them, behind a wall
    }

    @Test
    void aSmashBeatsAnyMissAndMoreFallIsWorthAFewTicks() {
        Drop low = new Drop(7, 1.67, true), high = new Drop(9, 2.77, true);
        assertTrue(PearlRules.smashCost(30, low, 0, 0, 0) < PearlRules.smashCost(10, null, 0, 0, 0));
        assertTrue(PearlRules.smashCost(12, high, 0, 0, 0) < PearlRules.smashCost(10, low, 0, 0, 0));
        // a slow lob isn't
        assertTrue(PearlRules.smashCost(60, high, 0, 0, 0) > PearlRules.smashCost(10, low, 0, 0, 0));
    }

    @Test
    void noThrowIsCheaperThanItsBound() {
        // 12 blocks to go at 1.4 a tick, landing right by them at best
        double bound = PearlRules.chaseBound(3, 12, 1.4);
        for (int t = 3; t < 30; t++) {
            double away = Math.max(0, 12 - (t - 3) * 1.4);
            assertTrue(bound <= PearlRules.chaseCost(t, away, 0) + 1e-9, "tick " + t);
        }
    }
}
