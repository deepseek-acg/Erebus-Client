package dev.erebus.client.module.movement.elytra;

/**
 * The handful of angles an elytra autopilot needs, as plain math. Minecraft's axes: yaw 0 looks at +Z and yaw 90
 * looks at -X; pitch is negative looking up and positive looking down.
 */
public final class FlightModel {
    private FlightModel() {
    }

    /** The yaw (degrees) that faces the direction (dx, dz). */
    public static float yawTo(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** The pitch (degrees) that points the nose at a point {@code dy} above and {@code distance} ahead. */
    public static double pitchFor(double dy, double distance) {
        return -Math.toDegrees(Math.atan2(dy, Math.max(1e-3, distance)));
    }

    /** Whether a glide is about to stall: slow (under 9 m/s), nose up past 18 degrees, and not gaining height. */
    public static boolean stalling(double speedPerSecond, double pitch, double dyPerTick) {
        return speedPerSecond < 9 && pitch < -18 && dyPerTick <= 0.02;
    }

    /** Wraps an angle into -180..180. */
    public static double wrap(double degrees) {
        double d = degrees % 360;
        if (d >= 180) d -= 360;
        if (d < -180) d += 360;
        return d;
    }

}
