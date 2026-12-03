package dev.erebus.client.module.combat.crystal;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

/** Pure: LivingEntity.knockback and Player.causeExtraKnockback. */
class KnockbackPriorTest {
    // the attacker stands 3 blocks north (−z) of the target and looks south (yaw 0 → look (0, 0, 1)): away == look
    static final Vec3 FEET = new Vec3(0, 64, 0);

    static KnockbackPrior.Hit hit(boolean sprint) {
        return new KnockbackPrior.Hit(0, -3, 0f, sprint, 0);
    }

    @Test
    void freshNonSprint() {
        Vec3 v = KnockbackPrior.velocity(FEET, Vec3.ZERO, true, hit(false), 0, true, true);
        assertEquals(0.4, v.y, 1e-9);
        assertEquals(0.4, v.z, 1e-9);
        assertEquals(0, v.x, 1e-9);
    }

    @Test
    void freshSprint() {
        Vec3 v = KnockbackPrior.velocity(FEET, Vec3.ZERO, true, hit(true), 0, true, true);
        assertEquals(0.4, v.y, 1e-9);
        assertEquals(0.7, v.z, 1e-9); // 0.2 away + 0.5 look
    }

    @Test
    void netheriteNonSprintLiftsLess() {
        Vec3 v = KnockbackPrior.velocity(FEET, Vec3.ZERO, true, hit(false), 0.4, true, true);
        assertEquals(0.24, v.y, 1e-9);
    }

    @Test
    void netheriteSprintStillLiftsFully() {
        // NEW FACT (design §2.3): the second knockback call lifts to min(0.4, 0.12 + 0.3) = 0.4
        Vec3 v = KnockbackPrior.velocity(FEET, Vec3.ZERO, true, hit(true), 0.4, true, true);
        assertEquals(0.4, v.y, 1e-9);
    }

    @Test
    void inWindowPlainHitDoesNothing() {
        Vec3 v0 = new Vec3(0.1, 0, 0.2);
        assertSame(v0, KnockbackPrior.velocity(FEET, v0, true, hit(false), 0, false, false));
        // extra applies but there is no extra knockback for a plain hit
        assertSame(v0, KnockbackPrior.velocity(FEET, v0, true, hit(false), 0, false, true));
    }

    @Test
    void inWindowSprintServerVelocity() {
        // what the server computes; it only moves a mob (see whoGetsLifted): a player's client never receives it
        Vec3 v = KnockbackPrior.velocity(FEET, Vec3.ZERO, true, hit(true), 0, false, true);
        assertEquals(0.4, v.y, 1e-9);
        assertEquals(0.5, v.z, 1e-9);
    }

    @Test
    void whoGetsLifted() {
        // fresh, unblocked: both calls, player or mob
        assertEquals(new KnockbackPrior.Applies(true, true), KnockbackPrior.applies(true, true, false, false));
        assertEquals(new KnockbackPrior.Applies(true, true), KnockbackPrior.applies(false, true, false, false));
        // inside the window: a player isn't lifted even when the hit beats lastHurt (no motion packet to it)
        assertEquals(KnockbackPrior.Applies.NONE, KnockbackPrior.applies(true, false, true, false));
        // a mob, simulated on the server, gets the extra knockback
        assertEquals(new KnockbackPrior.Applies(false, true), KnockbackPrior.applies(false, false, true, false));
        assertEquals(KnockbackPrior.Applies.NONE, KnockbackPrior.applies(false, false, false, false));
        // a raised shield taking the hit: nothing for a player; a mob keeps the server-side hurt knockback only
        assertEquals(KnockbackPrior.Applies.NONE, KnockbackPrior.applies(true, true, false, true));
        assertEquals(new KnockbackPrior.Applies(true, false), KnockbackPrior.applies(false, true, false, true));
        assertEquals(KnockbackPrior.Applies.NONE, KnockbackPrior.applies(false, false, true, true));
        assertFalse(KnockbackPrior.Applies.NONE.any());
    }

    @Test
    void airborneGetsNoLift() {
        Vec3 v = KnockbackPrior.velocity(FEET, new Vec3(0, -0.2, 0), false, hit(true), 0, true, true);
        assertEquals(-0.2, v.y, 1e-9);
    }

    @Test
    void fullResistanceDoesNothing() {
        assertSame(Vec3.ZERO, KnockbackPrior.velocity(FEET, Vec3.ZERO, true, hit(true), 1, true, true));
    }
}
