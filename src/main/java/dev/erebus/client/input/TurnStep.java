package dev.erebus.client.input;

import net.minecraft.util.Mth;

/**
 * One frame of a turn: how many mouse counts the simulated mouse adds, given the error still open and the player's own
 * movement of the same frame. Pure apart from the little it carries from frame to frame (the banked fraction of a
 * count, the last error's signs and how busy the player's hand is), so the whole step can be tested without a client.
 *
 * <p>The player's movement never makes the step smaller by its direction: the turn adds its full step every frame, and
 * the movement is added to it. It is only counted first, so the two never overshoot the target together. Pulling
 * away from the target therefore still delays the turn; {@link MouseSim#handShare} is what limits that.
 */
final class TurnStep {
    /**
     * The turn as it stands this frame.
     *
     * @param profile    how it moves
     * @param hand       the hand drawn for it
     * @param correcting whether it is coming back from an overshoot, which keeps the profile's own ease
     * @param elapsed    seconds since it left rest
     * @param start      its angular distance when it began, degrees
     * @param speed      plain scale of the step, 0..1
     * @param glide      the hand's own speed, for a turn that carries it on, or null for one that starts from rest
     */
    record Turn(MouseSim.Profile profile, HandTurn hand, boolean correcting, double elapsed, double start,
                double speed, HandGlide glide) {
        Turn(MouseSim.Profile profile, HandTurn hand, boolean correcting, double elapsed, double start,
             double speed) {
            this(profile, hand, correcting, elapsed, start, speed, null);
        }
    }

    private double carryX;
    private double carryY;
    private double lastErrYaw;
    private double lastErrPitch;
    private double calm;

    /** Forgets the last turn, for one that starts from rest. */
    void reset() {
        carryX = carryY = 0;
        lastErrYaw = lastErrPitch = 0;
        calm = 0;
    }

    /**
     * The counts to add this frame as {yaw, pitch}, before any axis inversion. Call it only while the turn has not
     * arrived ({@link MouseCounts#arrived}).
     *
     * @param dYaw      degrees still to turn in yaw, before the player's movement of this frame
     * @param dPitch    degrees still to turn in pitch, likewise
     * @param userYaw   the player's own movement the game applies this frame, degrees of yaw
     * @param userPitch the same in pitch
     * @param perCount  degrees the camera turns for one count
     * @param yaw       the player's yaw as the game keeps it, never wrapped (see {@link MouseCounts#arrived})
     * @param dt        frame time, seconds
     */
    int[] frame(Turn t, double dYaw, double dPitch, double userYaw, double userPitch, double perCount, float yaw,
                double dt) {
        // the error left to close once the player's own movement this frame has turned the view
        double afterYaw = Mth.wrapDegrees(dYaw - userYaw);
        double afterPitch = dPitch - userPitch;
        calm = SteerBlend.calm(calm, Math.hypot(userYaw, userPitch), perCount, dt);
        boolean crossed = afterYaw * dYaw + afterPitch * dPitch < 0;
        if (crossed || MouseCounts.arrived(afterYaw, afterPitch, perCount, yaw)) {
            // the player's own movement reached or passed the target: add nothing against it this frame
            if (crossed) carryX = carryY = 0;
            lastErrYaw = afterYaw;
            lastErrPitch = afterPitch;
            return new int[]{0, 0};
        }
        // a banked fraction belongs to the direction it was saved in: when an axis turns around it would fire as a
        // jump the other way, so drop it on that axis
        if (lastErrYaw != 0 && afterYaw * lastErrYaw < 0) carryX = 0;
        if (lastErrPitch != 0 && afterPitch * lastErrPitch < 0) carryY = 0;
        lastErrYaw = afterYaw;
        lastErrPitch = afterPitch;
        double noiseScale = 1 - calm;
        double afterDist = Math.hypot(afterYaw, afterPitch);
        double move = length(t, afterDist, dt, noiseScale);
        if (move <= 0) {
            // no time has passed, or the hand is only just leaving rest: a banked fraction must not go out on its own
            carryX = carryY = 0;
            return new int[]{0, 0};
        }
        // direction: toward the target, bowed sideways by this turn's hand (TurnShape, HandTurn): strongest inside the
        // turn, back across the line near the end, and zero at both ends (a zero curve stays a straight line)
        double ux = afterYaw / afterDist, uy = afterPitch / afterDist;
        double progress = 1 - Math.min(1.0, afterDist / t.start());
        double bend = t.hand().bend(progress, t.elapsed(), noiseScale);
        double vx = ux - uy * bend, vy = uy + ux * bend;
        double vl = Math.hypot(vx, vy);
        // the per-turn yaw/pitch asymmetry tilts a bowed path; it keeps the step's length
        double[] way = t.hand().warp(vx / vl, vy / vl);
        double stepYaw = way[0] * move, stepPitch = way[1] * move;
        if (t.glide() != null && dt > 0) {
            double[] bent = t.glide().chase(stepYaw / dt, stepPitch / dt, dt, HandGlide.gain(top(t), t.start()));
            stepYaw = bent[0];
            stepPitch = bent[1];
        }
        // a mouse reports whole counts: the fraction is kept for the next frame (see MouseCounts)
        MouseCounts.Step whole = MouseCounts.step(stepYaw / perCount + carryX, stepPitch / perCount + carryY,
                afterYaw, afterPitch, perCount, yaw);
        carryX = whole.carryX();
        carryY = whole.carryY();
        return new int[]{whole.x(), whole.y()};
    }

    /** The fastest this turn gets on its profile's ease law, degrees per second. */
    private static double top(Turn t) {
        MouseSim.Profile p = t.profile();
        return Math.min(Math.max(p.ease() * t.start(), p.minSpeed()), most(p, t.start())) * t.speed();
    }

    /** The profile's top speed; a flowing turn's goes with how wide it is, as a hand's does. */
    private static double most(MouseSim.Profile p, double start) {
        return p.flow() ? TurnPace.sized(start, p.minSpeed(), p.maxSpeed()) : p.maxSpeed();
    }

    /**
     * How far the turn moves in one frame with {@code dist} degrees to go: the profile's ease law, never faster than
     * its top speed and never past the target. The hand scales it and varies the braking ease, except on a correction
     * leg, which keeps its own ease; a prompt turn leaves the hand out, so it takes the time a planner computed.
     */
    static double length(Turn t, double dist, double dt, double noiseScale) {
        MouseSim.Profile p = t.profile();
        double ease = t.correcting() || p.prompt() ? p.ease() : t.hand().ease(p.ease());
        double pace = p.prompt() ? 1 : t.hand().speed(t.elapsed(), noiseScale);
        double move = Math.max(dist * (1 - Math.exp(-ease * dt)), p.minSpeed() * dt);
        return Math.min(Math.min(move, most(p, t.start()) * dt), dist) * t.speed() * pace;
    }
}
