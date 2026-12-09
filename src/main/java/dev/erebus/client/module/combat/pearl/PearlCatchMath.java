package dev.erebus.client.module.combat.pearl;

/**
 * The upward pearl catch: throw the ender pearl straight up, then a wind charge straight up after it.
 *
 * <p>This is the Nyx pearl-up way: both throws are made with the view at pitch −90, so they leave on almost the same
 * vertical line. The charge has no gravity and keeps all of its speed; the pearl falls and slows. The rising charge
 * therefore runs into the pearl from below. The straight line is exact while the thrower is still; the pearl's drag
 * opens a gap once the thrower moves, and at sprint speed the gap is near the collision edge, which is what missed in
 * the game. So while the player moves, the solver points the charge at the pearl's future point instead.
 *
 * <p>Two throws, tick for tick as the server flies them (1.21.11):
 *
 * <ul>
 * <li>The pearl starts 0.1 below the eyes, falls 0.03 a tick, keeps 99% of its speed, then moves
 * ({@code ThrowableProjectile.tick}). The ender pearl's flight is the one in {@link PearlPhysics}.</li>
 * <li>The wind charge starts at the eyes, has no gravity and keeps all of its speed
 * ({@code AbstractWindCharge.getInertia} is 1 and its acceleration power is 0), so it flies in a straight line at
 * 1.5 a tick.</li>
 * <li>Both throws add the thrower's movement: the horizontal part always, the vertical part only when the thrower is
 * airborne ({@code Projectile.shootFromRotation}). That movement is the one thing the straight-up line cannot absorb by
 * itself: the charge leaves later, from where the thrower has moved to, with the movement the thrower has by then.</li>
 * </ul>
 *
 * <p>So the straight-up throw is tried first, with no camera solve at all. It is used when the thrower is still (no
 * meaningful movement to compensate) and it catches with a safe margin ({@link #STRAIGHT_MARGIN}). While the player
 * moves, the pearl's drag opens a gap, so the solver points the charge at the pearl's future point instead and uses
 * that line whenever it catches. That aim is one direct point-at turn, with the
 * charge's own inherited movement taken out of it, and it is replayed tick by tick before it is used. A plan is never
 * returned unless the two really pass within {@link #CATCH_RADIUS} in that replay.
 *
 * <p>Air only: a pearl in water keeps 80% of its speed a tick instead of 99%, which is not modelled here. A catch
 * started in water is not solved correctly. Nothing here reads the game; the world is asked through {@link World} and
 * the state is passed in, so the whole thing can be tested on its own.
 */
public final class PearlCatchMath {
    /** Blocks a tick both throws leave at ({@code EnderpearlItem.PROJECTILE_SHOOT_POWER}). */
    public static final double SPEED = 1.5;
    /** The pearl's speed kept each tick in air ({@code ThrowableProjectile.applyInertia}). */
    public static final double PEARL_DRAG = PearlPhysics.AIR_DRAG;
    /** The pearl's fall each tick ({@code ThrowableProjectile.getDefaultGravity}). */
    public static final double PEARL_GRAVITY = PearlPhysics.GRAVITY;
    /** The pearl starts this far below the thrower's eyes ({@code ThrowableItemProjectile}). */
    public static final double PEARL_DROP = PearlPhysics.EYE_DROP;
    /**
     * Centre to centre, the two projectiles count as caught: the pearl's hitbox plus its entity margin plus the
     * charge's own hitbox is about 0.8, and this leaves room for the throw's spread and the server's tick order.
     */
    public static final double CATCH_RADIUS = 0.6;
    /** The longest pearl path solved. A catch that needs more is not one the pearl will still be in the air for. */
    public static final int MAX_TICKS = 45;
    /**
     * The closest miss the straight throw may have and still be preferred. {@link #CATCH_RADIUS} is the real collision
     * radius, so a straight line that passes near its edge can miss on the server once spread, latency and tick order
     * are added. The straight line is kept only while the thrower is still and it passes inside this margin; while the
     * player moves, the aimed plan is used when it catches.
     */
    public static final double STRAIGHT_MARGIN = 0.25;
    /** A thrower slower than this (blocks a tick) counts as still and may keep the straight-up line. */
    public static final double STILL_SPEED = 0.02;

