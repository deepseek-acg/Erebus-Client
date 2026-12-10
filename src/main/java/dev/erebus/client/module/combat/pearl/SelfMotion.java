package dev.erebus.client.module.combat.pearl;

/**
 * Your own movement over the next few ticks, as the game will make it from your velocity and the keys you hold.
 *
 * <p>Auto Pearl Catch needs it because both throws pick up the movement the server last accepted from you, and the
 * charge leaves from where you will be a few ticks after the pearl. Assuming you keep your current speed misses
 * whenever it changes: a sprint still picking up (0.15 to 0.28 blocks a tick over about five ticks), letting go of the
 * keys (a stop sheds 45% of the speed a tick on the ground), a jump, or a landing.
 *
 * <p>One tick, as {@code LivingEntity.aiStep}, {@code jumpFromGround} and {@code travelInAir} make it (1.21.11):
 * <ol>
 *   <li>A held jump on the ground sets the vertical speed to the jump power, and a sprint adds 0.2 along the yaw.</li>
 *   <li>The input ({@code LocalPlayer.modifyInput}: ×0.98, then stretched to the unit square for diagonals) is
 *       turned by the yaw and added at {@code speed · 0.216 / friction³} on the ground (the movement speed itself on an
 *       ordinary block) or the air speed in the air (0.02, sprinting 0.026).</li>
 *   <li>The move, cut short by blocks; an axis that hit something loses its speed, and a blocked fall lands you.</li>
 *   <li>Gravity, then drag: vertical {@code (vy − gravity) · 0.98}, horizontal × {@code friction · 0.91} (0.546 on an
 *       ordinary block, 0.91 in the air).</li>
 * </ol>
 * Water, ladders, levitation, elytra, riding, stepping up a block and the speed of soul sand or honey are not
 * modelled. Nothing here reads the game: the blocks are asked
 * through {@link Collide}, so it can be tested on its own.
 */
public final class SelfMotion {
    private SelfMotion() {
    }

    /** The blocks: how much of the move {@code (dx, dy, dz)} a body with its feet at {@code (x, y, z)} can make. */
    public interface Collide {
        double[] move(double x, double y, double z, double dx, double dy, double dz);
    }

    /** Open air everywhere: nothing stops a move. */
    public static final Collide AIR = (x, y, z, dx, dy, dz) -> new double[]{dx, dy, dz};

    /**
     * What you are doing with the keys, held as they are now.
     *
     * @param forward    forward minus back, −1..1 (the move vector's y)
     * @param strafe     left minus right, −1..1 (the move vector's x)
     * @param scale      what slows the keys: 0.3 sneaking, 0.2 using an item, 1 otherwise
     * @param yaw        the yaw the keys walk along
     * @param speed      the movement speed attribute (0.1 walking, 0.13 sprinting)
     * @param airSpeed   the speed the keys add in the air (0.02, sprinting 0.026)
     * @param friction   the friction of the block you stand on (0.6 for most, 0.98 ice)
     * @param jump       whether jump is held
     * @param sprinting  whether you sprint (a sprint jump adds 0.2 along the yaw)
     * @param jumpPower  the jump's vertical speed (0.42, more with Jump Boost)
     * @param gravity    the pull a tick (0.08)
     */
    public record Input(double forward, double strafe, double scale, float yaw, double speed, double airSpeed,
                        double friction, boolean jump, boolean sprinting, double jumpPower, double gravity) {
        /** Standing still, no keys: what a stop looks like. */
        public Input released() {
            return new Input(0, 0, scale, yaw, speed, airSpeed, friction, false, false, jumpPower, gravity);
        }
    }

    /**
     * Your feet and your velocity, as at the start of a tick (the velocity the game carries into its next move).
     *
     * @param mx the move this state's tick made (the server's known movement for a throw made now), x
     * @param my the same, vertically
     * @param mz the same
     */
    public record State(double x, double y, double z, double vx, double vy, double vz, boolean onGround,
                        double mx, double my, double mz) {
    }

    /** The state after one more tick of these keys. */
    public static State step(State s, Input in, Collide blocks) {
        double vx = s.vx(), vy = s.vy(), vz = s.vz();
        float rad = in.yaw() * (float) (Math.PI / 180.0);
        double sin = Math.sin(rad), cos = Math.cos(rad);
        if (in.jump() && s.onGround()) {
            vy = Math.max(in.jumpPower(), vy);
            if (in.sprinting()) {
                vx += -sin * 0.2;
                vz += cos * 0.2;
            }
        }
        double f = s.onGround() ? in.friction() : 1.0;
        double accel = s.onGround() ? in.speed() * (0.21600002 / (f * f * f)) : in.airSpeed();
        double[] key = keys(in.strafe(), in.forward(), in.scale());
        double kx = key[0], kz = key[1];
        double len2 = kx * kx + kz * kz;
        if (len2 >= 1e-7) {
            if (len2 > 1) {
                double l = Math.sqrt(len2);
                kx /= l;
                kz /= l;
            }
            kx *= accel;
            kz *= accel;
            vx += kx * cos - kz * sin;
            vz += kz * cos + kx * sin;
        }
        double[] moved = blocks.move(s.x(), s.y(), s.z(), vx, vy, vz);
        boolean landed = vy < 0 && moved[1] > vy + 1e-7;
        if (Math.abs(moved[0] - vx) > 1e-7) vx = 0;
        if (Math.abs(moved[2] - vz) > 1e-7) vz = 0;
        if (Math.abs(moved[1] - vy) > 1e-7) vy = 0;
        vy = (vy - in.gravity()) * 0.98;
        double drag = f * 0.91;
        vx *= drag;
        vz *= drag;
        return new State(s.x() + moved[0], s.y() + moved[1], s.z() + moved[2], vx, vy, vz, landed,
                moved[0], moved[1], moved[2]);
    }

    /** The state {@code ticks} ticks on. */
    public static State after(State s, Input in, Collide blocks, int ticks) {
        for (int i = 0; i < ticks; i++) s = step(s, in, blocks);
        return s;
    }

    /**
     * The keys as {@code LocalPlayer.modifyInput} hands them to the move: the unit move vector × 0.98 and the slow-down,
     * then stretched so a diagonal reaches the corner of the unit square (a diagonal walks a little faster).
     */
    static double[] keys(double strafe, double forward, double scale) {
        double l = Math.hypot(strafe, forward);
        if (l < 1e-9) return new double[]{0, 0};
        double ux = strafe / l, uz = forward / l;
        double f = 0.98 * scale;
        double ax = Math.abs(ux), az = Math.abs(uz);
        double r = az > ax ? ax / az : az / ax;
        double h = Math.min(f * Math.sqrt(1 + r * r), 1);
        return new double[]{ux * h, uz * h};
    }
}
