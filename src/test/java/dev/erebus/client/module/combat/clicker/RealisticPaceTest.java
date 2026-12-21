package dev.erebus.client.module.combat.clicker;

import dev.erebus.client.module.combat.clicker.RealisticPace.Config;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.random.RandomGenerator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: Realistic mode's clock, from the first period through its end, the gap after it, and a fresh hold. */
class RealisticPaceTest {
    /** 4 s before drift, 0.8 CPS/s up to 4 CPS; slow or fast periods every 2 s, 1.5 s long, up to 25%, 35% fast. */
    private static final Config CFG = new Config(4, 0.8, 4, 2, 1.5, 0.25, 0.35);

    @Test
    void theFirstPeriodStartsOneFrequencyIntoTheHold() {
        RealisticPace pace = new RealisticPace();
        // rollKind 0.9 = slow; sizes 0.5: factor -0.1875, length 1.5 s, gap 2 s
        RandomGenerator rolls = rolls(0.9, 0.5, 0.5, 0.5);
        assertEquals(10, pace.target(at(1.0), 10, 12, CFG, rolls), 1e-9); // hold begins: no period yet
        assertEquals(10, pace.target(at(2.9), 10, 12, CFG, rolls), 1e-9); // 1.9 s in: still none
        assertEquals(8.125, pace.target(at(3.0), 10, 12, CFG, rolls), 1e-9); // slow period starts 2 s in
        assertEquals(8.125, pace.target(at(4.4), 10, 12, CFG, rolls), 1e-9); // and lasts 1.5 s
        assertEquals(10, pace.target(at(4.5), 10, 12, CFG, rolls), 1e-9); // ended: back to the target
        assertEquals(10, pace.target(at(6.4), 10, 12, CFG, rolls), 1e-9); // 2 s gap: still none
        assertTrue(pace.target(at(6.5), 10, 12, CFG, rolls) < 10); // next period starts after the gap
    }

    @Test
    void aFastPeriodStopsAtTheHighEnd() {
        RealisticPace pace = new RealisticPace();
        Config fast = new Config(4, 0.8, 4, 1, 1, 0.75, 1); // always fast, up to 75%
        RandomGenerator rolls = rolls(0, 1, 0.5, 0.5); // full size
        assertEquals(10, pace.target(at(1.0), 10, 12, fast, rolls), 1e-9);
        assertEquals(12, pace.target(at(2.0), 10, 12, fast, rolls), 1e-9); // 17.5 capped at the high end
    }

    @Test
    void aFreshHoldAfterResetHasNoPeriodOrFatigue() {
        RealisticPace pace = new RealisticPace();
        RandomGenerator rolls = rolls(0.9, 0.5, 0.5, 0.5);
        pace.target(at(1.0), 10, 12, CFG, rolls);
        assertEquals(8.125, pace.target(at(3.0), 10, 12, CFG, rolls), 1e-9); // a slow period is running
        assertEquals(0, pace.fatigueCps(at(3.0), CFG), 1e-9); // 2 s held: under Drift after
        pace.reset();
        assertEquals(0, pace.fatigueCps(at(20.0), CFG), 1e-9); // no hold
        assertEquals(10, pace.target(at(20.0), 10, 12, CFG, rolls), 1e-9); // new hold: no old period
        assertEquals(10, pace.target(at(21.9), 10, 12, CFG, rolls), 1e-9); // first period waits 2 s again
        assertEquals(8.125, pace.target(at(22.0), 10, 12, CFG, rolls), 1e-9);
    }

    @Test
    void fatigueGrowsAfterTheDriftDelayAndStopsAtTheCap() {
        RealisticPace pace = new RealisticPace();
        RandomGenerator rolls = rolls(0.9, 0.5, 0.5, 0.5);
        pace.target(at(1.0), 10, 12, CFG, rolls); // hold begins at 1 s
        assertEquals(0, pace.fatigueCps(at(4.9), CFG), 1e-9); // 3.9 s held: still under 4 s
        assertEquals(0, pace.fatigueCps(at(5.0), CFG), 1e-9); // 4 s: the drop starts from zero
        assertEquals(0.8, pace.fatigueCps(at(6.0), CFG), 1e-9);
        assertEquals(1.6, pace.fatigueCps(at(7.0), CFG), 1e-9);
        assertEquals(4, pace.fatigueCps(at(20.0), CFG), 1e-9); // capped
    }

    @Test
    void noFatigueBeforeAnyHold() {
        RealisticPace pace = new RealisticPace();
        assertEquals(0, pace.fatigueCps(at(100.0), CFG), 1e-9);
    }

    private static long at(double seconds) {
        return (long) (seconds * 1e9);
    }

    /** A dice source that hands out the given values in order, then repeats the last one. */
    private static RandomGenerator rolls(double... values) {
        return new Random(0) {
            private int index;

            @Override
            public double nextDouble() {
                return values[Math.min(index++, values.length - 1)];
            }
        };
    }
}
