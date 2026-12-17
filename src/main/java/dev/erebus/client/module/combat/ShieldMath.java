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
 * LivingEntity.applyItemBlocking}): pitch doesn't matter, and only someone exactly overhead is in front whichever
 * way you face; a tenth of a block to one side and that side decides it;</li>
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
    /** What's left of a player's sideways speed after a tick in the air. */
    static final double AIR_DRAG = 0.91;
    /**
     * The sideways speed a player keeps up in the air by holding their keys (a sprint's air push of 0.026 a tick against
     * the drag). Faster than this they were thrown (a lunge, a wind charge, knockback) and slow down tick by tick.
     */
    static final double AIR_CRUISE = 0.29;
    /** How hard a spear's Lunge pushes, per level, in blocks a tick, flat along where they face ({@code Enchantments}). */
    public static final double LUNGE_PER_LEVEL = 0.458;
    /** While gliding, a fall slower than this per tick is held at 1 block. */
    static final double GLIDE_FALL_SPEED = -0.5;

    private ShieldMath() {
    }

    /** Where someone would land: the top of the ground below a point, or minus infinity for none known. */
    @FunctionalInterface
    public interface Floor {
        /** No ground anywhere: they fall until they pass below you. */
        Floor NONE = (x, z, fromY, toY) -> Double.NEGATIVE_INFINITY;

        /**
         * The highest surface in the column at ({@code x}, {@code z}) between {@code toY} and {@code fromY} (feet going
         * down through that stretch this tick), or minus infinity for none.
         */
        double below(double x, double z, double fromY, double toY);
    }

    /** {@link #contact(double[], double[], boolean, double, double[], double[], double, int, Floor)} over no ground. */
    public static Contact contact(double[] eye, double[] v, boolean gliding, double fall, double[] box, double[] mv,
                                  double reach, int horizon) {
        return contact(eye, v, gliding, fall, box, mv, reach, horizon, Floor.NONE);
    }

    /**
     * Where a dive meets you, if it does: the tick it comes into reach, how far they've fallen by then, where they are
     * from you sideways at that moment (the shield measures its angle from there, not from where they are now), and the
     * way to face so the shield covers every tick they could swing from ({@link #coverYaw}).
     */
    public record Contact(int tick, double fall, double dx, double dz, double aimDx, double aimDz) {
        /** The yaw that faces the whole window they can hit you in. */
        public float coverYaw() {
            return yawTo(aimDx, aimDz);
        }
    }

    /**
     * Below this sideways distance someone is all but overhead, and which side they are on swings from tick to tick (a
     * tenth of a block of drift flips it): such a tick counts for less when choosing the way to face.
     */
    static final double OVERHEAD = 0.3;

    /**
     * Follows an attacker forward until their eye is within {@code reach} of your box, at most {@code horizon} ticks:
     * a faller under gravity with the sideways speed they have, a glider in a straight line. You move on at your own
     * sideways speed. Null when they don't reach you in time, land on the {@code floor} first, or drop past your feet
     * (they came down beside you). The ground matters for a jump: played forward through it, a hop on flat ground
     * "falls" on below it and looks like a smash.
     *
     * <p>They don't have to swing on the first tick in reach: a mace hits harder the further they fall, so they may wait
     * until they are right on you. The dive is followed on through every tick they stay in reach above your feet while
     * still closing in, and the way to face is the average direction to them over those ticks, so the shield's 90
     * degrees each side covers them whichever tick they pick (and has the most room left for the lag in where they
     * really are).
     *
     * @param eye  their eye position now
     * @param v    their movement per tick
     * @param fall their fall distance now (see {@link #nextFall})
     * @param box  your hitbox: min x, y, z, max x, y, z
     * @param mv   your sideways movement per tick (x, z)
     * @param floor the ground under them
     */
    public static Contact contact(double[] eye, double[] v, boolean gliding, double fall, double[] box, double[] mv,
                                  double reach, int horizon, Floor floor) {
        double ex = eye[0], ey = eye[1], ez = eye[2];
        double vx = v[0], vy = v[1], vz = v[2];
        double[] b = box.clone();
        double eyeHeight = 1.62;
        for (int k = 0; k <= horizon; k++) {
            if (k > 0) {
                if (!gliding) {
                    vy = (vy - GRAVITY) * DRAG;
                    double[] h = airStep(vx, vz);
                    vx = h[0];
                    vz = h[1];
                }
                double feet = ey - eyeHeight;
                ex += vx;
                ey += vy;
                ez += vz;
                if (vy < 0 && ey - eyeHeight <= floor.below(ex, ez, feet, ey - eyeHeight)) return null; // landed short of you
                fall = nextFall(fall, vy, gliding);
                b[0] += mv[0];
                b[3] += mv[0];
                b[2] += mv[1];
                b[5] += mv[1];
            }
            if (distanceToBox(ex, ey, ez, b) <= reach) {
                double dx = ex - (b[0] + b[3]) / 2, dz = ez - (b[2] + b[5]) / 2;
                double[] aim = {0, 0};
                // the rest of the window: on while they stay in reach, haven't come down to your feet (landed, no smash)
                // and are still closing in. Past their nearest point (a lunge or a glide carries them over and beyond)
                // they have had their swing: counting the ticks behind you would turn the shield away from where they
                // come in.
                double nearest = Double.MAX_VALUE;
                for (int j = k; j <= horizon; j++) {
                    if (j > k) {
                        if (!gliding) {
                            vy = (vy - GRAVITY) * DRAG;
                            double[] h = airStep(vx, vz);
                            vx = h[0];
                            vz = h[1];
                        }
                        double feet = ey - eyeHeight;
                        ex += vx;
                        ey += vy;
                        ez += vz;
                        b[0] += mv[0];
                        b[3] += mv[0];
                        b[2] += mv[1];
                        b[5] += mv[1];
                        if (ey - eyeHeight <= b[1] || distanceToBox(ex, ey, ez, b) > reach) break;
                        if (vy < 0 && ey - eyeHeight <= floor.below(ex, ez, feet, ey - eyeHeight)) break;
                    }
                    double ax = ex - (b[0] + b[3]) / 2, az = ez - (b[2] + b[5]) / 2;
                    double flat = Math.sqrt(ax * ax + az * az);
                    if (flat > nearest + 1.0E-6) break;
                    nearest = flat;
                    addDirection(aim, ax, az);
                }
                if (aim[0] * aim[0] + aim[1] * aim[1] < 1.0E-12) { // straight down the middle: any way works, theirs now
                    aim[0] = dx;
                    aim[1] = dz;
                }
                return new Contact(k, fall, dx, dz, aim[0], aim[1]);
            }
            if (ey - eyeHeight < b[1] - 2) return null; // their feet went well below yours: they came down somewhere else
        }
        return null;
    }

    /**
     * A tick of sideways speed in the air: kept up to what air control holds ({@link #AIR_CRUISE}), and above it slowing by
     * the air's drag, so a lunge or a wind charge's throw is followed as the burst that it is rather than a straight line
     * on to the horizon.
     */
    static double[] airStep(double vx, double vz) {
        double h = Math.sqrt(vx * vx + vz * vz);
        if (h <= AIR_CRUISE) return new double[]{vx, vz};
        double f = Math.max(AIR_CRUISE, h * AIR_DRAG) / h;
        return new double[]{vx * f, vz * f};
    }

    /**
     * Their movement if they jabbed a Lunge spear at you this tick: the push added flat, towards you (a lunge goes where
     * they face, and they would face you for it).
     *
     * @param eye    their eye position
     * @param v      their movement per tick
     * @param target the point they would lunge at
     */
    public static double[] lunge(double[] eye, double[] v, double[] target, int level) {
        double dx = target[0] - eye[0], dz = target[2] - eye[2];
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0E-6 || level <= 0) return v.clone();
        double push = LUNGE_PER_LEVEL * level / len;
        return new double[]{v[0] + dx * push, v[1], v[2] + dz * push};
    }

    /**
     * Their movement if they turned their glide straight at you this tick, keeping their speed: an elytra turns as fast
     * as they move the mouse, so a flyer heading past you can be on you a few ticks later.
     */
    public static double[] glideAt(double[] eye, double[] v, double[] target) {
        double dx = target[0] - eye[0], dy = target[1] - eye[1], dz = target[2] - eye[2];
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double speed = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (len < 1.0E-6) return v.clone();
        return new double[]{dx / len * speed, dy / len * speed, dz / len * speed};
    }

    /** The angle in degrees between a movement and the way to a target from {@code eye}; 180 for no movement. */
    public static double headingOff(double[] eye, double[] v, double[] target) {
        double dx = target[0] - eye[0], dy = target[1] - eye[1], dz = target[2] - eye[2];
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double speed = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (len < 1.0E-6 || speed < 1.0E-6) return 180;
        double dot = (v[0] * dx + v[1] * dy + v[2] * dz) / (len * speed);
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, dot))));
    }

    /** Adds the direction to someone at ({@code dx}, {@code dz}), one unit long, shorter when they are nearly overhead. */
    private static void addDirection(double[] sum, double dx, double dz) {
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0E-9) return;
        double w = 1 / Math.max(len, OVERHEAD);
        sum[0] += dx * w;
        sum[1] += dz * w;
    }

    /** The pitch that looks from an eye at height {@code dy} below a point {@code horizontal} blocks away. */
    public static float pitchTo(double dy, double horizontal) {
        return (float) -Math.toDegrees(Math.atan2(dy, horizontal));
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
