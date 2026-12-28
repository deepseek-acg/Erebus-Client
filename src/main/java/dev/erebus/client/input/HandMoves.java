package dev.erebus.client.input;

import net.minecraft.util.Mth;

/**
 * The player's own mouse movement of the last moments, as their hand made it: before any {@link MouseSim#handShare}
 * and before anything a module added. With each move it keeps where the camera was, so a flick can be judged by where
 * the hand was going. The camera alone can't tell: with little of the hand counting, or a turn pulling it back, it
 * stays where it is however hard the player pulls. Pure: the caller passes the time.
 */
final class HandMoves {
    private static final int SAMPLES = 512;
    private final long[] at = new long[SAMPLES];
    private final double[] moveYaw = new double[SAMPLES];
    private final double[] movePitch = new double[SAMPLES];
    private final float[] cameraYaw = new float[SAMPLES];
    private final float[] cameraPitch = new float[SAMPLES];
    private int head;

    /** One frame's movement in degrees, and where the camera was before it. */
    void note(long now, double yaw, double pitch, float fromYaw, float fromPitch) {
        head = (head + 1) % SAMPLES;
        at[head] = now;
        moveYaw[head] = yaw;
        movePitch[head] = pitch;
        cameraYaw[head] = fromYaw;
        cameraPitch[head] = fromPitch;
    }

    /** The net movement over the last {@code millis} milliseconds: {yaw, pitch} degrees. */
    double[] net(long now, long millis) {
        double y = 0, p = 0;
        for (int i = 0, n = count(now, millis); i < n; i++) {
            int k = back(i);
            y += moveYaw[k];
            p += movePitch[k];
        }
        return new double[]{y, p};
    }

    /**
     * Where the hand alone would have taken the camera over the last {@code millis} milliseconds, had all of it counted
     * and nothing else turned it: {yaw, pitch}, or null when it didn't move.
     */
    float[] view(long now, long millis) {
        int n = count(now, millis);
        if (n == 0) return null;
        double[] net = net(now, millis);
        int first = back(n - 1);
        return new float[]{(float) (cameraYaw[first] + net[0]),
                Math.clamp((float) (cameraPitch[first] + net[1]), -90f, 90f)};
    }

    /**
     * Whether the hand moved more than {@code degrees} away from a view within the last {@code millis} milliseconds
     * (net, so tracking back and forth doesn't add up). Movement mostly towards the view doesn't count, up to where it
     * comes closest to it; what goes on past that does.
     */
    boolean leaves(double degrees, long now, long millis, float viewYaw, float viewPitch) {
        int n = count(now, millis);
        if (n == 0) return false;
        double[] net = net(now, millis);
        double len = Math.hypot(net[0], net[1]);
        if (len <= degrees) return false;
        int first = back(n - 1);
        double toYaw = Mth.wrapDegrees(viewYaw - cameraYaw[first]), toPitch = viewPitch - cameraPitch[first];
        double gap = Math.hypot(toYaw, toPitch);
        double along = (net[0] * toYaw + net[1] * toPitch) / len; // how far on the way it comes closest to the view
        if (along < 0.5 * gap) return true; // sideways of it or away from it
        return len - along > degrees;
    }

    /** How many of the newest samples are no older than {@code millis}. */
    private int count(long now, long millis) {
        long since = now - millis * 1_000_000L;
        int n = 0;
        while (n < SAMPLES && at[back(n)] != 0 && at[back(n)] >= since) n++;
        return n;
    }

    /** The index of the {@code i}th newest sample. */
    private int back(int i) {
        return (head - i + SAMPLES) % SAMPLES;
    }
}
