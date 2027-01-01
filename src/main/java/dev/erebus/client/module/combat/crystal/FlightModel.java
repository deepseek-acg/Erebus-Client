package dev.erebus.client.module.combat.crystal;

/**
 * Vanilla per-tick motion of an entity, with a floor and walls: a knocked-up opponent in the open flies on, one in a
 * hole is knocked into its side and stays in it. The order is vanilla's ({@code travelInAir}, MC LivingEntity.java:2346-2369):
 * the keys' push first, then the move by the velocity (up or down first, then sideways, as {@code Entity.move} resolves
 * it), then gravity and drag.
 */
public final class FlightModel {
    /** {@code LivingEntity.DEFAULT_BASE_GRAVITY} (MC LivingEntity.java:169). */
    public static final double GRAVITY = 0.08;
    /** Vertical drag in the air. */
    public static final double AIR_DRAG_Y = 0.98;
    /** Horizontal drag in the air (friction 1.0 × 0.91). */
    public static final double AIR_DRAG_H = 0.91;
    /** Horizontal drag on ordinary ground (block friction 0.6 × 0.91). */
    public static final double GROUND_DRAG_H = 0.6 * 0.91;
    /**
     * The keys' push in the air over the push on ordinary ground: a player's flying speed, 0.02 (0.026 sprinting,
     * MC Player.java:1956), over its speed times {@code 0.216 / friction³}, which is the speed itself on friction 0.6
     * (0.1, 0.13 sprinting; MC LivingEntity.java:2581-2583). A fifth either way.
     */
    public static final double AIR_INPUT = 0.2;
    /**
     * A steady walk's move over its push: with ground drag 0.546 the velocity settles at {@code 0.546/0.454 ≈ 1.2} pushes,
     * and each move is that plus the push.
     */
    static final double WALK_MOVE_PER_INPUT = 1 + GROUND_DRAG_H / (1 - GROUND_DRAG_H);

    /** A player's step height, the {@code STEP_HEIGHT} attribute's default: the drop a sneaking player may take. */
    static final double STEP_HEIGHT = 0.6;
    /** How much {@code maybeBackOffFromEdge} takes off a sneaking player's move per try (MC Player.java:894). */
    private static final double BACK_OFF = 0.05;

    private FlightModel() {
    }

    /** Whether someone {@code height} blocks up and moving up at {@code speed} is in the air after {@code ticks}. */
    public static boolean staysUp(double height, double speed, int ticks) {
        for (int i = 0; i < ticks; i++) {
            height += speed;
            speed = (speed - GRAVITY) * AIR_DRAG_Y;
            if (height <= 0) return false;
        }
        return true;
    }

    /** Where a body can stand. */
    public interface Floor {
        /**
         * Top y of the highest collision box at or below {@code y + 1e-3} in the block column at (x, z), searched 6 blocks
         * down; {@link Double#NEGATIVE_INFINITY} when none.
         */
        double below(double x, double y, double z);

        /**
         * How much of a sideways move {@code (dx, dz)} a standing player's body (0.6 wide, 1.8 tall) with its feet at
         * {@code (x, y, z)} makes before blocks stop it: {@code {dx', dz'}}, each axis cut where a block side is met, the
         * longer axis first, as {@code Entity.collideWithShapes} does. The whole move by default: open ground.
         */
        default double[] slide(double x, double y, double z, double dx, double dz) {
            return new double[]{dx, dz};
        }
    }

    /** Feet position, the velocity the next move uses, and whether the body stands on the ground. */
    public record State(double x, double y, double z, double vx, double vy, double vz, boolean onGround) {
    }

    /**
     * One tick: move by v (landing: y = floor, vy = 0, onGround), then {@code vy = (vy − 0.08)·0.98} in the air, and
     * horizontal drag picked from the ground state <i>before</i> the move, as {@code travelInAir} reads its friction before
     * moving (MC LivingEntity.java:2348-2349, applied at :2367): {@code ·0.546} (friction 0.6 × 0.91) when the step starts
     * on the ground, so on a take-off tick, and {@code ·0.91} when it starts in the air, so on a landing tick. A body on the
     * ground keeps vy = 0 rather than vanilla's −0.0784 per tick, which the collision cancels anyway.
     */
    public static State step(State s, Floor floor) {
        return step(s, floor, 0, 0);
    }

