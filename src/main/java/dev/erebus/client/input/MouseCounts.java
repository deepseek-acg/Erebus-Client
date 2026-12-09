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
     * @param wantedX   mouse counts wanted this frame, carry included
     * @param wantedY   mouse counts wanted this frame, carry included
     * @param errorYaw  degrees still to turn in yaw
     * @param errorPitch degrees still to turn in pitch
     * @param perCount  degrees the camera turns for one whole count
     */
    public static Step step(double wantedX, double wantedY, double errorYaw, double errorPitch, double perCount) {
        double half = perCount / 2;
        int x = Math.abs(errorYaw) <= half ? 0 : (int) Math.rint(wantedX);
        int y = Math.abs(errorPitch) <= half ? 0 : (int) Math.rint(wantedY);
        boolean forcedX = false, forcedY = false;
        // too close for the wanted count to round to one, but too far to stay: a single count lands on it
        if (x == 0 && Math.abs(errorYaw) > half && Math.abs(errorYaw) < perCount * 3) {
            x = (int) Math.signum(errorYaw);
            forcedX = true;
        }
        if (y == 0 && Math.abs(errorPitch) > half && Math.abs(errorPitch) < perCount * 3) {
            y = (int) Math.signum(errorPitch);
            forcedY = true;
        }
        double carryX = forcedX || Math.abs(errorYaw) <= half ? 0 : wantedX - x;
        double carryY = forcedY || Math.abs(errorPitch) <= half ? 0 : wantedY - y;
        return new Step(x, y, carryX, carryY);
    }
}
