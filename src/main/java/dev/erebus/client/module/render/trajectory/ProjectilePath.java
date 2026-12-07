package dev.erebus.client.module.render.trajectory;

import java.util.Arrays;

/**
 * The path a projectile takes, tick by tick, as Minecraft 1.21.11 flies it, with no game state: the world is asked
 * through {@link World}, so the flight itself can be tested on its own.
 *
 * <ul>
 * <li>Arrows (from a bow or crossbow) keep 40% of their speed before the move when their cached water state is wet,
 * keep 1% after the move when it is dry, and then lose 0.05 of vertical speed ({@code AbstractArrow.tick}).</li>
 * <li>A trident flies like an arrow, but keeps 99% of its speed in water ({@code ThrownTrident.getWaterInertia}).</li>
 * <li>Thrown items (pearls, snowballs, eggs, potions, experience bottles) lose 0.03 of vertical speed, then 1% of
 * their speed (20% in water), then move ({@code ThrowableProjectile.tick}).</li>
 * <li>A wind charge has no gravity: it loses 5% of its speed (20% in water) and moves
 * ({@code AbstractHurtingProjectile.tick}).</li>
 * <li>Every projectile but a wind charge starts 0.1 below the thrower's eyes; a wind charge starts at the eyes
 * ({@code ThrowableItemProjectile}, {@code AbstractArrow} and {@code WindChargeItem} spawn positions).</li>
 * <li>The thrower's own movement is added to the launch, the way {@code Projectile.shootFromRotation} adds it: the
 * horizontal part always, the vertical part only when the thrower is airborne.</li>
 * <li>Water is the state the game cached at the end of the previous tick ({@code Entity.isInWater}), not the point
 * the projectile is passing through: a newly spawned projectile uses air drag on its first tick, and the tick that
 * enters or leaves water still uses the state from before the move ({@code Projectile.tick} updates it in
 * {@code Entity.baseTick} at the end of the tick).</li>
 * </ul>
 */
public final class ProjectilePath {
    /** The kinds of flight the items in hand use. */
    public enum Kind {
        /** A bow's or crossbow's arrow. */
        ARROW(0.05, 0.99, 0.6, 0.1, true),
        /** A thrown trident: an arrow with its own (much lower) water inertia. */
        TRIDENT(0.05, 0.99, 0.99, 0.1, true),
        /** A thrown item, potion or experience bottle. */
        THROWABLE(0.03, 0.99, 0.8, 0.1, false),
        /** A wind charge: no gravity, and 5% drag. */
        WIND_CHARGE(0, 0.95, 0.8, 0, false);

        /** Vertical speed lost each tick, in blocks a tick. */
        public final double gravity;
        /** Speed kept each tick in air. */
        public final double airDrag;
        /** Speed kept each tick in water. */
        public final double waterDrag;
        /** How far below the thrower's eyes the projectile starts. */
        public final double spawnDrop;
        /** Arrows move, then drag; thrown items drag, then move. */
        private final boolean movesFirst;

        Kind(double gravity, double airDrag, double waterDrag, double spawnDrop, boolean movesFirst) {
            this.gravity = gravity;
            this.airDrag = airDrag;
            this.waterDrag = waterDrag;
            this.spawnDrop = spawnDrop;
            this.movesFirst = movesFirst;
        }
    }

    /** What the flight asks of the world. */
    public interface World {
        /**
         * Where along the move {@code from → to} a block is hit, as the fraction travelled (0..1), or a negative
         * number for a clear move.
         */
        double hit(double fx, double fy, double fz, double tx, double ty, double tz);

        /** Whether this point is in water. */
        boolean water(double x, double y, double z);
    }

    /**
     * A flight's positions, x y z interleaved (the start first). When it landed, the last position is the impact
     * point; otherwise it is the last tick's position.
     *
     * @param ticks  ticks simulated (the impact tick when landed)
     * @param landed whether the world stopped the flight
     */
    public record Flight(double[] path, int ticks, boolean landed) {
    }

    private ProjectilePath() {
    }

