package dev.erebus.client.module.combat.bow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.combat.bow.MotionTrack.Sample;
import org.junit.jupiter.api.Test;

class MotionTrackTest {
    private static Sample at(int tick, double x) {
        return new Sample(tick, x, 64, 0, true, 0f, false, false, 0);
    }

    @Test
    void everySecondTickIsFilledInEvenly() {
        MotionTrack m = new MotionTrack();
        m.arrive(at(0, 0));
        assertEquals(2, m.arrive(at(2, 0.4)));
        assertEquals(2, m.arrive(at(4, 0.8)));
        assertEquals(5, m.size());
        for (int back = 0; back < 5; back++) {
            assertEquals(4 - back, m.get(back).tick());
            assertEquals(0.2 * (4 - back), m.get(back).x(), 1e-12);
        }
    }

    @Test
    void staleOrRepeatedTickIsIgnored() {
        MotionTrack m = new MotionTrack();
        m.arrive(at(5, 1));
        assertEquals(0, m.arrive(at(5, 2)));
        assertEquals(0, m.arrive(at(3, 2)));
        assertEquals(1, m.size());
        assertEquals(1, m.get(0).x(), 1e-12);
    }

    @Test
    void longGapStartsAgain() {
        MotionTrack m = new MotionTrack();
        m.arrive(at(0, 0));
        m.arrive(at(1, 0.2));
        assertEquals(1, m.arrive(at(40, 9)));
        assertEquals(1, m.size());
        assertEquals(40, m.get(0).tick());
    }

    @Test
    void teleportStartsAgain() {
        // a 15-block pearl between two arrivals: filled in, it would read as 7.5 blocks a tick of velocity
        MotionTrack m = new MotionTrack();
        m.arrive(at(0, 0));
        m.arrive(at(2, 0.4));
        m.arrive(at(4, 0.8));
        assertEquals(1, m.arrive(at(6, 15.8)));
        assertEquals(1, m.size());
        assertEquals(1, m.arrivals());
        assertEquals(15.8, m.get(0).x(), 1e-12);
    }

    @Test
    void aShortPearlMarksTheRestartAsATeleport() {
        // 8 blocks in a 2-tick span: the glide the client shows is 2.7 blocks a tick, under the teleport speed, so
        // the fallback aim must learn of the restart from the track
        MotionTrack m = new MotionTrack();
        m.arrive(at(0, 0));
        m.arrive(at(2, 0.4));
        assertFalse(m.restartedByTeleport());
        m.arrive(at(4, 8.4));
        assertTrue(m.restartedByTeleport());
        assertTrue(BowAim.settling(m));
        m.arrive(at(6, 8.8));
        m.arrive(at(8, 9.2));
        assertFalse(BowAim.settling(m)); // enough samples again: the solve takes over
    }

    @Test
    void aLongGapIsNoTeleport() {
        MotionTrack m = new MotionTrack();
        m.arrive(at(0, 0));
        m.arrive(at(200, 30));
        assertFalse(m.restartedByTeleport());
    }

    @Test
    void teleportIsOverThreeBlocksATick() {
        assertTrue(MotionTrack.teleported(6.1, 2));
        assertFalse(MotionTrack.teleported(5.9, 2));
    }

    @Test
    void aHardKnockIsStillFilledIn() {
        // 2 blocks a tick is past any key push but within a knock's reach: it is motion, not a teleport
        MotionTrack m = new MotionTrack();
        m.arrive(at(0, 0));
        m.arrive(at(2, 0.4));
        assertEquals(2, m.arrive(at(4, 4.4)));
        assertEquals(5, m.size());
    }

    @Test
    void teleportKeepsTheUpdateInterval() {
        // the interval is the server's and the connection's, not the body's: a teleport does not unlearn it
        int[] real = {0, 3, 6, 9, 12, 15, 18};
        MotionTrack m = walk(real, real);
        m.arrive(at(21, 30));
        // one tick late on an interval of 3 snaps to 3; on the default 2 it would be kept as a real 4-tick gap
        assertEquals(3, m.arrive(at(25, 30.6)));
    }

    /** Feeds {@code (raw tick, true tick)} arrivals of a target moving 0.2 a tick in x. */
    private static MotionTrack walk(int[] raw, int[] real) {
        MotionTrack m = new MotionTrack();
        for (int i = 0; i < raw.length; i++) m.arrive(at(raw[i], 0.2 * real[i]));
        return m;
    }

    private static void assertEvenSteps(MotionTrack m) {
        for (int back = 0; back + 1 < m.size(); back++) {
            assertEquals(m.get(back + 1).tick() + 1, m.get(back).tick());
            assertEquals(0.2, m.get(back).x() - m.get(back + 1).x(), 1e-9);
        }
    }

    @Test
    void jitteredArrivalsSnapToTheInterval() {
        MotionTrack m = walk(new int[]{0, 2, 4, 7, 8, 10, 13, 14}, new int[]{0, 2, 4, 6, 8, 10, 12, 14});
        assertEvenSteps(m);
        assertEquals(15, m.size());
        assertEquals(14, m.get(0).tick());
        assertEquals(14, m.arrival(0).tick());
    }

    @Test
    void earlyArrivalSnapsForward() {
        MotionTrack m = walk(new int[]{0, 2, 3, 6}, new int[]{0, 2, 4, 6});
        assertEvenSteps(m);
        assertEquals(4, m.arrivals());
        for (int back = 0; back < 4; back++) assertEquals(6 - 2 * back, m.arrival(back).tick());
    }

