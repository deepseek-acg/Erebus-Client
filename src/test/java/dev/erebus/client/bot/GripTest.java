package dev.erebus.client.bot;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: which keys the Feet hold, and what they give back when. */
class GripTest {
    private static final List<String> NONE = List.of();

    private final Grip<String> grip = new Grip<>();

    /** The Feet walk forward and left. */
    private void walk() {
        for (String key : List.of("W", "A")) {
            grip.hold(key, () -> assertEquals(NONE, grip.set(10, key, true, false)));
        }
    }

    @Test
    void ourOwnKeysStayOurs() {
        walk();
        assertTrue(grip.ourTurn(10));
        assertEquals(List.of("W", "A"), grip.letGo());
    }

    @Test
    void theKeysAreGivenBackOnce() {
        walk();
        grip.letGo();
        assertEquals(NONE, grip.letGo());
    }

    @Test
    void aTakenKeyIsForgottenAndTheOthersAreGivenBack() {
        walk();
        assertEquals(List.of("A"), grip.set(10, "W", false, false));
        assertFalse(grip.ourTurn(10));
        assertEquals(NONE, grip.letGo());
    }

    @Test
    void pressingAKeyWeHoldTakesItToo() {
        walk();
        assertEquals(List.of("W"), grip.set(10, "A", true, false));
        assertFalse(grip.ourTurn(10));
    }

    @Test
    void aKeyWeDoNotHoldTakesTheTurnAsWell() {
        walk();
        assertEquals(List.of("W", "A"), grip.set(10, "jump", true, false));
        assertFalse(grip.ourTurn(10));
    }

    /** Told once by who sets the key, and once more when the key really changes. */
    @Test
    void beingToldTwiceOfOnePressIsTheSameAsOnce() {
        walk();
        assertEquals(List.of("A"), grip.set(10, "W", false, false));
        for (String key : List.of("A")) grip.mine(() -> assertEquals(NONE, grip.set(10, key, false, false)));
        assertEquals(NONE, grip.set(10, "W", false, false));
        assertFalse(grip.ourTurn(15));
        assertTrue(grip.ourTurn(16));
    }

    @Test
    void aRestingFingerKeepsUsOffUntilSixTicksAfterItIsGone() {
        for (int tick = 10; tick <= 40; tick++) {
            grip.finger(tick, true, false);
            assertFalse(grip.ourTurn(tick), "tick " + tick);
        }
        for (int tick = 41; tick <= 45; tick++) {
            grip.finger(tick, false, false);
            assertFalse(grip.ourTurn(tick), "tick " + tick);
        }
        grip.finger(46, false, false);
        assertTrue(grip.ourTurn(46));
    }

    @Test
    void aFingerWhileAScreenIsOpenIsNotWalking() {
        grip.finger(10, true, true);
        assertTrue(grip.ourTurn(10));
    }

    @Test
    void givingBackIsNotSomebodyElse() {
        walk();
        for (String key : grip.letGo()) grip.mine(() -> assertEquals(NONE, grip.set(10, key, false, false)));
        assertTrue(grip.ourTurn(10));
    }

    @Test
    void aPressAfterOursIsSomebodyElseAgain() {
        assertThrows(IllegalStateException.class, () -> grip.mine(() -> {
            throw new IllegalStateException();
        }));
        grip.set(10, "W", true, false);
        assertFalse(grip.ourTurn(10));
    }

    @Test
    void aScreenLettingGoOfEverythingIsNobody() {
        walk();
        assertEquals(NONE, grip.set(10, "W", false, true));
        assertEquals(NONE, grip.set(10, "A", false, true));
        assertTrue(grip.ourTurn(10));
        assertEquals(List.of("W", "A"), grip.letGo()); // the toggle of a sprint still has to go back
    }

    @Test
    void theGameLettingGoOfEverythingIsNobodyEvenWithoutAScreen() {
        walk();
        grip.gameSets(true);
        assertEquals(NONE, grip.set(10, "W", false, false));
        grip.gameSets(false);
        assertTrue(grip.ourTurn(10));
        assertEquals(List.of("A"), grip.set(10, "W", false, false)); // the same from anybody else
        assertFalse(grip.ourTurn(10));
    }

    @Test
    void theGameFindingAFingerOnAKeyIsThePlayer() {
        walk();
        grip.gameSets(true);
        assertEquals(List.of("A"), grip.set(10, "W", true, false));
        assertFalse(grip.ourTurn(15));
        assertTrue(grip.ourTurn(16));
    }
}
