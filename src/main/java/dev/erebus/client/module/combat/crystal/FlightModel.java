package dev.erebus.client.module.combat.crystal;

/**
 * Vanilla per-tick motion of an entity, with only a floor and no walls: enough for a knocked-up opponent, who flies over
 * open ground in the fights this is used for. The order is vanilla's ({@code travelInAir}, MC LivingEntity.java:2346-2369):
 * the keys' push first, then the move by the velocity, then gravity and drag.
 */
public final class FlightModel {
    /** {@code LivingEntity.DEFAULT_BASE_GRAVITY} (MC LivingEntity.java:169). */
    static final double GRAVITY = 0.08;
    /** Vertical drag in the air. */
    static final double AIR_DRAG_Y = 0.98;
    /** Horizontal drag in the air (friction 1.0 × 0.91). */
    static final double AIR_DRAG_H = 0.91;
    /** Horizontal drag on ordinary ground (block friction 0.6 × 0.91). */
    static final double GROUND_DRAG_H = 0.6 * 0.91;
    /**
     * The keys' push in the air over the push on ordinary ground: a player's flying speed, 0.02 (0.026 sprinting,
     * MC Player.java:1956), over its speed times {@code 0.216 / friction³}, which is the speed itself on friction 0.6
     * (0.1, 0.13 sprinting; MC LivingEntity.java:2581-2583). A fifth either way.
     */
    static final double AIR_INPUT = 0.2;
    /**
     * A steady walk's move over its push: with ground drag 0.546 the velocity settles at {@code 0.546/0.454 ≈ 1.2} pushes,
     * and each move is that plus the push.
     */
    static final double WALK_MOVE_PER_INPUT = 1 + GROUND_DRAG_H / (1 - GROUND_DRAG_H);

    private FlightModel() {
    }

    /** Where a body can stand. */
    public interface Floor {
        /**
         * Top y of the highest collision box at or below {@code y + 1e-3} in the block column at (x, z), searched 6 blocks
         * down; {@link Double#NEGATIVE_INFINITY} when none.
         */
        double below(double x, double y, double z);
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
        double in = s.onGround() ? 1 : AIR_INPUT;
        double vx = s.vx + ix * in, vz = s.vz + iz * in;
        double nx = s.x + vx, nz = s.z + vz, ny = s.y + s.vy;
        double vy = s.vy;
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
