package dev.erebus.client.module.movement;

import java.util.List;

/**
 * The arithmetic behind {@link AutoClutch}: where and when a fall ends, how much it will hurt, on which tick the ground
 * comes into reach of a bucket or a block, whether an ender pearl thrown now lands first, and where a wind charge
 * bursts. Pure, so it is tested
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
 *   <li>A thrown wind charge starts at the feet's x and z and the eye's height, with 1.5 along the view plus the thrower's
 *       last move ({@code WindChargeItem.use}, {@code shootFromRotation}, {@code ServerPlayer.getKnownMovement}). It has no
 *       gravity and no drag ({@code AbstractWindCharge}: inertia 1, acceleration 0). On a block it bursts 0.25 out from
 *       the face it hit ({@code AbstractWindCharge.onHitBlock}), and the burst reaches entities whose feet are within
 *       2.4 of it, twice its 1.2 radius ({@code ServerExplosion.hurtEntities}). A player it reaches has the next landing's
 *       fall counted only from the height they had then ({@code ServerPlayer.onExplosionHit},
 *       {@code Player.causeFallDamage}).</li>
 * </ul>
 */
public final class ClutchMath {
    /** Vertical air drag per tick. */
    public static final double DRAG = 0.98;
    /** Flat air drag per tick. */
    public static final double AIR_DRAG = 0.91;
    public static final double STAND_EYE = 1.62;
    public static final double CROUCH_EYE = 1.27;
    public static final double PEARL_SPEED = 1.5;
    public static final double PEARL_GRAVITY = 0.03;
    public static final double PEARL_DRAG = 0.99;
    /** A pearl starts this far below the eye. */
    public static final double PEARL_DROP = 0.1;
    public static final double PEARL_DAMAGE = 5;
    public static final double WIND_SPEED = 1.5;
    /** How far from a wind charge's burst the feet may be and still be caught by it. */
    public static final double WIND_REACH = 2.4;
    /**
     * How far from the burst the feet may be for it to be {@link Burst#solid}: 0.8 inside its reach, more than a hit's
     * push moves you in the couple of ticks the charge is in the air.
     */
    public static final double WIND_SOLID = 1.6;
    /** A wind charge bursts this far out from the face of the block it hits. */
    public static final double WIND_LIFT = 0.25;
    /** Half a wind charge's 0.3125 width. */
    public static final double WIND_HALF = 0.15625;
    /** Margin kept inside the reach, so a crosshair that just reaches the face still clicks on the server. */
    public static final double REACH_MARGIN = 0.1;
    /**
     * How far above the landing a block that does not collide may stand and still be clicked. A single snow layer has an
     * outline 0.125 high but no collision shape, so the feet pass through it; the crosshair hits its outline over the
     * ground, and a click aimed at the ground would be refused every tick. Grass and flowers are the same.
     */
    public static final double CLICK_BAND = 0.9;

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
     * The highest top of collision boxes that overlaps the footprint and lies at or below {@code fromY}, or negative
     * infinity if there is none. Each box is {@code {minX, minY, minZ, maxX, maxY, maxZ}} in world coordinates. A box
     * whose top is above the feet does not count there, but another part of the same block can still hold the player:
     * on the lower half of a stair, the upper step is above the feet while the lower step under the hitbox is at them.
     */
    public static double shapeTop(List<double[]> boxes, double minX, double minZ, double maxX, double maxZ,
                                  double fromY) {
        double best = Double.NEGATIVE_INFINITY;
        for (double[] b : boxes) {
            if (b[4] > fromY + 1.0E-6) continue;
            if (!overlaps(b[0], b[3], minX, maxX) || !overlaps(b[2], b[5], minZ, maxZ)) continue;
            best = Math.max(best, b[4]);
        }
        return best;
    }

    /** Whether a footprint span (lo..hi) meets a box span; a point footprint sits in the box it is on. */
    private static boolean overlaps(double boxMin, double boxMax, double lo, double hi) {
        if (hi - lo < 1.0E-7) return lo >= boxMin && lo < boxMax;
        return boxMax > lo + 1.0E-7 && boxMin < hi - 1.0E-7;
    }

    /** The top of one block's collision shape inside a footprint, at or below the feet. */
    @FunctionalInterface
    public interface Tops {
        /**
         * Highest top of the block at (x, y, z) inside the footprint and at or below {@code fromY}; negative infinity
         * if none of its collision shape (or water) is there.
         */
        double topAt(int x, int y, int z, double minX, double minZ, double maxX, double maxZ, double fromY);
    }

