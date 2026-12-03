package dev.erebus.client.module.combat.crystal;

import net.minecraft.world.phys.Vec3;

/**
 * The velocity a melee hit gives its target on the server: {@code LivingEntity.knockback} from the hurt
 * (MC LivingEntity.java:1229-1245, 1603-1616), then {@code Player.causeExtraKnockback} (MC Player.java:982, 1106-1124).
 * The target is still on the ground on the server for both calls, so a sprint hit gets a second lift.
 *
 * <p>Which of those calls actually move the body depends on who simulates it ({@link #applies}): a player's flight is run
 * by the player's own client, which only gets the motion when the hit marked it hurt; a mob is simulated on the server,
 * which uses whatever velocity the calls left.
 */
public final class KnockbackPrior {
    /** The hurt knockback strength ({@code knockback(0.4F, ...)}, MC LivingEntity.java:1241). */
    static final double HURT_STRENGTH = 0.4;

    private KnockbackPrior() {
    }

    /**
     * The attacker's side of a hit, captured at AttackMixin HEAD (before {@code attack} resets the charge and sprint).
     *
     * @param attackerYaw    the yaw the server holds: {@code LocalPlayer.yRotLast}, the yaw of the last movement packet
     *                       (MC client/player/LocalPlayer.java:125, :290). Not {@code yRotO}, which follows every
     *                       mouse delta (MC Entity.java:479-487)
     * @param sprintCharged  sprinting and {@code getAttackStrengthScale(0.5f) > 0.9}
     * @param knockbackLevel the Knockback enchantment level of the main hand
     */
    public record Hit(double attackerX, double attackerZ, float attackerYaw, boolean sprintCharged, int knockbackLevel) {
    }

    /**
     * Which knockback calls reach the body that flies.
     *
     * @param hurt  the hurt knockback (0.4 away from the attacker)
     * @param extra the extra knockback (sprint and Knockback, along the attacker's yaw)
     */
    public record Applies(boolean hurt, boolean extra) {
        /** Neither: the hit gives no lift prior. */
        public static final Applies NONE = new Applies(false, false);

        /** Either call applies. */
        public boolean any() {
            return hurt || extra;
        }
    }

    /**
     * Which knockback reaches the victim's flight, per vanilla's hurt path:
     * <ul>
     * <li>A raised shield that takes the whole hit (f becomes 0) makes {@code hurtServer} return false
     * ({@code bl3 = !bl || f > 0}, MC LivingEntity.java:1262, :1283), so {@code causeExtraKnockback} never runs
     * (MC Player.java:980-982), and {@code markHurt} is skipped (:1225). The hurt knockback still changes the server's
     * velocity (:1241): a mob, simulated on the server, is pushed by it; a player's client never gets it.</li>
     * <li>A player victim gets its motion only through {@code ClientboundSetEntityMotionPacket}, sent when the hit marked
     * it hurt (MC Player.java:1119-1123), which only a fresh hit does (MC LivingEntity.java:1199-1206, 1217, 1225-1226).
     * A {@code needsSync} velocity goes to the other trackers, never to the player itself (MC ServerEntity.java:167-186,
     * ChunkMap.java:1352-1356). So inside the hurt window a player isn't lifted, sprint or not.</li>
     * <li>A mob inside the window that the hit still beats (f &gt; lastHurt) gets the extra knockback only.</li>
     * </ul>
     *
     * @param beatsLastHurt the hit's f is above a known lastHurt (inside the window)
     */
    public static Applies applies(boolean playerVictim, boolean fresh, boolean beatsLastHurt, boolean shieldBlocked) {
        if (shieldBlocked) return playerVictim || !fresh ? Applies.NONE : new Applies(true, false);
        if (fresh) return new Applies(true, true);
        if (playerVictim) return Applies.NONE;
        return beatsLastHurt ? new Applies(false, true) : Applies.NONE;
    }

    /**
     * The target's velocity right after the hit, as the server computes it ({@link #applies} says which calls count).
     *
     * @param fresh        the hit lands outside the hurt window: hurt knockback 0.4 away from the attacker
     * @param extraApplies the extra knockback runs: strength {@code level/2 + (sprintCharged ? 0.5 : 0)} along {@code attackerYaw}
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
