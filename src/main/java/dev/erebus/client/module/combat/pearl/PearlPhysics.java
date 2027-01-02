package dev.erebus.client.module.combat.pearl;

import net.minecraft.util.Mth;

/**
 * A thrown ender pearl, tick for tick as the server flies it (1.21.11), with no game state: the world is asked through
 * {@link World}, so the flight itself can be tested on its own.
 *
 * <ul>
 * <li>Spawn: the thrower's feet x/z at eye height − 0.1 ({@code ThrowableItemProjectile(type, owner, level, stack)}).</li>
 * <li>Launch: {@code shootFromRotation(owner, xRot, yRot, 0, 1.5, 1)}: the look vector built with {@code Mth.sin/cos},
 * normalised, plus a triangle spread of ±0.0172275 on each axis, times 1.5, plus the thrower's known movement (its
 * vertical part only when airborne). The use packet carries the client's rotation, so the throw goes exactly where
 * the client looks.</li>
 * <li>Each tick ({@code ThrowableProjectile.tick}): gravity 0.03, then drag (0.99, or 0.8 when the tick started in
 * water), then the move is ray-cast against block colliders and entities. A hit ends the flight.</li>
 * <li>Landing ({@code ThrownEnderpearl.onHit}): the owner is teleported to the pearl's {@code oldPosition()}: where it
 * was when the impact tick began, which is free air the pearl last flew through, not the impact point. Then 5 damage
 * (ender pearl, a fall damage type).</li>
 * </ul>
 */
public final class PearlPhysics {
    public static final double GRAVITY = 0.03;
    public static final double AIR_DRAG = 0.99;
    public static final double WATER_DRAG = 0.8;
    public static final double SPEED = 1.5;
    /** Half-width of the per-axis triangle spread on the unit look vector ({@code 0.0172275 × inaccuracy 1}). */
    public static final double SPREAD = 0.0172275;
    /** The pearl starts this far below the thrower's eyes. */
    public static final double EYE_DROP = 0.1;
    /** The landing's own damage, before Feather Falling and Protection. */
    public static final float LANDING_DAMAGE = 5f;

    private PearlPhysics() {
    }

    /** What the flight asks of the world. */
    public interface World {
        /**
         * The first thing the move {@code from → to} hits on tick {@code tick} (1-based), as the fraction of the move
         * travelled (0..1), or a negative number for nothing. Blocks are ray-cast against their colliders; entities
         * with the projectile's margin for that tick ({@link #entityMargin}).
         */
        double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick);

        /** Whether the pearl at this point counts as in water (for the drag of the tick that starts there). */
        boolean water(double x, double y, double z);

