package dev.erebus.client.module.combat.crystal;

import net.minecraft.world.Difficulty;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the vanilla damage formula and its reductions. */
class BlastMathTest {
    @Test
    void rawAtOneBlockOnHard() {
        float f = BlastMath.difficulty(BlastMath.raw(1, 1, 6), Difficulty.HARD);
        assertEquals(112.19, f, 0.05);
        // full netherite (20 armour, 12 toughness), Protection IV ×4
        assertEquals(33.9, BlastMath.enchant(BlastMath.armor(f, 20, 12), 16), 0.1);
        // EPF capped at 20 (Blast Protection pieces)
        assertEquals(18.8, BlastMath.enchant(BlastMath.armor(f, 20, 12), 20), 0.1);
        assertEquals(BlastMath.enchant(100, 20), BlastMath.enchant(100, 28), 1e-6);
    }

    @Test
    void radiusEdges() {
        assertEquals(1f, BlastMath.raw(0, 0, 6), 1e-6);
        assertEquals(1f, BlastMath.raw(12, 0, 6), 1e-6);
        assertEquals(1f, BlastMath.raw(11.9, 0, 6), 1e-6);
        assertEquals(0f, BlastMath.raw(12.01, 1, 6), 1e-6);
        assertEquals(85f, BlastMath.raw(0, 1, 6), 1e-4);
    }

    @Test
    void fallsOffWithDistance() {
        float last = Float.MAX_VALUE;
        for (int d = 1; d <= 12; d++) {
            float f = BlastMath.raw(d, 1, 6);
            assertTrue(f < last);
            last = f;
        }
    }

    @Test
    void difficultyScaling() {
        assertEquals(0f, BlastMath.difficulty(10, Difficulty.PEACEFUL));
        assertEquals(6f, BlastMath.difficulty(10, Difficulty.EASY));
        assertEquals(1f, BlastMath.difficulty(1, Difficulty.EASY));
        assertEquals(10f, BlastMath.difficulty(10, Difficulty.NORMAL));
        assertEquals(15f, BlastMath.difficulty(10, Difficulty.HARD));
        assertEquals(10f, BlastMath.difficulty(10, null));
    }

    @Test
    void resistance() {
        assertEquals(8f, BlastMath.resistance(10, 0), 1e-5);
        assertEquals(0f, BlastMath.resistance(10, 4), 1e-6);
        assertEquals(10f, BlastMath.resistance(10, -1), 1e-6);
    }

    @Test
    void armorFloorIsAFifth() {
        // a huge hit still keeps a fifth of the armour
        assertEquals(1000 * (1 - 4 / 25f), BlastMath.armor(1000, 20, 0), 1e-2);
        assertEquals(10f, BlastMath.armor(10, 0, 0), 1e-6);
    }
}
