package dev.erebus.arena.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class WalkKeysTest {
    @Test
    void facingThemWalksForward() {
        assertArrayEquals(new int[]{1, 0}, WalkKeys.towards(0, 5, 0f));
    }

    @Test
    void facingAwayWalksBackward() {
        assertArrayEquals(new int[]{-1, 0}, WalkKeys.towards(0, 5, 180f));
    }

    @Test
    void facingEastToGoSouthWalksRight() {
        assertArrayEquals(new int[]{0, -1}, WalkKeys.towards(0, 5, -90f));
    }

    @Test
    void onTopOfThemWalksNowhere() {
        assertArrayEquals(new int[]{0, 0}, WalkKeys.towards(0, 0, 0f));
    }
}
