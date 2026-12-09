package dev.erebus.client.input;

/**
 * One frame of the player's own camera movement, already turned into degrees.
 *
 * <p>Kept in degrees, not raw mouse counts: the same hand movement is a different number of counts at every
 * sensitivity (the yaw per count is cubic in it), so a profile built from counts would be meaningless after a
 * sensitivity change. {@code degreesPerCount} is kept beside it as metadata, for display and to reject a recording
 * made at a wild sensitivity, never to rebuild the angle.
 *
 * @param atNanos         when the frame was handled, from {@link System#nanoTime()}
 * @param dYaw            the yaw this frame's movement would turn, in degrees (sensitivity and inversion applied)
 * @param dPitch          the pitch this frame's movement would turn, in degrees
 * @param degreesPerCount the sensitivity at that moment, for metadata
 * @param scoped          whether a spyglass was being looked through: it divides the turn by eight by design
 */
public record CameraSample(long atNanos, float dYaw, float dPitch, float degreesPerCount, boolean scoped) {
}