    private PearlCatchMath() {
    }

    /** What a flight asks of the world. */
    public interface World {
        /**
         * Where along the move {@code from → to} the world stops it, as the fraction travelled (0..1), or a negative
         * number for a clear move. A block or an entity counts: the pearl and the charge stop on either.
         */
        double hit(double fx, double fy, double fz, double tx, double ty, double tz);
    }

    /** The pearl as it is now: its position and its velocity after its last tick. */
    public record Pearl(double x, double y, double z, double vx, double vy, double vz) {
        /**
         * The pearl as {@code EnderpearlItem} throws it: the thrower's feet x/z at eye height − 0.1, the look vector at
         * 1.5, plus the thrower's movement.
         */
        public static Pearl launch(double eyeX, double eyeY, double eyeZ, float yaw, float pitch,
                                   double mx, double my, double mz, boolean onGround) {
            double[] v = PearlPhysics.launch(yaw, pitch, 0, 0, mx, my, mz, onGround);
            return new Pearl(eyeX, eyeY - PEARL_DROP, eyeZ, v[0], v[1], v[2]);
        }

        /** The state after one more tick: gravity, then drag, then the move. */
        public Pearl step() {
            double nvx = vx * PEARL_DRAG;
            double nvy = (vy - PEARL_GRAVITY) * PEARL_DRAG;
            double nvz = vz * PEARL_DRAG;
            return new Pearl(x + nvx, y + nvy, z + nvz, nvx, nvy, nvz);
        }
    }

    /**
     * A throw that catches the pearl.
     *
     * @param yaw    the view to throw the wind charge with
     * @param pitch  the view to throw the wind charge with
     * @param tick   ticks after the charge's throw when the catch happens
     * @param x      where the pearl was when the catch tick began: where the thrower is teleported
     * @param y      the same, vertically
     * @param z      the same, horizontally
     * @param miss   the closest the two centres come anywhere on the flight (0 is a perfect line, {@link
     *               #CATCH_RADIUS} the limit): the first tick they meet is {@code tick}, but the line can settle closer
     *               after it
     */
    public record Plan(float yaw, float pitch, int tick, double x, double y, double z, double miss) {
        /** True when this plan is the untouched straight-up throw, so the camera does not need to move. */
        public boolean straight() {
            return pitch == -90f;
        }
    }

