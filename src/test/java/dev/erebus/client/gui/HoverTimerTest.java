package dev.erebus.client.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When a tooltip is due: after a rest on one thing, however that thing's key was made. */
class HoverTimerTest {
    @Test
    void keyBuiltAnewEachFrameIsStillTheSameThing() {
        HoverTimer timer = new HoverTimer();
        boolean due = false;
        for (long now = 1000; now <= 1500; now += 10) {
            due = timer.hover(new String("dossier-slot-3"), now);
            timer.endFrame();
        }
        assertTrue(due);
    }

    @Test
    void waitsForTheWholeRest() {
        HoverTimer timer = new HoverTimer();
        assertFalse(timer.hover("a", 1000));
        assertFalse(timer.hover("a", 1449));
        assertTrue(timer.hover("a", 1450));
    }

    @Test
    void anotherThingStartsOver() {
        HoverTimer timer = new HoverTimer();
        timer.hover("roster-team-Red", 1000);
        assertFalse(timer.hover("roster-team-Blue", 2000));
        assertTrue(timer.hover("roster-team-Blue", 2450));
    }

    @Test
    void aFrameOffItStartsOver() {
        HoverTimer timer = new HoverTimer();
        timer.hover("a", 1000);
        timer.endFrame();
        timer.endFrame();
        assertFalse(timer.hover("a", 2000));
    }
}
