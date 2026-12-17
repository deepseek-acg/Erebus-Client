package dev.erebus.client.input;

import java.util.ArrayList;
import java.util.List;

/**
 * A rolling ring buffer of the player's own camera movement, for building a {@link CameraProfile} from.
 *
 * <p>Fed from {@link MouseSim#noteUserMovement}, which the mouse handler calls at the head of the game's own mouse
 * handling: before Aim Assist adds its pull and before {@link MouseSim} supplies a synthetic turn, so only the
 * player's hand is captured. Nothing here is written to disk: a recording becomes a {@link CameraProfile} when it is
 * stopped, and the frames are dropped.
 *
 * <p>Off by default. {@link #record} does nothing until {@link #start()} is called, so leaving it unarmed costs one
 * boolean check a frame and collects nothing. The hot path writes into five fixed arrays (no allocation); a
 * {@link #snapshot()} allocates once, off the hot path, for the statistics to run over.
 */
public final class CameraRecorder {
    /** Frames kept: about twenty seconds at 240 fps, or forty at 120. */
    public static final int CAPACITY = 4800;

    private static final long[] at = new long[CAPACITY];
    private static final float[] yaw = new float[CAPACITY];
    private static final float[] pitch = new float[CAPACITY];
    private static final float[] perCount = new float[CAPACITY];
    private static final boolean[] scoped = new boolean[CAPACITY];

    private static boolean recording;
    /** Where the next frame goes. */
    private static int head;
    /** How many frames are in the buffer, up to {@link #CAPACITY}. */
    private static int size;

    private CameraRecorder() {
    }

    /** Arms the recorder, dropping anything recorded before. */
    public static void start() {
        clear();
        recording = true;
    }

    /** Stops collecting; what was recorded is kept for a snapshot. */
    public static void stop() {
        recording = false;
    }

    /** Empties the buffer. */
    public static void clear() {
        head = 0;
        size = 0;
    }

    public static boolean recording() {
        return recording;
    }

    public static int size() {
        return size;
    }

    /**
     * Adds one frame of the player's own movement, if a recording is armed. Called for every frame the mouse handler
     * handles, including one where the mouse did not move: a still frame is what separates one turn from the next.
     */
    public static void record(long atNanos, float dYaw, float dPitch, float degreesPerCount, boolean spyglass) {
        if (!recording) return;
        at[head] = atNanos;
        yaw[head] = dYaw;
        pitch[head] = dPitch;
        perCount[head] = degreesPerCount;
        scoped[head] = spyglass;
        head = (head + 1) % CAPACITY;
        if (size < CAPACITY) size++;
    }

    /** The frames recorded, oldest first. Allocates, so call it when a recording ends rather than every frame. */
    public static List<CameraSample> snapshot() {
        List<CameraSample> out = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            int k = (head - size + i + CAPACITY) % CAPACITY;
            out.add(new CameraSample(at[k], yaw[k], pitch[k], perCount[k], scoped[k]));
        }
        return out;
    }
}
