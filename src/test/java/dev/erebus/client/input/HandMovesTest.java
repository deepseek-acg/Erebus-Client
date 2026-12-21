package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: a flick is judged from the player's own hand, however much of it the camera was allowed to follow. */
class HandMovesTest {
    private static final long MS = 1_000_000L;
    private static final long WINDOW = 150;
    private static final double YIELD = 15;

    private final HandMoves moves = new HandMoves();
    private long now = 5_000 * MS;
    private double camera;

    /** {@code degrees} of yaw over 100 ms, of which the camera takes {@code share}, plus the module's own turn. */
    private void flick(double degrees, double share, double turnPerFrame) {
        for (int i = 0; i < 10; i++) {
            now += 10 * MS;
            moves.note(now, degrees / 10, 0, (float) camera, 0);
            camera += degrees / 10 * share + turnPerFrame;
        }
    }

    @Test
    void aFlickOffTheSpotTripsAtEveryShare() {
        for (double share : new double[]{0, 0.3, 0.95, 1}) {
            for (double flick : new double[]{20, -20}) {
                HandMovesTest t = new HandMovesTest();
                t.flick(flick, share, 0);
                assertTrue(t.moves.leaves(YIELD, t.now, WINDOW, 0, 0), "share " + share + ", flick " + flick);
                // the camera was left a little short of the spot: at no share it still is, on either side of it
                assertTrue(t.moves.leaves(YIELD, t.now, WINDOW, 0.4f, 0), "share " + share + ", flick " + flick);
            }
        }
    }

    @Test
    void aSmallMoveOrOneThatComesBackDoesNot() {
        flick(10, 0, 0);
        assertFalse(moves.leaves(YIELD, now, WINDOW, 0, 0));
        flick(20, 0, 0);
        flick(-20, 0, 0);
        assertFalse(moves.leaves(YIELD, now, 250, 0, 0));
    }

    @Test
    void helpingTheTurnAlongIsNoFlickEvenWhenTheCameraIsThereAlready() {
        // 30 degrees to go, the module makes the whole turn, and the hand moves the same way
        flick(30, 0, 3);
        assertEquals(30, camera, 1e-9);
        assertFalse(moves.leaves(YIELD, now, WINDOW, 30, 0));
    }

    @Test
    void goingWellPastTheSpotIsAFlickAwayFromIt() {
        flick(40, 0, 1);
        assertTrue(moves.leaves(YIELD, now, WINDOW, 10, 0));
        assertFalse(moves.leaves(YIELD, now, WINDOW, 30, 0));
    }

    @Test
    void sidewaysOfAFarSpotIsAway() {
        flick(20, 0, 0);
        assertTrue(moves.leaves(YIELD, now, WINDOW, 0, 80));
        assertFalse(moves.leaves(YIELD, now, WINDOW, 80, 0));
        assertFalse(moves.leaves(YIELD, now, WINDOW, -280, 0)); // the same view, yaw wrapped
    }

    @Test
    void onlyTheLastMomentsCount() {
        flick(20, 0, 0);
        assertArrayEquals(new double[]{20, 0}, moves.net(now, WINDOW), 1e-9);
        assertArrayEquals(new float[]{20, 0}, moves.view(now, WINDOW), 1e-4f);
        assertFalse(moves.leaves(YIELD, now + 200 * MS, WINDOW, 0, 0));
        assertNull(moves.view(now + 200 * MS, WINDOW));
    }

    @Test
    void theHandsViewStopsAtStraightUpAndDown() {
        moves.note(now, 0, 40, 0, 80);
        assertArrayEquals(new float[]{0, 90}, moves.view(now, WINDOW), 0);
    }
}
