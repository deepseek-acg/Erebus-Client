package dev.erebus.client.module.combat.pearl;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: how far there is to walk from where a pearl lands, walls and all. */
class WalkFieldTest {
    /** A floor below y 0, and blocks put on it. */
    private static final class Yard implements WalkField.Blocks {
        final Set<String> put = new HashSet<>(), dug = new HashSet<>();

        Yard wall(int x, int fromZ, int toZ, int tall) {
            for (int z = fromZ; z <= toZ; z++) for (int y = 0; y < tall; y++) put.add(x + " " + y + " " + z);
            return this;
        }

        @Override
        public boolean solid(int x, int y, int z) {
            String at = x + " " + y + " " + z;
            return !dug.contains(at) && (y < 0 || put.contains(at));
        }
    }

    @Test
    void openGroundIsAStraightWalk() {
        WalkField f = WalkField.around(0, 0, 0, 8, new Yard());
        assertEquals(0, f.at(0, 0, 0), 1e-9);
        assertEquals(5, f.at(5, 0, 0), 1e-9);
        assertEquals(3 * Math.sqrt(2), f.at(3, 0, 3), 1e-9);
    }

    @Test
    void aWallHasToBeWalkedAround() {
        WalkField f = WalkField.around(0, 0, 0, 10, new Yard().wall(1, -4, 4, 3));
        assertTrue(f.at(2, 0, 0) > 9, "only " + f.at(2, 0, 0));
        assertEquals(2, f.at(-2, 0, 0), 1e-9);
    }

    @Test
    void aStepIsClimbedAndATallerOneIsNot() {
        assertEquals(3, WalkField.around(0, 1, 0, 8, new Yard().wall(0, 0, 0, 1)).at(3, 0, 0), 1e-9);
        assertEquals(Double.POSITIVE_INFINITY, WalkField.around(0, 2, 0, 8, new Yard().wall(0, 0, 0, 2)).at(3, 0, 0));
    }

    @Test
    void aHoleIsDroppedInto() {
        Yard y = new Yard();
        y.dug.add("0 -1 0");
        y.dug.add("0 -2 0");
        assertEquals(4, WalkField.around(0, -2, 0, 8, y).at(4, 0, 0), 1e-9);
    }

    @Test
    void aSealedRoomCantBeWalkedInto() {
        Yard y = new Yard().wall(2, -2, 2, 3).wall(-2, -2, 2, 3);
        for (int x = -2; x <= 2; x++) y.wall(x, 2, 2, 3).wall(x, -2, -2, 3);
        assertEquals(Double.POSITIVE_INFINITY, WalkField.around(0, 0, 0, 8, y).at(5, 0, 0));
    }

    @Test
    void someoneInTheAirIsWalkedToWhereTheyComeDown() {
        assertEquals(3, WalkField.around(0, 2, 0, 8, new Yard()).at(3, 0, 0), 1e-9);
    }
}
