package dev.erebus.client.module.combat.crystal;

import net.minecraft.world.phys.Vec3;

/**
 * The velocity a melee hit gives its target on the server: {@code LivingEntity.knockback} from the hurt
 * (MC LivingEntity.java:1228-1240, 1603-1616), then {@code Player.causeExtraKnockback} (MC Player.java:982, 1106-1124).
 * The target is still on the ground on the server for both calls, so a sprint hit gets a second lift.
 */
public final class KnockbackPrior {
    /** The hurt knockback strength ({@code knockback(0.4F, ...)}, MC LivingEntity.java:1240). */
    static final double HURT_STRENGTH = 0.4;

    private KnockbackPrior() {
    }

    /**
     * The attacker's side of a hit, captured at AttackMixin HEAD (before {@code attack} resets the charge and sprint).
     *
     * @param attackerYaw    {@code player.yRotO}: the yaw the server holds, sent with the previous tick's movement
     * @param sprintCharged  sprinting and {@code getAttackStrengthScale(0.5f) > 0.9}
     * @param knockbackLevel the Knockback enchantment level of the main hand
     */
    public record Hit(double attackerX, double attackerZ, float attackerYaw, boolean sprintCharged, int knockbackLevel) {
    }

    /**
     * The target's velocity right after the hit.
     *
     * @param fresh        the hit lands outside the hurt window: hurt knockback 0.4 away from the attacker
     * @param extraApplies the extra knockback runs (a fresh hit, or one inside the window that still beat lastHurt):
     *                     strength {@code level/2 + (sprintCharged ? 0.5 : 0)} along {@code attackerYaw}
     * @param kbRes        knockback resistance, 0..1; both terms are scaled by {@code 1 − kbRes}
     * @return per call, horizontal {@code v/2 + dir·d} and vertical {@code onGround ? min(0.4, vy/2 + d) : vy}, in that
     * order; {@code v0} unchanged when neither applies
     */
    public static Vec3 velocity(Vec3 targetFeet, Vec3 v0, boolean onGround, Hit hit, double kbRes, boolean fresh,
                                boolean extraApplies) {
        double r = 1.0 - Math.max(0.0, Math.min(1.0, kbRes));
        Vec3 v = v0;
        if (fresh) {
            double ax = targetFeet.x - hit.attackerX(), az = targetFeet.z - hit.attackerZ();
            if (ax * ax + az * az < 1.0E-5) { // vanilla picks a random tiny direction here; any one will do
                ax = 0.0;
                az = 1.0;
            }
            v = knock(v, HURT_STRENGTH * r, ax, az, onGround);
        }
        if (extraApplies) {
            double e = hit.knockbackLevel() / 2.0 + (hit.sprintCharged() ? 0.5 : 0.0);
            if (e > 0) {
                double yaw = Math.toRadians(hit.attackerYaw());
                v = knock(v, e * r, -Math.sin(yaw), Math.cos(yaw), onGround);
            }
        }
        return v;
    }

    /** One {@code knockback} call pushing along (dx, dz); it does nothing at strength 0 or less. */
    private static Vec3 knock(Vec3 v, double d, double dx, double dz, boolean onGround) {
        if (d <= 0) return v;
        double len = Math.sqrt(dx * dx + dz * dz);
        double nx = dx / len * d, nz = dz / len * d;
        return new Vec3(v.x / 2.0 + nx, onGround ? Math.min(0.4, v.y / 2.0 + d) : v.y, v.z / 2.0 + nz);
    }
}
