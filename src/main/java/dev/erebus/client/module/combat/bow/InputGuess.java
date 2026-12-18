package dev.erebus.client.module.combat.bow;

import dev.erebus.client.module.combat.bow.MotionTrack.Sample;
import dev.erebus.client.module.combat.crystal.FlightModel;

/**
 * Works out which movement keys an opponent held from three consecutive server positions, by undoing the vanilla
 * motion steps between them: what the moves gained over the carried velocity (after drag) is the keys' push.
 */
public final class InputGuess {
    private static final double WALK = 0.1;
    private static final double SPRINT = 0.13;
    private static final double SNEAK_FACTOR = 0.3;
    /** A push under this share of the expected key push is drag noise, not a key. */
    private static final double MIN_SHARE = 0.25;
    /** A push over this many times the strongest key push is a knock or a wall, not keys. */
    private static final double PUSHED_FACTOR = 2.0;
    private static final double JUMP_RISE = 0.3;
    /** The extra push along the yaw of a sprinting jump. */
    private static final double SPRINT_JUMP_BOOST = 0.2;

    private InputGuess() {
    }

    /**
     * The keys held; {@code forward} +1 W / −1 S, {@code strafe} +1 A / −1 D; {@code pushed} when the change is a
     * knock or a wall, then no direction or jump is reported.
     */
    public record Keys(int forward, int strafe, boolean jump, boolean sprint, boolean sneak, boolean pushed) {
    }

    /**
     * The keys held over the span from arrival {@code b} to arrival {@code c}, taken as held for its whole length;
     * {@code a} gives the velocity carried into it. Spans are the ticks between the samples, at least one each.
     * <p>
     * A player's position comes every second tick, so a key change inside one span can only be read as one change
     * for the whole span: read tick by tick from a straight-line fill, a release of A would read A, D, A, none. The
     * horizontal move per tick is {@code move_k = move_(k-1) * drag + push} with one push over the span, the move
     * carried in being the mean of {@code a -> b}. The first tick's drag is picked by {@code a}'s ground state, as
     * {@link FlightModel#step} picks it from where the move before started, the later ticks' by {@code b}'s. The push
     * is solved from the whole displacement {@code b -> c}; thresholds, knock and jump tests stay per tick. With
     * one-tick spans this is the one-step rule: what the move gained over the carried velocity is the push.
     */
    public static Keys infer(Sample a, Sample b, Sample c) {
        boolean sprint = c.sprinting();
        boolean sneak = c.sneaking();
        boolean jump = b.onGround() && c.y() - b.y() > JUMP_RISE;
        double yaw = Math.toRadians(c.yaw());
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);

        // MotionTrack stores arrivals at rising ticks, so these guards only keep impossible input from dividing by 0
        int nPrev = Math.max(1, b.tick() - a.tick());
        int n = Math.max(1, c.tick() - b.tick());
        // the drag after the a->b move was chosen by where that move started, as FlightModel.step does
        double h = a.onGround() ? FlightModel.GROUND_DRAG_H : FlightModel.AIR_DRAG_H;
        double hs = b.onGround() ? FlightModel.GROUND_DRAG_H : FlightModel.AIR_DRAG_H;
        // move_k = m0*h*hs^(k-1) + push*(1 + hs + ... + hs^(k-1)) summed over the span is m0*h*carried + push*weight,
        // carried = 1 + hs + ... + hs^(n-1) and weight the sum of its partial sums; the jump boost, pushed on the
        // first tick only, adds boost*carried
        double grow = 1;
        double carried = 0;
        double weight = 0;
        for (int k = 0; k < n; k++) {
            carried += grow;
            weight += carried;
            grow *= hs;
        }
        double px = (c.x() - b.x()) - (b.x() - a.x()) / nPrev * h * carried;
        double pz = (c.z() - b.z()) - (b.z() - a.z()) / nPrev * h * carried;
        if (jump && sprint) {
            // a sprinting jump adds its own push along the facing, which is not a key
            px -= SPRINT_JUMP_BOOST * fx * carried;
            pz -= SPRINT_JUMP_BOOST * fz * carried;
        }
        px /= weight;
        pz /= weight;

        double inputScale = b.onGround() ? 1 : FlightModel.AIR_INPUT;
        double expected = (sprint ? SPRINT : WALK) * (sneak ? SNEAK_FACTOR : 1) * inputScale;
        double largest = SPRINT * inputScale;
        double mag = Math.hypot(px, pz);
        boolean knocked = (c.hurtTime() >= 9 && c.hurtTime() > b.hurtTime()) || mag > largest * PUSHED_FACTOR;
        if (knocked) return new Keys(0, 0, false, sprint, sneak, true);
        if (mag < expected * MIN_SHARE) return new Keys(0, 0, jump, sprint, sneak, false);

        // left of the facing is (cos yaw, sin yaw): yaw 0 faces +z and A pushes +x
        double forward = px * fx + pz * fz;
        double strafe = px * Math.cos(yaw) + pz * Math.sin(yaw);
        int octant = (int) Math.round(Math.atan2(strafe, forward) / (Math.PI / 4));
        int f = (int) Math.round(Math.cos(octant * Math.PI / 4));
        int s = (int) Math.round(Math.sin(octant * Math.PI / 4));
        return new Keys(f, s, jump, sprint, sneak, false);
    }
}
