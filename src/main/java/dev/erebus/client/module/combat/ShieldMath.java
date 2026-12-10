package dev.erebus.client.module.combat;

/**
 * The arithmetic behind Auto Shield: when someone's mace (or elytra) dive reaches you, how far they will have fallen by
 * then, how early a shield has to go up, and whether it faces them. Kept apart from the module so it can be tested.
 *
 * <p>The rules it follows are vanilla's (1.21.11):
 * <ul>
 * <li>a shield blocks only once it has been in use for {@link #BLOCK_DELAY} ticks ({@code BlocksAttacks} block delay
 * 0.25 s, {@code LivingEntity.getItemBlockingWith});</li>
 * <li>it blocks a hit whose source is at most 90 degrees to the side of where you face, measured flat ({@code
 * LivingEntity.applyItemBlocking}): pitch doesn't matter, and someone straight above is always in front;</li>
 * <li>a mace smashes when the attacker has fallen more than {@link #SMASH_FALL} blocks and isn't gliding ({@code
 * MaceItem.canSmashAttack}). Falling adds to the fall distance and going up leaves it ({@code Entity.checkFallDamage});
 * while gliding it is held at 1 unless they dive faster than half a block a tick ({@code
 * Entity.checkFallDistanceAccumulation}); the ground, water and ladders reset it;</li>
 * <li>a mace doesn't disable a shield (its weapon component has no blocking disable), so a raised shield takes the
 * whole smash.</li>
 * </ul>
 */
public final class ShieldMath {
    /** Ticks a shield has to be held before it blocks. */
    public static final int BLOCK_DELAY = 5;
    /** A mace smashes once the fall is longer than this. */
    public static final double SMASH_FALL = 1.5;
    /** How far an attacker's eye reaches to your hitbox (the player entity interaction range). */
    public static final double REACH = 3.0;
    /**
     * How far behind the server another player is shown: their position is sent every 2 ticks (the player entity's
     * update interval) and moved to over 3 ticks ({@code InterpolationHandler}'s default steps).
     */
    public static final int VIEW_LAG = 3;
    /** Gravity and vertical drag of a player in the air. */
    static final double GRAVITY = 0.08, DRAG = 0.98;
    /** While gliding, a fall slower than this per tick is held at 1 block. */
    static final double GLIDE_FALL_SPEED = -0.5;

    private ShieldMath() {
    }

    /**
     * Where a dive meets you, if it does: the tick it comes into reach, how far they've fallen by then, and where they
     * are from you sideways at that moment (the shield measures its angle from there, not from where they are now).
     */
    public record Contact(int tick, double fall, double dx, double dz) {
    }

    /**
     * Follows an attacker forward until their eye is within {@code reach} of your box, at most {@code horizon} ticks:
     * a faller under gravity with the sideways speed they have, a glider in a straight line. You move on at your own
     * sideways speed. Null when they don't reach you in time, or drop past your feet first (they landed beside you).
     *
     * @param eye  their eye position now
     * @param v    their movement per tick
     * @param fall their fall distance now (see {@link #nextFall})
     * @param box  your hitbox: min x, y, z, max x, y, z
     * @param mv   your sideways movement per tick (x, z)
     */
    public static Contact contact(double[] eye, double[] v, boolean gliding, double fall, double[] box, double[] mv,
                                  double reach, int horizon) {
        double ex = eye[0], ey = eye[1], ez = eye[2];
        double vx = v[0], vy = v[1], vz = v[2];
        double[] b = box.clone();
        double eyeHeight = 1.62;
        for (int k = 0; k <= horizon; k++) {
            if (k > 0) {
                if (!gliding) vy = (vy - GRAVITY) * DRAG;
                ex += vx;
                ey += vy;
                ez += vz;
                fall = nextFall(fall, vy, gliding);
                b[0] += mv[0];
                b[3] += mv[0];
                b[2] += mv[1];
                b[5] += mv[1];
            }
            if (distanceToBox(ex, ey, ez, b) <= reach) {
                return new Contact(k, fall, ex - (b[0] + b[3]) / 2, ez - (b[2] + b[5]) / 2);
            }
            if (ey - eyeHeight < b[1] - 2) return null; // their feet went well below yours: they came down somewhere else
        }
        return null;
    }

    /**
     * The fall distance after one tick of moving {@code dy} blocks up (positive) or down, vanilla's rules: a fall adds
     * to it, going up leaves it, and a glide slower than half a block a tick holds it at 1.
     */
    public static double nextFall(double fall, double dy, boolean gliding) {
        if (dy < 0) fall -= dy;
        if (gliding && dy > GLIDE_FALL_SPEED && fall > 1) fall = 1;
        return fall;
    }

    /** Distance from a point to the nearest point of a box (min x, y, z, max x, y, z); 0 inside it. */
    public static double distanceToBox(double x, double y, double z, double[] b) {
        double dx = Math.max(Math.max(b[0] - x, 0), x - b[3]);
        double dy = Math.max(Math.max(b[1] - y, 0), y - b[4]);
        double dz = Math.max(Math.max(b[2] - z, 0), z - b[5]);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * How many ticks before a hit (as you see it coming) the shield has to start going up: the block delay, the round
     * trip (what you see of them is late by half your ping, and your use key reaches the server late by the other
     * half), how far behind their shown position is ({@link #VIEW_LAG}), one tick for the use key to be read, and the
     * extra margin set.
     */
    public static int lead(int pingTicks, int extra) {
        return BLOCK_DELAY + Math.max(0, pingTicks) + VIEW_LAG + 1 + Math.max(0, extra);
    }

    /**
     * The angle in degrees between where you face (yaw only) and someone at ({@code dx}, {@code dz}) from you, the way
     * a shield measures it: someone straight above (no sideways offset) is at 90, which the shield still blocks.
     */
    public static double offAngle(float yaw, double dx, double dz) {
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0E-5) return 90;
        double r = Math.toRadians(yaw);
        // the game's view vector at pitch 0: (-sin yaw, 0, cos yaw)
        double dot = (-Math.sin(r) * dx + Math.cos(r) * dz) / len;
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, dot))));
    }

    /** Whether a shield held at {@code yaw} takes a hit from ({@code dx}, {@code dz}): at most 90 degrees off. */
    public static boolean faces(float yaw, double dx, double dz) {
        return offAngle(yaw, dx, dz) <= 90;
    }

    /** The yaw that faces someone at ({@code dx}, {@code dz}) from you. */
    public static float yawTo(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }
}
