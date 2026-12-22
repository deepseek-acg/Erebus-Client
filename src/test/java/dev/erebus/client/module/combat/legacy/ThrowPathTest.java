package dev.erebus.client.module.combat.legacy;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: whether a rod, snowball or egg thrown along the view hits, and when. */
class ThrowPathTest {
    private static final Vec3 EYE = new Vec3(0, 1.62, 0);

    /** A player standing (or walking) {@code z} blocks ahead: yaw 0 looks along +z. */
    private static AABB player(double x, double z) {
        return new AABB(x - 0.3, 0, z - 0.3, x + 0.3, 1.8, z + 0.3);
    }

    @Test
    void aRodReachesSomeoneFiveBlocksAheadInAFewTicks() {
        int tick = ThrowPath.hitTick(true, EYE, 0, 0, Vec3.ZERO, t -> player(0, 5), 20);
        assertTrue(tick >= 4 && tick <= 6, "tick " + tick);
    }

    @Test
    void aSnowballIsFaster() {
        int rod = ThrowPath.hitTick(true, EYE, 0, 0, Vec3.ZERO, t -> player(0, 7), 20);
        int ball = ThrowPath.hitTick(false, EYE, 0, 0, Vec3.ZERO, t -> player(0, 7), 20);
        assertTrue(ball > 0 && ball < rod, ball + " " + rod);
    }

    @Test
    void lookingPastThemOrTooFarMisses() {
        assertEquals(-1, ThrowPath.hitTick(true, EYE, 30, 0, Vec3.ZERO, t -> player(0, 5), 20));
        assertEquals(-1, ThrowPath.hitTick(true, EYE, 0, -60, Vec3.ZERO, t -> player(0, 5), 20));
        assertEquals(-1, ThrowPath.hitTick(true, EYE, 0, 0, Vec3.ZERO, t -> player(0, 40), 20));
    }

    @Test
    void countsTheirMovementAndYours() {
        // strafing at sprint speed they are a block and a half aside when it gets there
        assertEquals(-1, ThrowPath.hitTick(true, EYE, 0, 0, Vec3.ZERO, t -> player(0.28 * t, 6), 20));
        // a snowball carries your own movement: strafing along with them still hits
        assertTrue(ThrowPath.hitTick(false, EYE, 0, 0, new Vec3(0.28, 0, 0), t -> player(0.28 * t, 6), 20) > 0);
    }
}
