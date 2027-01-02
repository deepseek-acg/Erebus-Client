package dev.erebus.client.input;

import java.util.random.RandomGenerator;

/**
 * The speed the simulated hand has right now, kept from one movement to the next. A {@link MouseSim.Profile#flow()
 * flowing} turn starts from it instead of from rest and bends into its new direction, and between two turns the hand
 * goes on moving inside the area it may click from ({@link Room}) instead of stopping dead on it. {@link MouseSim} owns
 * the one hand there is.
 *
 * <p>The numbers come from nine minutes of a person crystalling by hand. While they spammed one block their mouse was
 * still for only a sixth of the time and usually moving when they clicked: a sway of a few degrees that turned around
 * about every 150 ms, a weak pull back to the middle of the block, and little following of the block itself as they
 * moved past it. Following is stronger here than theirs was, because a click missed at the edge costs a crystal.
 *
 * <p>Degrees and degrees per second throughout. Pure, so all of it can be tested without a client.
 */
public final class HandGlide {
    /** How long a turn takes to bend to the speed it wants, seconds. */
    static final double LAG = 0.015;
    /** How long a big turn from rest takes to reach its top speed, seconds; a smaller one is there sooner. */
    static final double RISE = 0.06;
    /** The same per degree of the turn, up to {@link #RISE}. */
    static final double RISE_PER_DEGREE = 0.0014;
    /** How long the speed left over from a turn takes to die away into the sway, seconds. */
    static final double SETTLE = 0.055;
    /** The hand brakes this hard towards the edge of its room: a degree of room left allows this many degrees a second. */
    static final double WALL = 25;
    /** Share of the wall's own speed the hand comes back with once the room has moved away from under it. */
    static final double WALL_BACK = 0.4;
    /** Pull back to the middle of the room, per second. */
    static final double PULL = 2;
    /** Share of the room's own movement across the view that the hand goes along with. */
    static final double FOLLOW = 0.6;
    /** The sway's own rate, radians a second (drawn anew now and then), and how fast it loses its rhythm. */
    static final double MIN_RATE = 9;
    static final double MAX_RATE = 15;
    static final double FADE = 4.5;
    /** The sway's spread, as a share of the room to each side, and the most it is in a wide room, degrees. */
    static final double SWAY = 0.65;
    static final double MAX_SWAY = 4.5;
    /** Below this the hand counts as still, degrees a second. */
    static final double STILL = 4;

    private static final double SUBSTEP = 0.004;

    /**
     * Where the camera may be: every view between these still makes the caller's next click.
     *
     * @param minYaw     yaw as the game keeps it, not wrapped, so it can be compared with the player's own
     * @param driftYaw   how fast the whole room moves across the view as the player moves, degrees a second
     */
    public record Room(double minYaw, double maxYaw, double minPitch, double maxPitch, double driftYaw,
                       double driftPitch) {
        /** A small still room around one view. */
        static Room around(double yaw, double pitch, double half) {
            return new Room(yaw - half, yaw + half, pitch - half, pitch + half, 0, 0);
        }
    }

    private double vx;
    private double vy;
    // the sway: two damped oscillators with a random push, each with a spread of 1
    private double posX, posY, rateX, rateY;
    private double turnRate;
    private double nextDraw;

    /** Stops the hand dead. */
    void still() {
        vx = vy = 0;
    }

    double speed() {
        return Math.hypot(vx, vy);
    }

    /**
     * One frame of a turn that wants to move at {@code wantX, wantY}: the hand bends to it from the speed it has.
     *
     * @return the degrees to move this frame, {yaw, pitch}
     */
    double[] chase(double wantX, double wantY, double dt) {
        return chase(wantX, wantY, dt, Double.POSITIVE_INFINITY);
    }

