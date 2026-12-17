package dev.erebus.client.module.combat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * Pure: the key a click's settle wait is rolled under. The charge and the glowstone in front of the anchor click any face
 * of the block (a null face); 0.9.23 threw there, so every sequence stopped after placing the anchor.
 */
class AnchorAimKeyTest {
    @Test
    void anyFaceClickHasAKey() {
        BlockPos pos = new BlockPos(3, -60, 7);
        assertDoesNotThrow(() -> AnchorSequence.aimKey(pos, null, 2));
    }

    @Test
    void facesAndAnyFaceGetTheirOwnRolls() {
        BlockPos pos = new BlockPos(3, -60, 7);
        long any = AnchorSequence.aimKey(pos, null, 2);
        for (Direction d : Direction.values()) {
            assertNotEquals(any, AnchorSequence.aimKey(pos, d, 2), d.toString());
        }
        assertNotEquals(AnchorSequence.aimKey(pos, null, 2), AnchorSequence.aimKey(pos, null, 3), "a new stage rolls again");
    }
}