        /** Whether a pearl here, moving like this, can no longer land anywhere of interest (the flight is dropped). */
        default boolean pointless(double x, double y, double z, double vx, double vy, double vz) {
            return false;
        }
    }

    /**
     * The flight's outcome.
     *
     * @param landX  where the thrower is teleported (the pearl's position when the impact tick began)
     * @param ticks  ticks until the impact (the landing happens on that server tick)
     * @param landed false when nothing was hit within the tick limit
     * @param path   the pearl's position after every tick, x y z interleaved (the start first), or null when not kept
     */
    public record Flight(double landX, double landY, double landZ, int ticks, boolean landed, double[] path) {
    }

    /** Vanilla's look vector for a throw ({@code shootFromRotation} with no z offset), not normalised. */
    public static double[] look(float yaw, float pitch) {
        float r = 0.017453292f;
        double x = -Mth.sin(yaw * r) * Mth.cos(pitch * r);
        double y = -Mth.sin(pitch * r);
        double z = Mth.cos(yaw * r) * Mth.cos(pitch * r);
        return new double[]{x, y, z};
    }

    /**
     * The pearl's velocity at launch.
     *
     * @param spreadA spread along the throw's sideways axis, −1..1 of {@link #SPREAD} (0 for the aimed throw)
     * @param spreadB spread along the throw's upward axis, −1..1 of {@link #SPREAD}
     * @param knownX  the thrower's last movement (the server's {@code getKnownMovement})
     * @param onGround whether the thrower is on the ground (then their vertical movement isn't added)
     */
    public static double[] launch(float yaw, float pitch, double spreadA, double spreadB, double knownX, double knownY, double knownZ,
                                  boolean onGround) {
        double[] l = look(yaw, pitch);
        double len = Math.sqrt(l[0] * l[0] + l[1] * l[1] + l[2] * l[2]);
        double x = l[0] / len, y = l[1] / len, z = l[2] / len;
        if (spreadA != 0 || spreadB != 0) {
            // the spread is per world axis in vanilla; two axes across the throw cover its worst cases
            double[] side = side(x, z);
            double[] up = up(x, y, z, side);
            x += (side[0] * spreadA + up[0] * spreadB) * SPREAD;
            y += (side[1] * spreadA + up[1] * spreadB) * SPREAD;
            z += (side[2] * spreadA + up[2] * spreadB) * SPREAD;
        }
        return new double[]{x * SPEED + knownX, y * SPEED + (onGround ? 0 : knownY), z * SPEED + knownZ};
    }

    private static double[] side(double x, double z) {
        double h = Math.sqrt(x * x + z * z);
        if (h < 1e-6) return new double[]{1, 0, 0}; // straight up or down: any horizontal axis
        return new double[]{-z / h, 0, x / h};
    }

    private static double[] up(double x, double y, double z, double[] s) {
        // up = side × forward
        double ux = s[1] * z - s[2] * y, uy = s[2] * x - s[0] * z, uz = s[0] * y - s[1] * x;
        double l = Math.sqrt(ux * ux + uy * uy + uz * uz);
        return l < 1e-9 ? new double[]{0, 1, 0} : new double[]{ux / l, uy / l, uz / l};
    }

    /**
     * The entity margin vanilla uses for the move of tick {@code tick} (1-based): 0 for the first ticks, growing to 0.3.
     * {@code ProjectileUtil.computeMargin} reads {@code tickCount}, which the level raises before {@code tick()} runs
     * ({@code ServerLevel.tickNonPassenger}), so on the pearl's first move it is already 1.
     */
    public static double entityMargin(int tick) {
        return Math.max(0f, Math.min(0.3f, (tick - 2) / 20f));
    }

    /**
     * Where along {@code from + t·d} (t in 0..1) the segment enters the box; 0 when it starts inside; −1 for a miss.
     * Vanilla ({@code AABB.clip}) doesn't count a box the pearl starts in as hit at all: that is for the caller to
     * tell.
     */
    public static double segmentBox(double fx, double fy, double fz, double dx, double dy, double dz,
                                    double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        double tMin = 0, tMax = 1;
        double[] f = {fx, fy, fz}, d = {dx, dy, dz}, lo = {minX, minY, minZ}, hi = {maxX, maxY, maxZ};
        for (int i = 0; i < 3; i++) {
            if (Math.abs(d[i]) < 1e-12) {
                if (f[i] < lo[i] || f[i] > hi[i]) return -1;
                continue;
            }
            double t1 = (lo[i] - f[i]) / d[i], t2 = (hi[i] - f[i]) / d[i];
            if (t1 > t2) {
                double x = t1;
                t1 = t2;
                t2 = x;
            }
            tMin = Math.max(tMin, t1);
            tMax = Math.min(tMax, t2);
            if (tMin > tMax) return -1;
        }
        return tMin;
    }

    /** Flies a pearl from {@code (x, y, z)} with velocity {@code v} for at most {@code maxTicks}. */
    public static Flight fly(double x, double y, double z, double[] v, int maxTicks, World world, boolean keepPath) {
        double vx = v[0], vy = v[1], vz = v[2];
        double[] path = keepPath ? new double[(maxTicks + 1) * 3] : null;
        if (path != null) {
            path[0] = x;
            path[1] = y;
            path[2] = z;
        }
        boolean wet = false; // a new pearl hasn't had its water state updated yet: its first tick drags as in air
        for (int tick = 1; tick <= maxTicks; tick++) {
            vy -= GRAVITY;
            double drag = wet ? WATER_DRAG : AIR_DRAG;
            vx *= drag;
            vy *= drag;
            vz *= drag;
            double f = world.hit(x, y, z, x + vx, y + vy, z + vz, tick);
            if (f >= 0) {
                if (path != null) {
                    int n = tick * 3;
                    path[n] = x + vx * f;
                    path[n + 1] = y + vy * f;
                    path[n + 2] = z + vz * f;
                    path = java.util.Arrays.copyOf(path, n + 3);
                }
                return new Flight(x, y, z, tick, true, path);
            }
            x += vx;
            y += vy;
            z += vz;
            if (path != null) {
                int n = tick * 3;
                path[n] = x;
                path[n + 1] = y;
                path[n + 2] = z;
            }
            wet = world.water(x, y, z);
            if (world.pointless(x, y, z, vx, vy, vz)) return new Flight(x, y, z, tick, false, path);
        }
        return new Flight(x, y, z, maxTicks, false, path);
    }
}
