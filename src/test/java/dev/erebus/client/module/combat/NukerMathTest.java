package dev.erebus.client.module.combat;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Shield Nuker's sense of a shield's wear, whose fall it is, and the shape of its bursts. */
class NukerMathTest {
    @Test
    void aShieldLosesOnePlusTheDamageOfAHitOfThreeOrMore() {
        assertEquals(0, NukerMath.shieldWear(2.9));
        assertEquals(4, NukerMath.shieldWear(3));
        assertEquals(51, NukerMath.shieldWear(50.7));
    }

    @Test
    void aFewSmashesBreakAShield() {
        assertEquals(7, NukerMath.hitsToBreak(336, 50)); // a smash from a fall of about 12 blocks
        assertEquals(1, NukerMath.hitsToBreak(40, 50));
        assertEquals(Integer.MAX_VALUE, NukerMath.hitsToBreak(336, 2));
    }

    @Test
    void modesShareTheFallWithTheStunSlam() {
        NukerMath.Mode always = NukerMath.Mode.ALWAYS, chance = NukerMath.Mode.CHANCE;
        NukerMath.Mode speed = NukerMath.Mode.FALL_SPEED;
        assertTrue(NukerMath.takes(always, false, true, 50, 20, false));
        assertTrue(NukerMath.takes(chance, true, true, 50, 20, false));
        assertFalse(NukerMath.takes(chance, false, true, 50, 20, false), "a missed roll is the stun slam's");
        assertTrue(NukerMath.takes(chance, false, false, 50, 20, false), "with no stun slam to hand, it takes it");
        assertTrue(NukerMath.takes(speed, false, true, 15, 20, false));
        assertFalse(NukerMath.takes(speed, false, true, 25, 20, false), "too fast: the stun slam's");
        assertTrue(NukerMath.takes(speed, false, true, 25, 20, true), "already nuking: it keeps going");
        assertTrue(NukerMath.takes(speed, false, false, 25, 20, false));
    }

    @Test
    void modeNamesMatchTheSetting() {
        assertEquals(NukerMath.Mode.ALWAYS, NukerMath.Mode.of("Always"));
        assertEquals(NukerMath.Mode.CHANCE, NukerMath.Mode.of("Chance"));
        assertEquals(NukerMath.Mode.FALL_SPEED, NukerMath.Mode.of("Fall speed"));
    }

    @Test
    void burstsClickForAFewTicksThenPause() {
        // rolls always at the bottom of each range: bursts of 2 ticks of 1 click, pauses of 1 tick
        NukerMath.Bursts low = new NukerMath.Bursts(new int[]{2, 3}, new int[]{1, 2}, new int[]{1, 2});
        assertEquals(List.of(1, 1, 0, 1, 1, 0, 1, 1, 0), run(low, 0.0, 9));
        // at the top: bursts of 3 ticks of 2 clicks, pauses of 2 ticks
        NukerMath.Bursts high = new NukerMath.Bursts(new int[]{2, 3}, new int[]{1, 2}, new int[]{1, 2});
        assertEquals(List.of(2, 2, 2, 0, 0, 2, 2, 2, 0, 0), run(high, 0.999, 10));
    }

    @Test
    void noPauseMeansClicksEveryTick() {
        NukerMath.Bursts b = new NukerMath.Bursts(new int[]{2, 2}, new int[]{0, 0}, new int[]{1, 1});
        assertEquals(List.of(1, 1, 1, 1, 1, 1), run(b, 0.5, 6));
    }

    @Test
    void fallSpeedIsJudgedWhereTheFallMeetsThem() {
        assertEquals(0.5, NukerMath.speedAt(-0.5, 0), 1e-9, "already there: the speed now");
        assertEquals(0.5, NukerMath.speedAt(-0.5, -3), 1e-9);
        // from a standstill, about 7 blocks down the fall passes a block a tick: 20 blocks a second
        assertTrue(NukerMath.speedAt(0, 7) > 0.95 && NukerMath.speedAt(0, 7) < 1.1);
        assertTrue(NukerMath.speedAt(0, 2) < NukerMath.speedAt(0, 12), "faster the further it goes");
    }

    @Test
    void aFallTooShortForMinFallIsLeftToTheOthers() {
        // Min fall 5: nothing would be clicked in a fall that is only 3 blocks long when their head comes into reach
        assertFalse(NukerMath.farEnough(0, 3, 5));
        assertTrue(NukerMath.farEnough(0, 6, 5));
        assertTrue(NukerMath.farEnough(2, 4, 5), "what you have fallen already counts");
        assertTrue(NukerMath.farEnough(6, -1, 5), "in reach already, far enough fallen");
        assertFalse(NukerMath.farEnough(5, -1, 5), "a click needs more than Min fall, not just that");
        assertFalse(NukerMath.farEnough(1.5, 0, 0), "and never less than a smash");
    }

    private static List<Integer> run(NukerMath.Bursts b, double u, int ticks) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < ticks; i++) out.add(b.next(() -> u));
        return out;
    }
}
