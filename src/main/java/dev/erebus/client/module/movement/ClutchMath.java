package dev.erebus.client.module.movement;

/**
 * The arithmetic behind {@link AutoClutch}: where and when a fall ends, how much it will hurt, on which tick the ground
 * comes into reach of a bucket or a block, and whether an ender pearl thrown now lands first. Pure, so it is tested
 * without a game.
 *
 * <p>Vanilla facts it follows (1.21.11):
 * <ul>
 *   <li>{@code LivingEntity.travelInAir} moves by the current motion first, then takes gravity off the vertical part and
 *       multiplies it by 0.98, and the flat part by 0.91. So the motion a client tick starts with is the step it is about
 *       to take.</li>
 *   <li>{@code Entity.checkFallDamage} adds every step down to the fall distance, the landing step included, and hands the
 *       total to the block landed on.</li>
 *   <li>{@code LivingEntity.calculateFallDamage}: {@code floor((fall + 1e-6 - safe_fall_distance) x block multiplier x
 *       fall_damage_multiplier)}.</li>
 *   <li>Fall and ender pearl damage both bypass armour but not Protection (1 per level) or Feather Falling (3 per level,
 *       both carry {@code is_fall}), capped at 20 points, each worth 4%; Resistance takes 20% per level.</li>
 *   <li>A thrown pearl starts 0.1 below the eye with the thrower's motion plus 1.5 along the view
 *       ({@code Projectile.shootFromRotation}). Each tick it loses 0.03 to gravity, keeps 0.99 of its motion, then moves
 *       ({@code ThrowableProjectile.tick}). On hitting a block it teleports its owner to where it started that tick
 *       ({@code ThrownEnderpearl.onHit} uses {@code oldPosition()}), with the owner's motion kept, the fall distance reset
 *       and 5 damage dealt.</li>
 * </ul>
 */
public final class ClutchMath {
    /** Vertical air drag per tick. */
    public static final double DRAG = 0.98;
    /** Flat air drag per tick. */
    public static final double AIR_DRAG = 0.91;
    /** The flat speed a player holding a movement key keeps in the air (sprinting: 0.026 / (1 - 0.91)). */
    public static final double AIR_CRUISE = 0.29;
    public static final double STAND_EYE = 1.62;
    public static final double CROUCH_EYE = 1.27;
    public static final double PEARL_SPEED = 1.5;
    public static final double PEARL_GRAVITY = 0.03;
    public static final double PEARL_DRAG = 0.99;
    /** A pearl starts this far below the eye. */
    public static final double PEARL_DROP = 0.1;
    public static final double PEARL_DAMAGE = 5;
    /** Margin kept inside the reach, so a crosshair that just reaches the face still clicks on the server. */
    public static final double REACH_MARGIN = 0.1;

    private ClutchMath() {
    }

    /** Something under a box that stops a fall: the top of a block's collision, or the surface of water. */
    @FunctionalInterface
    public interface Floor {
        Floor NONE = (minX, minZ, maxX, maxZ, fromY, toY) -> Double.NEGATIVE_INFINITY;

        /**
         * The highest top within the footprint that lies at or below {@code fromY}, looking no further down than about
         * {@code toY}; negative infinity if there is none.
         */
        double below(double minX, double minZ, double maxX, double maxZ, double fromY, double toY);
    }

    /**
     * How a fall ends.
     *
     * @param tick the number of moves until the feet touch down (1: this tick's move)
     * @param x    where the feet are then
     * @param y    the top they land on
     * @param fall the fall distance handed to the block landed on
     * @param path the feet at the start of each tick, {@code path[0]} now and {@code path[tick]} the landing; each entry is
     *             {x, y, z}
     */
    public record Landing(int tick, double x, double y, double z, double fall, double[][] path) {
        /** The feet at the start of tick {@code i}. */
        public double[] at(int i) {
            return path[i];
        }
    }

    /**
     * Follows a fall tick by tick until it lands.
     *
     * @param fallSoFar the fall distance already counted
     * @param steering  whether a movement key is held, so the flat motion holds at the air cruise speed rather than dying
     *                  away
     * @return the landing, or null if nothing is reached within {@code maxTicks}
     */
    public static Landing land(double x, double y, double z, double vx, double vy, double vz, double gravity,
                               double halfWidth, double fallSoFar, boolean steering, Floor floor, int maxTicks) {
        double[][] path = new double[maxTicks + 1][];
        path[0] = new double[]{x, y, z};
        double fall = fallSoFar;
        for (int i = 1; i <= maxTicks; i++) {
            double nx = x + vx, ny = y + vy, nz = z + vz;
            if (vy < 0) {
                double top = floor.below(Math.min(x, nx) - halfWidth, Math.min(z, nz) - halfWidth,
                        Math.max(x, nx) + halfWidth, Math.max(z, nz) + halfWidth, y, ny);
                if (top != Double.NEGATIVE_INFINITY && top >= ny) {
                    fall += y - top;
                    path[i] = new double[]{nx, top, nz};
                    double[][] used = new double[i + 1][];
                    System.arraycopy(path, 0, used, 0, i + 1);
                    return new Landing(i, nx, top, nz, fall, used);
                }
                fall += y - ny;
            }
            x = nx;
            y = ny;
            z = nz;
            path[i] = new double[]{x, y, z};
            vy = (vy - gravity) * DRAG;
            if (steering) {
                double h = Math.sqrt(vx * vx + vz * vz);
                if (h > AIR_CRUISE) {
                    double f = Math.max(AIR_CRUISE, h * AIR_DRAG) / h;
                    vx *= f;
                    vz *= f;
                }
            } else {
                vx *= AIR_DRAG;
                vz *= AIR_DRAG;
            }
        }
        return null;
    }

