package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: a flick is remembered while the last crystal is finished, ends that soon, and is followed by a short rest. */
class MouseYieldTest {
    @Test
    void nothingIsPendingWithoutAFlick() {
        MouseYield y = new MouseYield();
        assertFalse(y.pending());
        assertFalse(y.rests(0));
    }

    @Test
    void theRestRunsFromTheFlickHoweverLongTheCrystalTook() {
        MouseYield y = new MouseYield();
        y.flick(100);
        assertTrue(y.rests(101));
        assertTrue(y.rests(100 + MouseYield.PAUSE), "asked for the first time only now: the spot was let go of late");
        assertFalse(y.rests(101 + MouseYield.PAUSE), "a late release adds no rest of its own");
    }

    @Test
    void aCrystalTheCrosshairLeftIsGivenUpOnTheSecondTick() {
        MouseYield y = new MouseYield();
        y.flick(100);
        assertFalse(y.givesUp(false), "one tick for a crosshair that is still crossing it");
        assertTrue(y.givesUp(false));
    }

    @Test
    void aCrystalUnderTheCrosshairIsNotGivenUp() {
        MouseYield y = new MouseYield();
        y.flick(100);
        for (int i = 0; i < 5; i++) assertFalse(y.givesUp(true));
        assertFalse(y.givesUp(false));
        assertTrue(y.givesUp(false));
    }

    @Test
    void withoutAFlickNoCrystalIsGivenUp() {
        MouseYield y = new MouseYield();
        for (int i = 0; i < 5; i++) assertFalse(y.givesUp(false));
    }

    @Test
    void everyFlickStartsItsOwnCount() {
        MouseYield y = new MouseYield();
        y.flick(100);
        y.givesUp(false);
        y.flick(200);
        assertFalse(y.givesUp(false));
    }

    @Test
    void theNextSpotIsTurnedToAgain() {
        MouseYield y = new MouseYield();
        y.flick(100);
        y.newSpot();
        assertFalse(y.pending());
    }

    @Test
    void aWeaponHitEndsItAtOnce() {
        MouseYield y = new MouseYield();
        y.flick(100);
        y.clear();
        assertFalse(y.pending());
        assertFalse(y.rests(101));
    }
}