    /**
     * The highest top under a footprint that lies at or below {@code fromY}, searching block layers down past
     * {@code toY}, from the collision shapes inside the footprint ({@link Tops}). Looking at the shape parts instead of
     * each block's single highest point keeps the lower half of a stair under the hitbox as floor when its upper step is
     * above the feet; water counts at its surface.
     */
    public static double shapeFloor(Tops tops, double minX, double minZ, double maxX, double maxZ, double fromY,
                                    double toY) {
        int x0 = (int) Math.floor(minX), z0 = (int) Math.floor(minZ);
        int x1 = Math.max(x0, (int) Math.floor(maxX - 1.0E-7));
        int z1 = Math.max(z0, (int) Math.floor(maxZ - 1.0E-7));
        double best = Double.NEGATIVE_INFINITY;
        for (int y = (int) Math.floor(fromY); y >= (int) Math.floor(toY) - 1; y--) {
            // a fence or wall reaches 1.5 into the block above, so once a top is that far above a layer no lower layer can beat it
            if (best > y + 1.5) break;
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    double top = tops.topAt(x, y, z, minX, minZ, maxX, maxZ, fromY);
                    if (top <= fromY + 1.0E-6) best = Math.max(best, top);
                }
            }
        }
        return best;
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
     * @param pushX     what the movement keys add to the speed each tick in the air
     * @return the landing, or null if nothing is reached within {@code maxTicks}
     */
    public static Landing land(double x, double y, double z, double vx, double vy, double vz, double gravity,
                               double halfWidth, double fallSoFar, double pushX, double pushZ, Floor floor, int maxTicks) {
        double[][] path = new double[maxTicks + 1][];
        path[0] = new double[]{x, y, z};
        // the keys push before the move, the drag comes after it (LivingEntity.travelInAir)
        vx += pushX;
        vz += pushZ;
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
            vx = vx * AIR_DRAG + pushX;
            vz = vz * AIR_DRAG + pushZ;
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
     * The block the crosshair hits when aimed down at the landing, and how far the cell for a block placed on it starts
     * above its outline.
     *
     * @param outlineTops the outline tops of the two cells above the ground block, NaN for an empty one
     * @return null when a block in those cells stands taller than {@link #CLICK_BAND}: a block placed above it would go
     *         over the player's head, and the click is left out
     */
    public static ClickTarget clickTarget(int groundX, int groundY, int groundZ, double landY, double[] outlineTops) {
        int x = groundX, y = groundY, z = groundZ;
        double top = landY;
        for (int i = 0; i < outlineTops.length; i++) {
            double t = outlineTops[i];
            if (Double.isNaN(t)) continue;
            if (t > landY + CLICK_BAND) return null;
            x = groundX;
            y = groundY + i + 1;
            z = groundZ;
            top = t;
        }
        return new ClickTarget(x, y, z, top);
    }

    /** A block to click: its cell and the top of its outline. */
    public record ClickTarget(int x, int y, int z, double top) {
        /** How far above the outline top the cell for a block placed on this one starts. */
        public double lift() {
            return y + 1 - top;
        }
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
     * The pitch to throw a pearl down at when falling this fast (blocks a tick, down is positive). Not straight down:
     * with the network bunching your movement up, the server can move you down past the pearl right after the throw,
     * and a pearl coming down your own column then lands on you and teleports you to where it is, in mid-air. It gains
     * 1.5 blocks a tick on you, so at a jump's speed ten degrees off gets it clear of your hitbox in time; a move of a long
     * fall is longer than that, and it has to get out to the side faster.
     */
    public static float pearlPitch(double falling) {
        return (float) Math.max(60, Math.min(80, 80 - (falling - 1.2) * 14));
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
     * Where a wind charge bursts.
     *
     * @param tick     server ticks after the throw it bursts in (0: the tick it is thrown in); the feet are then at
     *                 {@code path[from + tick + 1]}, one move on from where it was thrown
     * @param distance from those feet to the burst
     * @param ahead    whether it still catches you a move further on: in the air and in reach after one more move, for
     *                 when two of your moves reach the server in one tick (the network or a slow frame bunching them)
     * @param behind   whether it still catches you a move back, for when one of your moves reaches the server a tick late
     * @param slack    how far up or down the charge could be off its line by then and still burst in a tick that catches
     *                 you: the game scatters a throw a little, and a charge that only just reaches the ground in its move
     *                 bursts a tick later if it is a hair higher (or a tick earlier, one that only just doesn't)
     */
    public record Burst(int tick, double x, double y, double z, double distance, boolean ahead, boolean behind,
                        double slack) {
        /** Whether it catches you whichever way a tick of the server's timing goes. */
        public boolean sure() {
            return ahead && behind;
        }

        /** Whether it goes off close enough that a small knock or a hair of error still leaves the feet inside it. */
        public boolean solid() {
            return distance <= WIND_SOLID;
        }

        /** How good a throw this is, lower is better: close under the feet first, then forgiving of a tick either way. */
        public double score() {
            return (solid() ? 0 : 1000) + Math.round(distance * 10) + (sure() ? 0 : ahead ? 5 : behind ? 10 : 15);
        }
    }

    /**
     * Where a wind charge thrown on tick {@code from} of a fall bursts, if it catches you before you land.
     *
     * <p>The throw's use packet goes out before that tick's move (a click is handled before the player moves), so the
     * server has you at {@code path[from]} when it spawns the charge, and at {@code path[from + k + 1]} when the charge
     * makes its move of server tick {@code k}: your move packets come in before the server's entity ticks.
     *
     * @param kx        your last move, which the charge takes on ({@code path[from] - path[from - 1]})
     * @param eye       your eye height
     * @param halfWidth your hitbox's half width: a charge that comes back into you once it has left your hands hits you,
     *                  and bursts there instead
     * @return the burst, or null if it doesn't go off before your landing move, misses you, or would hit you
     */
    public static Burst wind(Landing l, int from, double kx, double ky, double kz, double eye, float pitch, float yaw,
                             double halfWidth, Floor floor) {
        if (from < 0 || from >= l.tick()) return null;
        double p = Math.toRadians(pitch), w = Math.toRadians(yaw);
        double vx = -Math.sin(w) * Math.cos(p) * WIND_SPEED + kx;
        double vy = -Math.sin(p) * WIND_SPEED + ky;
        double vz = Math.cos(w) * Math.cos(p) * WIND_SPEED + kz;
        if (vy >= 0) return null;
        double[] start = l.at(from);
        double x = start[0], y = start[1] + eye, z = start[2];
        for (int k = 0; from + k + 1 < l.tick(); k++) {
            double nx = x + vx, ny = y + vy, nz = z + vz;
            double[] feet = l.at(from + k + 1);
            double top = floor.below(Math.min(x, nx) - WIND_HALF, Math.min(z, nz) - WIND_HALF,
                    Math.max(x, nx) + WIND_HALF, Math.max(z, nz) + WIND_HALF, y, ny);
            boolean bursts = top != Double.NEGATIVE_INFINITY && top >= ny;
            double t = bursts ? (y - top) / (y - ny) : 1;
            // Out of your hands it must stay clear of you. The game tests the line of its move against your hitbox,
            // grown by a margin that starts at its third tick (ProjectileUtil.computeMargin), and only once it has
            // left you, which it can't have in its first move (Projectile.checkLeftOwner). Clear of you where you are
            // then, and a move further on too: when the network bunches two of your moves up you get a move ahead.
            if (k >= 1) {
                double margin = Math.max(0, Math.min(0.3, (k - 2) / 20.0));
                double ex = x + vx * t, ey = y + vy * t, ez = z + vz * t;
                if (crosses(x, y, z, ex, ey, ez, feet, halfWidth + margin, margin)) return null;
                double[] ahead = l.at(Math.min(from + k + 2, l.tick()));
                if (crosses(x, y, z, ex, ey, ez, ahead, halfWidth + margin, margin)) return null;
            }
            if (bursts) {
                double cx = x + vx * t, cy = top + WIND_LIFT, cz = z + vz * t;
                double d = dist(feet, cx, cy, cz);
                if (d > WIND_REACH) return null;
                boolean ahead = from + k + 2 < l.tick() && dist(l.at(from + k + 2), cx, cy, cz) <= WIND_REACH;
                boolean behind = dist(l.at(from + k), cx, cy, cz) <= WIND_REACH;
                // a burst a tick late is fine if that tick catches you too, a tick early if the one before does (in its
                // first move it can't be early)
                double late = ahead ? Double.POSITIVE_INFINITY : top - ny;
                double early = k == 0 || behind ? Double.POSITIVE_INFINITY : y - top;
                return new Burst(k, cx, cy, cz, d, ahead, behind, Math.min(late, early));
            }
            x = nx;
            y = ny;
            z = nz;
        }
        return null;
    }

    /** Whether a move from one point to another touches a player's hitbox at these feet, grown sideways and up and down. */
    private static boolean crosses(double x, double y, double z, double ex, double ey, double ez, double[] feet,
                                   double side, double grow) {
        return Math.max(x, ex) > feet[0] - side && Math.min(x, ex) < feet[0] + side
                && Math.max(z, ez) > feet[2] - side && Math.min(z, ez) < feet[2] + side
                && Math.max(y, ey) > feet[1] - grow && Math.min(y, ey) < feet[1] + 1.8 + grow;
    }

    private static double dist(double[] feet, double x, double y, double z) {
        double dx = feet[0] - x, dy = feet[1] - y, dz = feet[2] - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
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
