package dev.erebus.client.module.combat.crystal;

/**
 * Vanilla per-tick motion of an entity with no input, with only a floor and no walls: enough for a knocked-up opponent,
 * who flies over open ground in the fights this is used for. The order is vanilla's ({@code travelInAir},
 * MC LivingEntity.java:2346-2369): move by the velocity first, then apply gravity and drag.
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
        double nx = s.x + s.vx, nz = s.z + s.vz, ny = s.y + s.vy;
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
        if (ground) return new State(nx, ny, nz, s.vx * h, 0, s.vz * h, true);
        return new State(nx, ny, nz, s.vx * h, (vy - GRAVITY) * AIR_DRAG_Y, s.vz * h, false);
    }

    /** {@link #step} repeated {@code ticks} times (none for 0 or less). */
    public static State advance(State s, int ticks, Floor floor) {
        for (int i = 0; i < ticks; i++) s = step(s, floor);
        return s;
    }
}
