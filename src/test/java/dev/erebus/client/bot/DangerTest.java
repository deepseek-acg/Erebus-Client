package dev.erebus.client.bot;

import dev.erebus.client.module.combat.crystal.Threat;
import dev.erebus.client.module.combat.crystal.Threats;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Pure: the worse of a blast as they stand and one a moment later. */
class DangerTest {
    private static Threats of(float damage, float atMost) {
        return new Threats(new Threat(Threat.Kind.CRYSTAL, BlockPos.ZERO, Vec3.ZERO, damage), null, atMost);
    }

    @Test
    void theWorseOfTheTwoCounts() {
        assertEquals(17, new Danger(of(14, 14), of(17, 17)).worst().damage());
        assertEquals(14, new Danger(of(14, 14), of(9, 9)).worst().damage());
    }

    @Test
    void eitherCanBeMissing() {
        assertEquals(14, new Danger(of(14, 14), Threats.NONE).worst().damage());
        assertEquals(9, new Danger(Threats.NONE, of(9, 9)).worst().damage());
        assertNull(Danger.NONE.worst());
    }

    @Test
    void whatWasLeftUnratedCountsFromEither() {
        assertEquals(20, new Danger(of(14, 20), of(17, 17)).atMost());
    }
}
