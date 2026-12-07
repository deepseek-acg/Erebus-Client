package dev.erebus.client.module.combat.dtap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TapHoldTest {
    @Test
    void queuedSwitchKeepsTheRecordUntilTheNextTick() {
        TapHold hold = new TapHold();
        hold.queueSwitch(1, 8);
        // the game has not applied the key yet: this is the state the old same-tick check broke on
        assertEquals(TapHold.State.SWITCHING, hold.state());
        assertEquals(1, hold.original());
        assertEquals(8, hold.slot());
        assertTrue(hold.shouldHoldLock());
        hold.landed();
        assertEquals(TapHold.State.HELD, hold.state());
    }

    @Test
    void aLostLockDuringTheSwitchKeepsTheSlot() {
        TapHold hold = new TapHold();
        hold.queueSwitch(1, 8);
        hold.lost(); // another module takes the hands before the queued key is confirmed
        assertEquals(TapHold.State.PENDING, hold.state());
        assertEquals(1, hold.original());
        assertEquals(8, hold.slot());
        assertFalse(hold.shouldHoldLock());
    }

    @Test
    void aLostLockKeepsTheSlotForLater() {
        TapHold hold = new TapHold();
        hold.queueSwitch(1, 8);
        hold.landed();
        hold.lost();
        assertEquals(TapHold.State.PENDING, hold.state());
        assertEquals(1, hold.original());
        assertEquals(8, hold.slot());
        assertFalse(hold.shouldHoldLock());
        hold.clear();
        assertEquals(TapHold.State.NONE, hold.state());
        assertEquals(-1, hold.original());
        assertEquals(-1, hold.slot());
    }

    @Test
    void releaseMovesToThePutBackState() {
        TapHold hold = new TapHold();
        hold.queueSwitch(1, 8);
        hold.release(); // the totem popped before the switch landed
        assertEquals(TapHold.State.RELEASING, hold.state());
        assertTrue(hold.shouldHoldLock());
        hold.clear();
        assertEquals(TapHold.State.NONE, hold.state());
    }

    @Test
    void lostHandsDuringReleaseWaitToo() {
        TapHold hold = new TapHold();
        hold.queueSwitch(1, 8);
        hold.landed();
        hold.release();
        hold.lost();
        assertEquals(TapHold.State.PENDING, hold.state());
        assertFalse(hold.shouldHoldLock());
        assertFalse(hold.calmOver(false, 0)); // a pending restore does not count as a hold
    }

    @Test
    void calmOnlyCountsDuringAConfirmedHold() {
        TapHold hold = new TapHold();
        hold.queueSwitch(1, 8);
        assertFalse(hold.calmOver(false, 0)); // a queued switch is not a hold yet
        hold.landed();
        assertFalse(hold.calmOver(false, 2));
        assertTrue(hold.calmOver(false, 2)); // the second calm tick is the wait's end
        hold.release();
        assertFalse(hold.calmOver(false, 0)); // releasing does not count
    }

    @Test
    void aZeroWaitReleasesOnTheFirstCalmTick() {
        TapHold hold = new TapHold();
        hold.queueSwitch(1, 8);
        hold.landed();
        assertTrue(hold.calmOver(false, 0));
    }

    @Test
    void aThreatResetsTheCalmCount() {
        TapHold hold = new TapHold();
        hold.queueSwitch(1, 8);
        hold.landed();
        assertFalse(hold.calmOver(false, 3));
        assertFalse(hold.calmOver(true, 3));
        assertFalse(hold.calmOver(false, 3));
        assertFalse(hold.calmOver(false, 3));
        assertTrue(hold.calmOver(false, 3));
    }

    @Test
    void landedOnlyConfirmsASwitch() {
        TapHold hold = new TapHold();
        hold.landed();
        assertEquals(TapHold.State.NONE, hold.state());
        hold.queueSwitch(0, 8);
        hold.landed();
        hold.landed();
        assertEquals(TapHold.State.HELD, hold.state());
        hold.lost();
        hold.landed(); // no going back to a hold from pending
        assertEquals(TapHold.State.PENDING, hold.state());
    }
}