    /**
     * The same, gaining speed no faster than {@code gain} degrees a second per second. Only gaining is held to it:
     * slowing down and bending at the speed it has are as quick as ever, so a turn lands a hundredth or two later.
     */
    double[] chase(double wantX, double wantY, double dt, double gain) {
        double a = 1 - Math.exp(-dt / LAG), had = speed();
        vx += (wantX - vx) * a;
        vy += (wantY - vy) * a;
        double has = speed(), most = had + gain * dt;
        if (has > most) {
            vx *= most / has;
            vy *= most / has;
        }
        return new double[]{vx * dt, vy * dt};
    }

    /**
     * How fast a hand gains speed in a turn of {@code degrees} whose fastest is {@code top}, degrees a second per
     * second. A person speeds up evenly and is fastest near the middle of the turn; the bigger the turn, the longer
     * that takes, and a turn of a few degrees is not slowed by it.
     */
    static double gain(double top, double degrees) {
        return top / Math.max(1e-3, Math.min(RISE, RISE_PER_DEGREE * degrees));
    }

    /**
     * One frame inside a room: what is left of the turn's speed settles into the sway, never pushing past the edge.
     *
     * @param calm 0..1, how much the player's own hand is on the mouse: the sway and the pull leave it alone then
     * @return the degrees to move this frame, {yaw, pitch}
     */
    double[] glide(Room room, double yaw, double pitch, double calm, double dt, RandomGenerator rng) {
        if (dt <= 0) return new double[]{0, 0};
        sway(dt, rng);
        double a = 1 - Math.exp(-dt / SETTLE), mine = 1 - Math.clamp(calm, 0.0, 1.0);
        vx = axis(vx, room.minYaw, room.maxYaw, yaw, room.driftYaw, rateX, mine, a);
        vy = axis(vy, room.minPitch, room.maxPitch, pitch, room.driftPitch, rateY, mine, a);
        // a long frame must not carry it past the edge the speed was right for at its start
        return new double[]{within(vx * dt, room.minYaw, room.maxYaw, yaw),
                within(vy * dt, room.minPitch, room.maxPitch, pitch)};
    }

    /** One frame after the caller has let go: the hand runs out. */
    double[] coast(double dt) {
        double keep = Math.exp(-dt / SETTLE);
        vx *= keep;
        vy *= keep;
        return new double[]{vx * dt, vy * dt};
    }

    private static double axis(double v, double min, double max, double at, double drift, double sway, double mine,
                               double a) {
        double half = (max - min) / 2, off = at - (max + min) / 2;
        double want = FOLLOW * drift + mine * (Math.min(MAX_SWAY, SWAY * half) * sway - PULL * off);
        v += (want - v) * a;
        return Math.max(-edge(at - min, mine), Math.min(edge(max - at, mine), v));
    }

    /**
     * The fastest the hand may move towards an edge {@code left} degrees away; below zero it has to come back. It
     * never comes back against the player's own hand: one that leaves the room is a flick away.
     */
    private static double edge(double left, double mine) {
        return left >= 0 ? left * WALL : left * WALL * WALL_BACK * mine;
    }

    /** A step that stays inside, or at most comes back to the edge when it starts outside. */
    private static double within(double step, double min, double max, double at) {
        double low = Math.min(0, min - at), high = Math.max(0, max - at);
        if (at < min) high = min - at;
        if (at > max) low = max - at;
        return Math.max(low, Math.min(high, step));
    }

    private void sway(double dt, RandomGenerator rng) {
        for (double left = Math.min(dt, 0.1); left > 1e-9; left -= SUBSTEP) {
            double h = Math.min(SUBSTEP, left);
            nextDraw -= h;
            if (nextDraw <= 0) {
                // no steady beat: the rate itself changes a few times a second
                turnRate = MIN_RATE + (MAX_RATE - MIN_RATE) * rng.nextDouble();
                nextDraw = 0.25 + 0.5 * rng.nextDouble();
            }
            double push = Math.sqrt(4 * FADE * h) * turnRate;
            rateX += -(turnRate * turnRate * posX + 2 * FADE * rateX) * h + push * rng.nextGaussian();
            rateY += -(turnRate * turnRate * posY + 2 * FADE * rateY) * h + push * rng.nextGaussian();
            posX += rateX * h;
            posY += rateY * h;
        }
    }
}
