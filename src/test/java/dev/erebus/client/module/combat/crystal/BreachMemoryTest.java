package dev.erebus.client.module.combat.crystal;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: how many crystals may go on an opponent's cover. */
class BreachMemoryTest {
    private final BreachMemory m = new BreachMemory();

    private static BlockPos base(int x) {
        return new BlockPos(x, 60, 0);
    }

    @Test
    void twoToABaseThenARest() {
        assertTrue(m.allows(base(0), 0));
        m.note(base(0), 0);
        assertTrue(m.allows(base(0), 5));
        m.note(base(0), 10);
        assertFalse(m.allows(base(0), 20));
        assertTrue(m.allows(base(1), 20));
        assertTrue(m.allows(base(0), 10 + BreachMemory.MEMORY + 1));
    }

    @Test
    void stopsWhereCoverNeverComesDown() {
        for (int i = 0; i < BreachMemory.MAX_FAILS; i++) {
            assertTrue(m.allows(base(i), i * 20));
            m.note(base(i), i * 20);
            m.note(base(i), i * 20 + 10);
        }
        int last = (BreachMemory.MAX_FAILS - 1) * 20 + 10;
        assertFalse(m.allows(base(9), last + 1));
        assertTrue(m.allows(base(9), last + BreachMemory.PAUSE));
    }

    @Test
    void anOpeningThatWorkedCounts() {
        for (int i = 0; i < 6; i++) {
            m.note(base(i), i * 20);
            m.note(base(i), i * 20 + 10);
            m.worked(base(i));
        }
        assertTrue(m.allows(base(9), 200));
    }

    @Test
    void crystalsElsewhereSayNothingAboutCover() {
        for (int i = 0; i < BreachMemory.MAX_FAILS; i++) {
            m.note(base(i), i * 20);
            m.note(base(i), i * 20 + 10);
            m.worked(base(50));
        }
        assertFalse(m.allows(base(9), BreachMemory.MAX_FAILS * 20));
    }
}