    @Test
    void realLongGapIsKept() {
        MotionTrack m = new MotionTrack();
        m.arrive(at(0, 0));
        m.arrive(at(2, 0.4));
        assertEquals(7, m.arrive(at(9, 0.4)));
        assertEquals(9, m.get(0).tick());
        assertEquals(9, m.arrival(0).tick());
        assertEquals(2, m.arrival(1).tick());
    }

    @Test
    void intervalLearnsThree() {
        int[] real = {0, 3, 6, 9, 12, 15, 18, 21, 24, 27, 30};
        int[] raw = {0, 3, 6, 9, 13, 14, 18, 22, 23, 27, 31};
        MotionTrack m = walk(raw, real);
        // fewer than three gaps cannot tell an interval from jitter, so the first arrivals still snap to 2 (as the
        // old code's single gap of 3 did not); from the third gap on the interval is 3 and the arrivals are even
        for (int back = 0; back < m.arrivals() - 3; back++) {
            assertEquals(3, m.arrival(back).tick() - m.arrival(back + 1).tick());
        }
        assertEquals(30, m.arrival(0).tick());
    }

    @Test
    void arrivalsAreKeptApartAndClearedWithTheHistory() {
        MotionTrack m = new MotionTrack();
        assertEquals(0, m.arrivals());
        m.arrive(at(0, 0));
        m.arrive(at(2, 0.4));
        m.arrive(at(4, 0.8));
        assertEquals(3, m.arrivals());
        assertEquals(0.4, m.arrival(1).x(), 1e-12);
        assertEquals(0, m.arrival(2).tick());
        assertThrows(IndexOutOfBoundsException.class, () -> m.arrival(3));
        for (int t = 6; t <= 30; t += 2) m.arrive(at(t, 0.2 * t));
        assertEquals(8, m.arrivals());
        m.arrive(at(60, 0));
        assertEquals(1, m.arrivals());
        assertEquals(60, m.arrival(0).tick());
    }

    @Test
    void standingDoesNotTeachTheInterval() {
        // still samples every 4 ticks (BowAim's STILL_TICKS path), then a walk at 0.2 a tick from tick 28 on,
        // its positions arriving every second tick
        MotionTrack m = new MotionTrack();
        for (int t = 0; t <= 28; t += 4) m.arrive(at(t, 5));
        for (int t = 30; t <= 60; t += 2) {
            m.arrive(at(t, 5 + 0.2 * (t - 28)));
            assertEquals(2, m.arrival(0).tick() - m.arrival(1).tick(), "arrival at " + t);
        }
        assertEquals(60, m.get(0).tick());
        for (int back = 0; back < 32; back++) {
            assertEquals(m.get(back + 1).tick() + 1, m.get(back).tick());
            assertEquals(0.2, m.get(back).x() - m.get(back + 1).x(), 1e-9, "step to " + m.get(back).tick());
        }
    }

    @Test
    void coalescedPacketDoesNotStretchTheInterval() {
        // two packets landing in one client tick leave only the second: the raw gaps 4 (true 6 and 8 at tick 8, true
        // 12 and 14 at tick 14) come without the 0 that would pay them back; 17 is the true 16 arriving late
        int[] raw = {0, 2, 4, 8, 10, 14, 17, 18, 20, 22};
        int[] real = {0, 2, 4, 8, 10, 14, 16, 18, 20, 22};
        MotionTrack m = walk(raw, real);
        for (int back = 0; back < 5; back++) assertEquals(real[raw.length - 1 - back], m.arrival(back).tick());
        assertEquals(23, m.size());
        assertEvenSteps(m);
    }

    private static void assertInterval(int expected, int... gaps) {
        assertEquals(expected, MotionTrack.chooseInterval(gaps), java.util.Arrays.toString(gaps));
    }

    @Test
    void jitterOnAnIntervalOfTwoReadsAsTwo() {
        assertInterval(2, 1);
        assertInterval(2, 1, 3);
        assertInterval(2, 1, 3, 1);
        assertInterval(2, 3, 1, 3);
        assertInterval(2, 3, 1, 3, 1);
        assertInterval(2, 1, 3, 1, 3);
    }

    @Test
    void coalescedPacketsReadAsTwo() {
        assertInterval(2, 2, 2, 4, 2);
        assertInterval(2, 2, 4, 4, 2, 4);
    }

    @Test
    void mixedAndSteadyGapsReadAsTwo() {
        assertInterval(2, 3, 1, 3, 1, 2, 2);
        assertInterval(2, 2, 2, 2);
    }

    @Test
    void trueIntervalOfOneReadsAsOne() {
        assertInterval(1, 1, 1, 1);
        assertInterval(1, 1, 1, 1, 2);
    }

    @Test
    void trueIntervalOfThreeReadsAsThree() {
        assertInterval(3, 3, 3, 2, 4, 3);
        assertInterval(3, 3, 3, 3);
    }

    @Test
    void firstMovedGapOfOneDoesNotLockTheInterval() {
        // the rig: the first moved gap is 1 tick, then 3, 1, 3, 1 ...; the old estimate locked at 1 and kept the raw
        // gaps, the interval now comes from the raw gaps alone and every arrival from the second on snaps to 2
        MotionTrack m = new MotionTrack();
        m.arrive(at(0, 0));
        m.arrive(at(1, 0.2));
        int tick = 1;
        for (int i = 0; i < 24; i++) {
            tick += i % 2 == 0 ? 3 : 1;
            m.arrive(at(tick, 0.2 * tick));
            if (i >= 3) assertEquals(2, m.arrival(0).tick() - m.arrival(1).tick(), "arrival " + i);
        }
    }
}