    /**
     * The best throw from the eyes to catch this pearl, or null when nothing reaches it before it lands.
     *
     * <p>The straight-up throw is the first plan: it is used while the thrower is still and its replay catches with a
     * safe margin. A direct point-at turn is solved whenever the player is moving or the straight line is thin, and it
     * is used whenever its replay catches. While moving, the straight line's gap grows with the catch, so the aimed line
     * is the default even when its first catch tick is no closer in the model.
     *
     * @param pearl    the pearl's position and velocity now
     * @param eyeX     the thrower's eyes now
     * @param eyeY     the thrower's eyes now
     * @param eyeZ     the thrower's eyes now
     * @param mx       the thrower's movement now (the server's {@code getKnownMovement})
     * @param my       the same, vertically (added only when airborne)
     * @param mz       the same, horizontally
     * @param onGround whether the thrower is on the ground
     * @param yaw      the thrower's own yaw, which the straight plan keeps
     * @param world    the blocks the pearl and the charge can hit
     */
    public static Plan solve(Pearl pearl, double eyeX, double eyeY, double eyeZ,
                             double mx, double my, double mz, boolean onGround, float yaw, World world) {
        if (onGround) my = 0; // the game adds no vertical movement to a throw from the ground
        double[] xs = new double[MAX_TICKS + 1];
        double[] ys = new double[MAX_TICKS + 1];
        double[] zs = new double[MAX_TICKS + 1];
        int ticks = path(pearl, world, xs, ys, zs);
        if (ticks < 1) return null;

        // 1. The Nyx throw: straight up, no camera solve. It is trusted only when the thrower is still and it catches
        // with room to spare: any movement opens a gap the pearl's drag grows with the catch's height, and a line that
        // passes within a hair of the collision radius misses on the server once spread and latency are added.
        boolean still = Math.abs(mx) <= STILL_SPEED && Math.abs(mz) <= STILL_SPEED && Math.abs(my) <= STILL_SPEED;
        Plan straight = replay(yaw, -90f, eyeX, eyeY, eyeZ, mx, my, mz, world, xs, ys, zs, ticks);
        if (still && straight != null && straight.miss() <= STRAIGHT_MARGIN) return straight;

        // 2. The line moved or has no margin: point the charge at where the pearl will be, from where the charge would
        // be without a throw. This is one direct aim (the Nyx point-at rotation), not a search over camera angles.
        Plan best = null;
        for (int n = 1; n <= ticks; n++) {
            double ax = eyeX + mx * n;
            double ay = eyeY + my * n;
            double az = eyeZ + mz * n;
            double dx = xs[n] - ax, dy = ys[n] - ay, dz = zs[n] - az;
            double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < 1e-9) continue;
            // a point the charge cannot be at on that tick gives an aim far off the pearl: skip it
            if (Math.abs(len - SPEED * n) > CATCH_RADIUS + 0.15) continue;
            best = better(best, replay(toYaw(dx / len, dz / len), toPitch(dy / len),
                    eyeX, eyeY, eyeZ, mx, my, mz, world, xs, ys, zs, ticks));
        }
        if (best != null) return best; // moving: the aimed line is the one with the movement taken out
        return straight; // the straight line is all that catches in the model
    }

    /** The pearl's positions for the next ticks, stopping where a block does. Returns the ticks it really flies. */
    private static int path(Pearl pearl, World world, double[] xs, double[] ys, double[] zs) {
        xs[0] = pearl.x();
        ys[0] = pearl.y();
        zs[0] = pearl.z();
        double vx = pearl.vx(), vy = pearl.vy(), vz = pearl.vz();
        int ticks = 0;
        for (int k = 1; k <= MAX_TICKS; k++) {
            double nvx = vx * PEARL_DRAG;
            double nvy = (vy - PEARL_GRAVITY) * PEARL_DRAG;
            double nvz = vz * PEARL_DRAG;
            double nx = xs[k - 1] + nvx, ny = ys[k - 1] + nvy, nz = zs[k - 1] + nvz;
            if (world.hit(xs[k - 1], ys[k - 1], zs[k - 1], nx, ny, nz) >= 0) break;
            xs[k] = nx;
            ys[k] = ny;
            zs[k] = nz;
            vx = nvx;
            vy = nvy;
            vz = nvz;
            ticks = k;
        }
        return ticks;
    }

    /**
     * Flies the charge from this view and measures how close its moves come to the pearl's own moves.
     *
     * <p>Both projectiles move during a tick, so the closest approach between the two moves is used, not just the
     * distance between their tick ends. The first tick that meets within {@link #CATCH_RADIUS} is the catch, and the
     * pearl's position at the start of that tick is where the teleport puts the thrower ({@code oldPosition}). The
     * plan's miss is the closest the two lines come anywhere on the flight, which is what says whether the line had
     * room to spare; the first meeting itself is always near the radius edge because that is the detection threshold.
     */
    private static Plan replay(float yaw, float pitch, double eyeX, double eyeY, double eyeZ,
                               double mx, double my, double mz, World world,
                               double[] xs, double[] ys, double[] zs, int ticks) {
        double[] look = PearlPhysics.look(yaw, pitch);
        double cvx = look[0] * SPEED + mx;
        double cvy = look[1] * SPEED + my;
        double cvz = look[2] * SPEED + mz;
        double cx = eyeX, cy = eyeY, cz = eyeZ;
        Plan first = null;
        double closest = Double.MAX_VALUE;
        for (int k = 1; k <= ticks; k++) {
            double nx = cx + cvx, ny = cy + cvy, nz = cz + cvz;
            double hit = world.hit(cx, cy, cz, nx, ny, nz);
            double ex = nx, ey = ny, ez = nz;
            if (hit >= 0) {
                ex = cx + (nx - cx) * hit;
                ey = cy + (ny - cy) * hit;
                ez = cz + (nz - cz) * hit;
            }
            double d = segmentDistance(cx, cy, cz, ex, ey, ez,
                    xs[k - 1], ys[k - 1], zs[k - 1], xs[k], ys[k], zs[k]);
            if (first == null && d <= CATCH_RADIUS) first = new Plan(yaw, pitch, k, xs[k - 1], ys[k - 1], zs[k - 1], 0);
            closest = Math.min(closest, d);
            if (hit >= 0) break;
            cx = ex;
            cy = ey;
            cz = ez;
        }
        if (first == null) return null;
        return new Plan(first.yaw(), first.pitch(), first.tick(), first.x(), first.y(), first.z(), closest);
    }

    private static Plan better(Plan best, Plan p) {
        if (p == null) return best;
        if (best == null) return p;
        if (p.miss() < best.miss() - 1e-6) return p;
        // a hair apart: take the one that puts the thrower higher, which is the point of a pearl catch
        if (Math.abs(p.miss() - best.miss()) <= 0.02 && p.y() > best.y() + 1e-9) return p;
        return best;
    }

    private static float toYaw(double ux, double uz) {
        return (float) Math.toDegrees(Math.atan2(-ux, uz));
    }

    private static float toPitch(double uy) {
        return (float) Math.toDegrees(-Math.asin(Math.max(-1, Math.min(1, uy))));
    }

    /**
     * The closest distance between two move segments (the charge's and the pearl's in one tick), after the standard
     * segment-to-segment solution. Both projectiles move during a tick, so a catch can happen between two ticks.
     */
    static double segmentDistance(double p1x, double p1y, double p1z, double q1x, double q1y, double q1z,
                                  double p2x, double p2y, double p2z, double q2x, double q2y, double q2z) {
        double d1x = q1x - p1x, d1y = q1y - p1y, d1z = q1z - p1z;
        double d2x = q2x - p2x, d2y = q2y - p2y, d2z = q2z - p2z;
        double rx = p1x - p2x, ry = p1y - p2y, rz = p1z - p2z;
        double a = d1x * d1x + d1y * d1y + d1z * d1z;
        double e = d2x * d2x + d2y * d2y + d2z * d2z;
        double f = d2x * rx + d2y * ry + d2z * rz;
        double s, t;
        if (a <= 1e-12 && e <= 1e-12) {
            s = 0;
            t = 0;
        } else if (a <= 1e-12) {
            s = 0;
            t = clamp(f / e);
        } else {
            double c = d1x * rx + d1y * ry + d1z * rz;
            if (e <= 1e-12) {
                t = 0;
                s = clamp(-c / a);
            } else {
                double b = d1x * d2x + d1y * d2y + d1z * d2z;
                double denom = a * e - b * b;
                s = denom > 1e-12 ? clamp((b * f - c * e) / denom) : 0;
                t = (b * s + f) / e;
                if (t < 0) {
                    t = 0;
                    s = clamp(-c / a);
                } else if (t > 1) {
                    t = 1;
                    s = clamp((b - c) / a);
                }
            }
        }
        double dx = (p1x + d1x * s) - (p2x + d2x * t);
        double dy = (p1y + d1y * s) - (p2y + d2y * t);
        double dz = (p1z + d1z * s) - (p2z + d2z * t);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
