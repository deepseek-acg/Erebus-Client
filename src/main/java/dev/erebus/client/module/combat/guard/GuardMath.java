package dev.erebus.client.module.combat.guard;

/**
 * The geometry of Crystal Guard's shield, with no game state, so it can be tested on its own.
 *
 * <p>A raised shield (1.21.11 {@code LivingEntity.applyItemBlocking}, {@code BlocksAttacks.DamageReduction}) takes
 * the whole of an explosion when the angle between the holder's horizontal view (from the head yaw, pitch ignored)
 * and the horizontal direction from their feet to the damage source is at most 90°. For a crystal the source is the
 * crystal's position. It only starts blocking {@link #RAISE_TICKS} ticks after the use began.
 */
public final class GuardMath {
    /** The shield's {@code block_delay_seconds} (0.25) in ticks. */
    public static final int RAISE_TICKS = 5;
    /** The shield's {@code horizontal_blocking_angle}. */
    public static final double BLOCK_ANGLE = 90;

    private GuardMath() {
    }

    /** The yaw (degrees, Minecraft convention: 0 = +z, 90 = −x) that looks along (dx, dz). */
    public static float yawTo(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** The angle (degrees, 0..180) between the view at {@code yaw} and the horizontal direction (dx, dz). */
    public static double angleOff(float yaw, double dx, double dz) {
        double len = Math.hypot(dx, dz);
        if (len < 1e-9) return 90; // straight above or below the feet: the server's normalised zero vector gives a dot of 0
        double r = Math.toRadians(yaw);
        double vx = -Math.sin(r), vz = Math.cos(r);
        double dot = (vx * dx + vz * dz) / len;
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, dot))));
    }

    /** Whether a shield held at {@code yaw} blocks a blast from (dx, dz), keeping {@code margin} degrees inside the limit. */
    public static boolean covers(float yaw, double dx, double dz, double margin) {
        if (Math.hypot(dx, dz) < 1e-9) return true; // 90° exactly, which the server's check lets through whatever the yaw
        return angleOff(yaw, dx, dz) <= BLOCK_ANGLE - margin;
    }

    /**
     * The yaw to hold a shield at against several blasts: the one that covers the most damage (each blast weighted by
     * its damage), keeping {@code margin} inside the limit; of those, the one nearest to {@code currentYaw}, so the
     * camera turns as little as it can. {@code dirs} holds (dx, dz) pairs, {@code weights} one damage per pair.
     */
    public static float bestYaw(double[] dirs, double[] weights, float currentYaw, double margin) {
        int n = weights.length;
        if (n == 0) return currentYaw;
        // the best yaws sit where a blast enters or leaves the covered arc, or on a blast itself; trying the current
        // yaw, every blast's own yaw and both arc edges of every blast finds the optimum among them
        float[] candidates = new float[1 + n * 3];
        int c = 0;
        candidates[c++] = currentYaw;
        double half = BLOCK_ANGLE - margin;
        for (int i = 0; i < n; i++) {
            float y = yawTo(dirs[i * 2], dirs[i * 2 + 1]);
            candidates[c++] = y;
            candidates[c++] = (float) (y - half + 0.5);
            candidates[c++] = (float) (y + half - 0.5);
        }
        float best = currentYaw;
        double bestCovered = -1, bestTurn = Double.MAX_VALUE;
        for (float y : candidates) {
            double covered = 0;
            for (int i = 0; i < n; i++) if (covers(y, dirs[i * 2], dirs[i * 2 + 1], margin)) covered += weights[i];
            double turn = Math.abs(wrap(y - currentYaw));
            if (covered > bestCovered + 1e-6 || Math.abs(covered - bestCovered) <= 1e-6 && turn < bestTurn) {
                best = y;
                bestCovered = covered;
                bestTurn = turn;
            }
        }
        return best;
    }

    /** {@code deg} wrapped into −180..180. */
    public static double wrap(double deg) {
        double d = deg % 360;
        if (d >= 180) d -= 360;
        if (d < -180) d += 360;
        return d;
    }
}