    /**
     * The velocity a throw gives, as {@code Projectile.shootFromRotation} builds it: the look vector normalized and
     * scaled by {@code speed}, plus the thrower's known movement. {@code pitchOffset} tilts only the vertical part of
     * the look vector, the way a potion's -20° does, so a potion thrown straight down still goes straight down.
     *
     * @param yaw         the view's yaw, in degrees (0 = +Z, 90 = -X)
     * @param pitch       the view's pitch, in degrees (-90 = up, 90 = down)
     * @param pitchOffset degrees added to the pitch for the vertical part only
     * @param speed       blocks a tick
     * @param knownX      the thrower's movement along x, blocks a tick
     * @param knownY      the thrower's movement along y, blocks a tick
     * @param knownZ      the thrower's movement along z, blocks a tick
     * @param onGround    whether the thrower is on the ground (then the vertical movement isn't added)
     */
    public static double[] launch(float yaw, float pitch, float pitchOffset, double speed,
                                  double knownX, double knownY, double knownZ, boolean onGround) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch), o = Math.toRadians(pitch + pitchOffset);
        double x = -Math.sin(y) * Math.cos(p);
        double vy = -Math.sin(o);
        double z = Math.cos(y) * Math.cos(p);
        double len = Math.sqrt(x * x + vy * vy + z * z);
        if (len < 1e-9) return new double[]{knownX, onGround ? 0 : knownY, knownZ}; // no view; never divide by zero
        return new double[]{
                x / len * speed + knownX,
                vy / len * speed + (onGround ? 0 : knownY),
                z / len * speed + knownZ
        };
    }

    /**
     * Flies a projectile from {@code (x, y, z)} with velocity {@code velocity} for at most {@code maxTicks}, asking
     * {@code world} where it hits and where it is in water.
     */
    public static Flight fly(double x, double y, double z, double[] velocity, int maxTicks, Kind kind, World world) {
        double vx = velocity[0], vy = velocity[1], vz = velocity[2];
        int max = Math.max(1, maxTicks);
        double[] path = new double[(max + 1) * 3];
        path[0] = x;
        path[1] = y;
        path[2] = z;
        int points = 1;
        boolean wet = false; // the cached state starts clear: a new projectile hasn't updated it yet
        for (int tick = 1; tick <= max; tick++) {
            if (kind.movesFirst) {
                // water drag before the move while the cached state is wet; air drag after it while it is dry
                if (wet) {
                    vx *= kind.waterDrag;
                    vy *= kind.waterDrag;
                    vz *= kind.waterDrag;
                }
                double nx = x + vx, ny = y + vy, nz = z + vz;
                double hit = world.hit(x, y, z, nx, ny, nz);
                if (hit >= 0) return landed(path, points, tick, x, y, z, vx, vy, vz, hit);
                x = nx;
                y = ny;
                z = nz;
                if (!wet) {
                    vx *= kind.airDrag;
                    vy *= kind.airDrag;
                    vz *= kind.airDrag;
                }
                vy -= kind.gravity;
            } else {
                // fall and slow down first, then move (the wind charge skips the fall)
                vy -= kind.gravity;
                double drag = wet ? kind.waterDrag : kind.airDrag;
                vx *= drag;
                vy *= drag;
                vz *= drag;
                double nx = x + vx, ny = y + vy, nz = z + vz;
                double hit = world.hit(x, y, z, nx, ny, nz);
                if (hit >= 0) return landed(path, points, tick, x, y, z, vx, vy, vz, hit);
                x = nx;
                y = ny;
                z = nz;
            }
            path[points * 3] = x;
            path[points * 3 + 1] = y;
            path[points * 3 + 2] = z;
            points++;
            wet = world.water(x, y, z); // for the next tick, as the game updates it at the end of this one
        }
        return new Flight(Arrays.copyOf(path, points * 3), max, false);
    }

    /** Ends the path at a fraction of this tick's move and returns it. */
    private static Flight landed(double[] path, int points, int tick, double x, double y, double z,
                                 double vx, double vy, double vz, double fraction) {
        path[points * 3] = x + vx * fraction;
        path[points * 3 + 1] = y + vy * fraction;
        path[points * 3 + 2] = z + vz * fraction;
        return new Flight(Arrays.copyOf(path, (points + 1) * 3), tick, true);
    }
}
