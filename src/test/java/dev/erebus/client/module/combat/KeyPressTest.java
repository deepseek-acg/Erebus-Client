package dev.erebus.client.module.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure: a tap and a hold of Safe Anchor's key, told apart by how long the key was seen down. */
class KeyPressTest {
    private static final long MS = 1_000_000L;
    private static final long HOLD = 200 * MS;

    /** Frames every {@code frameMs} up to {@code untilMs}, with the key down until {@code upMs}. */
    private static KeyPress run(int frameMs, int upMs, int untilMs) {
        KeyPress p = new KeyPress();
        p.press(0);
        // the keyboard is read once a frame, after the frame before it was drawn
        for (int t = frameMs; t <= untilMs; t += frameMs) p.frame(t * MS, upMs > t - frameMs, HOLD);
        return p;
    }

    @Test
    void neverPressedIsATap() {
        KeyPress p = new KeyPress();
        assertEquals(KeyPress.Kind.TAP, p.kind());
        p.press(0);
        p.none();
        p.frame(10 * MS, true, 0);
        assertEquals(KeyPress.Kind.TAP, p.kind());
    }

    @Test
    void aHoldIsDecidedSoonAfterItsTime() {
        assertEquals(KeyPress.Kind.UNDECIDED, run(16, 10_000, 200).kind());
        assertEquals(KeyPress.Kind.HOLD, run(16, 10_000, 240).kind());
    }

    @Test
    void aShortPressIsATapAndStaysOne() {
        KeyPress p = run(16, 90, 120);
        assertEquals(KeyPress.Kind.TAP, p.kind());
        for (int t = 130; t < 1000; t += 16) p.frame(t * MS, true, HOLD);
        assertEquals(KeyPress.Kind.TAP, p.kind());
    }

    @Test
    void theKeyComingUpBetweenFramesIsATapAtOnce() {
        KeyPress p = new KeyPress();
        p.press(0);
        p.tick(true);
        assertEquals(KeyPress.Kind.UNDECIDED, p.kind());
        p.tick(false);
        assertEquals(KeyPress.Kind.TAP, p.kind());
    }

    /** One frame of 600 ms: the key reads as down in it, though a 60 ms tap was let go long before. */
    @Test
    void aLagSpikeDoesNotTurnATapIntoAHold() {
        KeyPress p = new KeyPress();
        p.press(0);
        p.frame(600 * MS, true, HOLD);
        assertEquals(KeyPress.Kind.UNDECIDED, p.kind());
        p.frame(616 * MS, false, HOLD);
        assertEquals(KeyPress.Kind.TAP, p.kind());
    }

    /** The same after a few normal frames: only what was seen before the spike counts. */
    @Test
    void aLagSpikeLaterInThePressDoesNotEither() {
        KeyPress p = new KeyPress();
        p.press(0);
        for (int t = 16; t <= 48; t += 16) p.frame(t * MS, true, HOLD);
        p.frame(900 * MS, true, HOLD);
        assertEquals(KeyPress.Kind.UNDECIDED, p.kind());
        p.frame(916 * MS, false, HOLD);
        assertEquals(KeyPress.Kind.TAP, p.kind());
    }

    @Test
    void aHoldStaysAHoldWhenTheKeyComesUp() {
        KeyPress p = run(16, 10_000, 400);
        p.tick(false);
        p.frame(420 * MS, false, HOLD);
        assertEquals(KeyPress.Kind.HOLD, p.kind());
    }
}
