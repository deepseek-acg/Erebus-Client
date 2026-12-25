package dev.erebus.client.input;

/**
 * One frame of a turn as whole mouse counts, with the fraction of a count left over for the next frame. Pure, so the
 * rounding can be tested: a mouse only reports whole counts, and how the remainders are handled is what makes a slow
 * pan smooth instead of a series of little jumps.
 *
 * <p>{@code wantedX} and {@code wantedY} are in counts and already include the previous frame's carry. An axis within
 * half a count of its target is not moved, and its carry is dropped: the wanted movement left on that axis is the
 * turn's sideways bow, and banking it would fire later as a jump the moment the camera had to move that way.
 */
public final class MouseCounts {
    /**
     * @param x      whole counts to add this frame
     * @param y      whole counts to add this frame
     * @param carryX the fraction of a count to keep for the next frame, in counts
     * @param carryY the fraction of a count to keep for the next frame, in counts
     */
    public record Step(int x, int y, double carryX, double carryY) {
    }

    /** The pitch never goes past this, so its rounding is taken there. */
    private static final float MAX_PITCH = 90f;

    private MouseCounts() {
    }

    /**
     * Degrees the camera turns for one mouse count, with the game's own float constants and rounding: MC
     * MouseHandler.turnPlayer ({@code sensitivity * 0.6F + 0.2F}, cubed, times 8 unless scoping through a spyglass in
     * first person) and Entity.turn ({@code (float) d * 0.15F}). Cinematic camera smooths the counts instead, so this
     * holds only with it off.
     */
    public static double degreesPerCount(double sensitivity, boolean scoping) {
        double s = sensitivity * 0.6F + 0.2F;
        double f = s * s * s;
        return (float) (scoping ? f : f * 8.0) * 0.15F;
    }

    /**
     * How near one axis has to be to its target to stay where it is: half a count, plus the rounding of the angle
     * itself. The game adds every count to a float (MC Entity.turn) and never wraps the yaw, which winds up over a
     * session and gets coarser as it does, so the views a count apart aren't on an exact grid. Without that hair a
     * turn could find a bit more than half a count left on both sides of its target, rock between the two for good and
     * never arrive.
     */
    private static double reach(double perCount, float angle) {
        return perCount / 2 + Math.ulp(angle);
    }

    /**
     * Whether a turn has arrived: no whole count in either axis brings the view closer, which is when {@link #step}
     * moves neither axis. The view moves on a grid a count apart in each axis, so this is each axis within half a count,
     * not the straight-line distance: diagonally the nearest point of the grid can be up to 0.71 counts away, and a turn
     * that waited for 0.5 there never ended. Every check of a turn's arrival must use this one rule: in 0.9.30 the turn
     * stopped within 0.75 counts while {@code MouseSim.settled()} still waited for 0.5, so a turn that stopped in
     * between never counted as lined up (Pearl Catch failed catches on the run, where its aim moves a hair every
     * tick).
     *
     * @param errorYaw   degrees still to turn in yaw
     * @param errorPitch degrees still to turn in pitch
     * @param perCount   degrees the camera turns for one whole count
     * @param yaw        the player's yaw as the game keeps it, not wrapped (see {@link #reach})
     */
    public static boolean arrived(double errorYaw, double errorPitch, double perCount, float yaw) {
        return Math.abs(errorYaw) <= reach(perCount, yaw) && Math.abs(errorPitch) <= reach(perCount, MAX_PITCH);
    }

    /**
     * @param wantedX   mouse counts wanted this frame, carry included
     * @param wantedY   mouse counts wanted this frame, carry included
     * @param errorYaw  degrees still to turn in yaw
     * @param errorPitch degrees still to turn in pitch
     * @param perCount  degrees the camera turns for one whole count
     * @param yaw       the player's yaw as the game keeps it, not wrapped
     */
    public static Step step(double wantedX, double wantedY, double errorYaw, double errorPitch, double perCount,
                            float yaw) {
        double reachX = reach(perCount, yaw), reachY = reach(perCount, MAX_PITCH);
        int x = Math.abs(errorYaw) <= reachX ? 0 : (int) Math.rint(wantedX);
        int y = Math.abs(errorPitch) <= reachY ? 0 : (int) Math.rint(wantedY);
        boolean forcedX = false, forcedY = false;
        // too close for the wanted count to round to one, but too far to stay: a single count lands on it
        if (x == 0 && Math.abs(errorYaw) > reachX && Math.abs(errorYaw) < perCount * 3) {
            x = (int) Math.signum(errorYaw);
            forcedX = true;
        }
        if (y == 0 && Math.abs(errorPitch) > reachY && Math.abs(errorPitch) < perCount * 3) {
            y = (int) Math.signum(errorPitch);
            forcedY = true;
        }
        double carryX = forcedX || Math.abs(errorYaw) <= reachX ? 0 : wantedX - x;
        double carryY = forcedY || Math.abs(errorPitch) <= reachY ? 0 : wantedY - y;
        return new Step(x, y, carryX, carryY);
    }
}