    /**
     * Fall damage before armour enchantments and effects, the way {@code LivingEntity.calculateFallDamage} works it out.
     *
     * @param safe            the safe fall distance attribute (3 normally)
     * @param blockMultiplier what the block landed on multiplies it by (hay 0.2, bed 0.5, slime 0...)
     * @param attribute       the fall damage multiplier attribute (1 normally)
     */
    public static int rawDamage(double fall, double safe, double blockMultiplier, double attribute) {
        double power = fall + 1.0E-6 - safe;
        return Math.max(0, (int) Math.floor(power * blockMultiplier * attribute));
    }

    /**
     * Damage after Protection, Feather Falling and Resistance, which both fall and pearl damage go through.
     *
     * @param protection the enchantment protection points that apply: Protection levels plus 3 per Feather Falling level
     * @param resistance the Resistance amplifier, or -1 without the effect
     */
    public static double reduced(double damage, int protection, int resistance) {
        if (damage <= 0) return 0;
        if (resistance >= 0) damage *= Math.max(0, 1 - (resistance + 1) * 0.2);
        int points = Math.max(0, Math.min(20, protection));
        return damage * (1 - points / 25.0);
    }

    /**
     * The first tick from now (0 = this one) on which a click from the eye reaches the point {@code (tx, ty, tz)} while
     * the feet are still more than {@code clearance} above {@code ty}: a bucket needs the feet just above the ground, a
     * block needs room for itself underneath. -1 if no tick before the landing will do.
     *
     * @param eye        the eye height to use on each tick, {@code eye[i]}; the last entry holds for later ticks
     */
    public static int clickTick(Landing l, double tx, double ty, double tz, double clearance, double reach, double[] eye) {
        double r = reach - REACH_MARGIN;
        for (int i = 0; i < l.tick(); i++) {
            double[] p = l.at(i);
            if (p[1] <= ty + clearance + 1.0E-4) return -1; // too low already: later ticks are lower still
            double e = eye[Math.min(i, eye.length - 1)];
            double dx = tx - p[0], dy = ty - (p[1] + e), dz = tz - p[2];
            if (dx * dx + dy * dy + dz * dz <= r * r) return i;
        }
        return -1;
    }

    /**
     * Where a pearl thrown now lands.
     *
     * @param eyeX     the eye now
     * @param vx       the thrower's motion, which the pearl takes on ({@code Projectile.shootFromRotation})
     * @param pitch    the view it is thrown along, in degrees
     * @return {tick of the hit, x, y, z it teleports to (where it started that tick), the top it hit}, or null if it
     *         lands nowhere within {@code maxTicks}
     */
    public static double[] pearl(double eyeX, double eyeY, double eyeZ, double vx, double vy, double vz,
                                 float pitch, float yaw, Floor floor, int maxTicks) {
        double p = Math.toRadians(pitch), w = Math.toRadians(yaw);
        double x = eyeX, y = eyeY - PEARL_DROP, z = eyeZ;
        double mx = -Math.sin(w) * Math.cos(p) * PEARL_SPEED + vx;
        double my = -Math.sin(p) * PEARL_SPEED + vy;
        double mz = Math.cos(w) * Math.cos(p) * PEARL_SPEED + vz;
        for (int i = 1; i <= maxTicks; i++) {
            mx *= PEARL_DRAG;
            my = (my - PEARL_GRAVITY) * PEARL_DRAG;
            mz *= PEARL_DRAG;
            double nx = x + mx, ny = y + my, nz = z + mz;
            if (my < 0) {
                double top = floor.below(nx, nz, nx, nz, y, ny);
                if (top != Double.NEGATIVE_INFINITY && top >= ny) return new double[]{i, x, y, z, top};
            }
            x = nx;
            y = ny;
            z = nz;
        }
        return null;
    }

    /**
     * How far sideways a pearl gets from the column it was thrown in after {@code ticks}: thrown off straight down so
     * that, should the thrower catch up with it in the first ticks, it passes beside them rather than into them.
     */
    public static double pearlOffset(float pitch, int ticks) {
        double flat = Math.cos(Math.toRadians(pitch)) * PEARL_SPEED;
        double sum = 0;
        for (int i = 0; i < ticks; i++) {
            flat *= PEARL_DRAG;
            sum += flat;
        }
        return sum;
    }
}
