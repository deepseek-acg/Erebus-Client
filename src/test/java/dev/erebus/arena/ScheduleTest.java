package dev.erebus.arena;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScheduleTest {
    @Test
    void everyFourMatchesCoverEachClientAndSideOnce() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 4; i++) {
            var s = Schedule.slot(i, 7);
            seen.add(s.aOnFirst() + "," + s.aWest());
        }
        assertEquals(4, seen.size());
    }

    @Test
    void theSameSeedGivesTheSameStart() {
        assertEquals(Schedule.slot(9, 7), Schedule.slot(9, 7));
    }

    @Test
    void startsMoveByAtMostTwoBlocks() {
        for (int i = 0; i < 500; i++) {
            var s = Schedule.slot(i, 7);
            assertTrue(Math.abs(s.offsetX()) <= 2 && Math.abs(s.offsetZ()) <= 2);
        }
    }

    @Test
    void anotherSeedGivesAnotherStart() {
        assertTrue(Schedule.slot(9, 7).offsetX() != Schedule.slot(9, 8).offsetX());
    }

    @Test
    void startsAreSpreadOverTheWholeRange() {
        int near = 0, left = 0;
        for (int match = 0; match < 200; match++) {
            Schedule.Slot slot = Schedule.slot(match, 1);
            if (slot.offsetX() > 0) near++;
            if (slot.offsetZ() > 0) left++;
        }
        assertTrue(near > 70 && near < 130, near + " of 200 start nearer");
        assertTrue(left > 70 && left < 130, left + " of 200 are moved to one side");
    }

    @Test
    void anotherSeedIsNotTheSameRunMovedAlong() {
        Set<Double> one = new HashSet<>();
        for (int match = 0; match < 200; match++) one.add(Schedule.slot(match, 1).offsetX());
        for (int match = 0; match < 200; match++) assertFalse(one.contains(Schedule.slot(match, 2).offsetX()));
    }
}
