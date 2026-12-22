package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerActsTest {
    @Test
    void aWatchReportsEachActOnce() {
        PlayerActs.Watch watch = new PlayerActs.Watch();
        PlayerActs.noteSlot(3);
        watch.reset(); // what was done before a go started doesn't end it
        assertFalse(watch.picked());
        watch.poll();
        assertFalse(watch.picked());
        PlayerActs.noteSlot(4);
        PlayerActs.noteAttack();
        watch.poll();
        assertTrue(watch.picked());
        assertTrue(watch.attacked());
        watch.poll();
        assertFalse(watch.picked());
        assertFalse(watch.attacked());
    }

    @Test
    void twoWatchesDoNotTakeActsFromEachOther() {
        PlayerActs.Watch one = new PlayerActs.Watch(), two = new PlayerActs.Watch();
        one.reset();
        two.reset();
        PlayerActs.noteSlot(1);
        one.poll();
        two.poll();
        assertTrue(one.picked());
        assertTrue(two.picked());
    }
}
