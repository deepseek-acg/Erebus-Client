package dev.erebus.client.bot;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure: how charged somebody's sword is, from the swings seen. */
class SwingsTest {
    /** A sword: 12.5 ticks from empty to full. */
    private static final double SWORD = 1.6;

    private final Swings swings = new Swings();

    /** Ticks {@code from} to {@code to} of one animation that started on {@code from}. */
    private void animation(int from, int to) {
        for (int t = from; t <= to; t++) swings.tick(t, true, t - from);
    }

    @Test
    void neverSeenIsFull() {
        swings.tick(1, false, Integer.MAX_VALUE);
        assertEquals(1, swings.charge(1, SWORD));
    }

    @Test
    void aSwingEmptiesIt() {
        animation(10, 10);
        assertEquals(0, swings.charge(10, SWORD));
    }

    @Test
    void halfwayAfterSixTicks() {
        animation(10, 16);
        assertEquals(0.48f, swings.charge(16, SWORD), 0.001f);
    }

    @Test
    void fullAfterThirteen() {
        animation(10, 16);
        for (int t = 17; t <= 23; t++) swings.tick(t, false, Integer.MAX_VALUE);
        assertEquals(1, swings.charge(23, SWORD));
    }

    @Test
    void aSecondSwingDuringTheFirstAnimationCounts() {
        animation(10, 14);
        animation(15, 15); // still swinging, but the count fell back
        assertEquals(0, swings.charge(15, SWORD));
    }
}