    /**
     * {@link #step} with the keys held: {@code (ix, iz)} is their push on ordinary ground, added to the velocity before
     * the move (a fifth of it when the step starts in the air, {@link #AIR_INPUT}).
     */
    public static State step(State s, Floor floor, double ix, double iz) {
        return step(s, floor, ix, iz, false);
    }

    /**
     * {@link #step(State, Floor, double, double)} for a body that may hold sneak: with {@code edgeGuard} a move that
     * starts on the ground and is not upwards is backed off the edge as vanilla does for a sneaking player
     * ({@link #backOffFromEdge}). Only the move is cut, not the velocity: {@code Entity.move} zeroes an axis only when
     * the backed-off move then collides (MC Entity.java:727, 749-775).
     */
    public static State step(State s, Floor floor, double ix, double iz, boolean edgeGuard) {
        double in = s.onGround() ? 1 : AIR_INPUT;
        double vx = s.vx + ix * in, vz = s.vz + iz * in;
        double vy = s.vy;
        // the game moves up or down first and sideways from there: a wall is met at the height the body has after the
        // vertical part (risen, or fallen as far as the floor under it lets it). A blocked axis stops dead, as
        // Entity.move zeroes it (MC Entity.java:775): knocked into the side of a hole, a body stays in the hole
        double sideY = vy > 0 ? s.y + vy : Math.max(s.y + vy, floor.below(s.x, s.y, s.z));
        double mx = vx, mz = vz;
        if (edgeGuard && s.onGround() && vy <= 0) {
            double[] kept = backOffFromEdge(s, floor, vx, vz);
            mx = kept[0];
            mz = kept[1];
        }
        double[] side = floor.slide(s.x, sideY, s.z, mx, mz);
        if (side[0] != mx) vx = 0;
        if (side[1] != mz) vz = 0;
        double nx = s.x + side[0], nz = s.z + side[1], ny = s.y + vy;
        boolean ground = false;
        if (vy <= 0) {
            // the floor under the start height: a fall can't pass through a block it started above
            double top = floor.below(nx, s.y, nz);
            if (ny <= top) {
                ny = top;
                vy = 0;
                ground = true;
            }
        }
        double h = s.onGround() ? GROUND_DRAG_H : AIR_DRAG_H;
        if (ground) return new State(nx, ny, nz, vx * h, 0, vz * h, true);
        return new State(nx, ny, nz, vx * h, (vy - GRAVITY) * AIR_DRAG_Y, vz * h, false);
    }

    /**
     * The sideways move {@code (dx, dz)} cut as {@code Player.maybeBackOffFromEdge} cuts a sneaking player's (MC
     * Player.java:885-932): each axis alone, then both together, loses {@link #BACK_OFF} at a time (and goes to 0
     * within one step of it) while the footprint moved by it would have no ground within {@link #STEP_HEIGHT} below.
     */
    static double[] backOffFromEdge(State s, Floor floor, double dx, double dz) {
        double sx = Math.signum(dx) * BACK_OFF, sz = Math.signum(dz) * BACK_OFF;
        while (dx != 0 && canFall(s, floor, dx, 0)) {
            if (Math.abs(dx) <= BACK_OFF) {
                dx = 0;
                break;
            }
            dx -= sx;
        }
        while (dz != 0 && canFall(s, floor, 0, dz)) {
            if (Math.abs(dz) <= BACK_OFF) {
                dz = 0;
                break;
            }
            dz -= sz;
        }
        while (dx != 0 && dz != 0 && canFall(s, floor, dx, dz)) {
            dx = Math.abs(dx) <= BACK_OFF ? 0 : dx - sx;
            dz = Math.abs(dz) <= BACK_OFF ? 0 : dz - sz;
        }
        return new double[]{dx, dz};
    }

    /** Vanilla's {@code canFallAtLeast}: no block top within the step height under the footprint moved by (dx, dz). */
    private static boolean canFall(State s, Floor floor, double dx, double dz) {
        return floor.below(s.x + dx, s.y, s.z + dz) < s.y - STEP_HEIGHT - 1e-7;
    }

    /** {@link #step} repeated {@code ticks} times (none for 0 or less). */
    public static State advance(State s, int ticks, Floor floor) {
        return advance(s, ticks, floor, 0, 0);
    }

    /** {@link #step} with the keys held, repeated {@code ticks} times. */
    public static State advance(State s, int ticks, Floor floor, double ix, double iz) {
        for (int i = 0; i < ticks; i++) s = step(s, floor, ix, iz);
        return s;
    }
}
