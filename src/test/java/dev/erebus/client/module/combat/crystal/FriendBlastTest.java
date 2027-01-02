package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: which blasts Protect friends turns down. */
class FriendBlastTest {
    @Test
    void aScratchIsFine() {
        assertFalse(FriendBlast.tooMuch(3f, 20f, 4f));
        assertFalse(FriendBlast.tooMuch(4f, 20f, 4f));
    }

    @Test
    void moreThanTheLimitIsNot() {
        assertTrue(FriendBlast.tooMuch(4.5f, 20f, 4f));
        assertTrue(FriendBlast.tooMuch(0.5f, 20f, 0f));
    }

    @Test
    void aWeakFriendIsSparedBelowTheLimitToo() {
        assertTrue(FriendBlast.tooMuch(3f, 4f, 4f));
        assertTrue(FriendBlast.tooMuch(3f, 5f, 4f)); // the margin: their health is as old as your ping
        assertFalse(FriendBlast.tooMuch(3f, 6f, 4f));
    }

    @Test
    void aBlastThatDoesNothingIsAlwaysFine() {
        assertFalse(FriendBlast.tooMuch(0f, 1f, 0f));
    }

    @Test
    void aPushIntoTheVoidIsNot() {
        assertTrue(FriendBlast.tooMuch(Float.POSITIVE_INFINITY, 40f, 36f));
        assertTrue(FriendBlast.tooMuch(Float.NaN, 40f, 36f));
    }
}
