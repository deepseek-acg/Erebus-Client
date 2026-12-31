package dev.erebus.arena;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
}
