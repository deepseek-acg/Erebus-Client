package dev.erebus.client.module.combat.bow;

/**
 * Arrow (and trident) ballistics including the shooter's own motion, as pure math.
 *
 * <p>Per tick the game moves the projectile by its velocity first, then scales the velocity by 0.99 and subtracts
 * 0.05 from its y. {@link #at} uses that order. Drag is linear and gravity does not depend on velocity, so launching
 * with {@code u + s} follows the path of {@code u} plus {@code s} times the drag sum {@code G(t)}; {@link #aim}
 * solves the still-shooter arc for the target shifted by that drift and iterates, because {@code G} depends on the
 * flight time.
 */
public final class ArrowFlight {
    /** Velocity kept each tick. */
    public static final double DRAG = 0.99;
    /** Downward velocity added each tick. */
    public static final double GRAVITY = 0.05;

    private static final int MAX_TICKS = 200;
    private static final double MIN_PITCH = -60, MAX_PITCH = 45; // degrees, positive up (as AimAssist's solver)

    /** Where to look (degrees, yaw 0 = +z, pitch positive = down) and how long the shot flies (fractional ticks). */
    public record Shot(double yaw, double pitch, double ticks) {
    }

    private ArrowFlight() {
    }

    /**
     * The flat (lower) arc that brings the projectile from the origin to (dx, dy, dz) when the shooter's motion
     * (sx, sy, sz) is added at launch, or null when the target is out of reach.
     */
    public static Shot aim(double dx, double dy, double dz, double speed, double sx, double sy, double sz) {
        double t = 0;
        double[] arc = null;
        double tx = dx, ty = dy, tz = dz;
        for (int i = 0; i < 8; i++) {
            double g = drift(t);
            tx = dx - sx * g;
            ty = dy - sy * g;
            tz = dz - sz * g;
            arc = flat(Math.hypot(tx, tz), ty, speed);
            if (arc == null) return null;
            double moved = Math.abs(arc[1] - t);
            t = arc[1];
            if (moved < 1e-9) break;
        }
        double yaw = Math.toDegrees(Math.atan2(-tx, tz));
        return new Shot(yaw, -arc[0], t);
    }

    /**
     * Position after {@code ticks} (linear between whole ticks) for a shot at the given look angles and launch
     * speed, with the shooter's motion added to the launch velocity.
     */
    public static double[] at(double yaw, double pitch, double speed, double sx, double sy, double sz, double ticks) {
        double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
        double vx = -Math.sin(yr) * Math.cos(pr) * speed + sx;
        double vy = -Math.sin(pr) * speed + sy;
        double vz = Math.cos(yr) * Math.cos(pr) * speed + sz;
        double x = 0, y = 0, z = 0;
        int whole = (int) Math.floor(ticks);
        for (int i = 0; i < whole; i++) {
            x += vx;
            y += vy;
            z += vz;
            vx *= DRAG;
            vy = vy * DRAG - GRAVITY;
            vz *= DRAG;
        }
        double f = ticks - whole;
        return new double[]{x + vx * f, y + vy * f, z + vz * f};
    }

    /** Sum of the drag factors over {@code t} ticks: how far one block-per-tick of launch velocity carries. */
    private static double drift(double t) {
        int whole = (int) Math.floor(t);
        double sum = (1 - Math.pow(DRAG, whole)) / (1 - DRAG);
        return sum + Math.pow(DRAG, whole) * (t - whole);
    }

    /** Bisection over pitch for the lower arc: {angle up in degrees, ticks}, or null when out of reach. */
    private static double[] flat(double dist, double dy, double speed) {
        double lo = MIN_PITCH, hi = MAX_PITCH;
        double[] top = flight(hi, speed, dist);
        if (top == null || top[0] < dy) return null; // out of reach even at the steepest pitch
        double[] res = null;
        for (int i = 0; i < 40; i++) {
            double mid = (lo + hi) / 2;
            double[] r = flight(mid, speed, dist);
            if (r == null || r[0] < dy) lo = mid;
            else {
                hi = mid;
                res = r;
            }
        }
        return res == null ? null : new double[]{hi, res[1]};
    }

    /** Height and time when a shot at {@code angle} degrees up has covered {@code dist} sideways, or null. */
    private static double[] flight(double angle, double speed, double dist) {
        double a = Math.toRadians(angle);
        double vx = Math.cos(a) * speed, vy = Math.sin(a) * speed, x = 0, y = 0;
        for (int tick = 1; tick <= MAX_TICKS; tick++) {
            double nx = x + vx, ny = y + vy;
            if (nx >= dist) {
                double f = nx > x ? (dist - x) / (nx - x) : 0;
                return new double[]{y + (ny - y) * f, tick - 1 + f};
            }
            x = nx;
            y = ny;
            vx *= DRAG;
            vy = vy * DRAG - GRAVITY;
            if (vx < 1e-3) return null;
        }
        return null;
    }
}
