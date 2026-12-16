package dev.erebus.client.module.combat.hitflick;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Hit Flick's arithmetic, kept away from the game so it can be tested without a client: the angle it turns by, the
 * chance and delay gates, the hurt-window rule, the view to an aim point, and the item-list tokens.
 */
public final class HitFlickMath {
    private HitFlickMath() {
    }

    /** An angle in [0, 360). */
    public static float normalizeAngle(float angle) {
        float normalized = angle % 360f;
        return normalized < 0 ? normalized + 360f : normalized;
    }

    /** The same angle in (-180, 180]: the shortest way round from the target's direction. */
    public static float signedAngle(float angle) {
        float normalized = normalizeAngle(angle);
        return normalized > 180f ? normalized - 360f : normalized;
    }

    /** Whether the settings can make a flick at all: 0 with no random range is no offset. */
    public static boolean hasAngle(float configured, boolean randomize, float range) {
        return Math.abs(signedAngle(configured)) > 0.001f || randomize && range > 0.001f;
    }

    /**
     * The angle one flick uses: the configured angle, a random offset of ±range/2 when Randomize offset is on, then
     * the angle mirrored when Strafe invert is on and you are strafing sideways (left or right, not both or neither).
     * {@code roll} is a random number in [0, 1); {@code left} and {@code right} are the physical strafe keys.
     */
    public static float resolveAngle(float configured, boolean randomize, float range, float roll,
                                      boolean strafeInvert, boolean left, boolean right) {
        float angle = normalizeAngle(configured);
        if (randomize && range > 0) angle = normalizeAngle(angle + (roll - 0.5f) * range);
        if (!strafeInvert || left == right) return angle;
        float signed = signedAngle(angle);
        // straight ahead or straight back has no side to flip
        if (Math.abs(signed) <= 0.001f || Math.abs(Math.abs(signed) - 180f) <= 0.001f) return angle;
        return normalizeAngle(-signed);
    }

    /** The yaw a flick away looks at: the target's yaw plus the resolved offset. */
    public static float flickYaw(float targetYaw, float angle) {
        return normalizeAngle(targetYaw + angle);
    }

    /** Chance as a percentage, with {@code roll} in [0, 1). A zero chance never passes. */
    public static boolean chancePasses(float chance, double roll) {
        return chance > 0 && roll * 100.0 < chance;
    }

    /** Whether the minimum delay since the last attempt has passed. Zero means no attempt yet. */
    public static boolean delayReady(long lastNanos, long nowNanos, long delayMs) {
        return lastNanos == 0 || nowNanos - lastNanos >= Math.max(0, delayMs) * 1_000_000L;
    }

    /** Your round trip in ticks, rounded up; no measurement is zero. */
    public static int pingTicks(double ms) {
        if (!(ms > 0)) return 0;
        return (int) Math.ceil(ms / 50.0 - 1e-9);
    }

    /**
     * Select hits: a target is vulnerable when its hurt window has no more ticks left than the round trip plus one.
     * With Select hits off every target is vulnerable.
     */
    public static boolean selectHit(int hurtTime, int pingTicks, boolean selectHits) {
        return !selectHits || hurtTime <= Math.max(0, pingTicks) + 1;
    }

    /** The yaw and pitch that look from {@code eye} at {@code point}: {yaw, pitch}. */
    public static float[] rotationTo(double eyeX, double eyeY, double eyeZ,
                                     double pointX, double pointY, double pointZ) {
        double dx = pointX - eyeX, dy = pointY - eyeY, dz = pointZ - eyeZ;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        float yaw = normalizeAngle((float) Math.toDegrees(Math.atan2(-dx, dz)));
        float pitch = horizontal < 1e-9 ? (dy > 0 ? -90f : dy < 0 ? 90f : 0f)
                : (float) Math.toDegrees(-Math.atan2(dy, horizontal));
        return new float[]{yaw, pitch};
    }

    /**
     * The point of a box nearest the eye, clamped to the box. An eye inside the box gets the box's middle: a point on
     * the surface would be behind the eye and give a meaningless view.
     */
    public static double[] closestPoint(double minX, double minY, double minZ,
                                        double maxX, double maxY, double maxZ,
                                        double eyeX, double eyeY, double eyeZ) {
        if (eyeX >= minX && eyeX <= maxX && eyeY >= minY && eyeY <= maxY && eyeZ >= minZ && eyeZ <= maxZ) {
            return new double[]{(minX + maxX) / 2, (minY + maxY) / 2, (minZ + maxZ) / 2};
        }
        return new double[]{clamp(eyeX, minX, maxX), clamp(eyeY, minY, maxY), clamp(eyeZ, minZ, maxZ)};
    }

    /**
     * A point led by one tick of movement and kept inside the box moved by the same amount: where a moving target
     * will be when the attack goes out.
     */
    public static double[] leadPoint(double x, double y, double z, double dx, double dy, double dz,
                                     double minX, double minY, double minZ,
                                     double maxX, double maxY, double maxZ) {
        return new double[]{
                clamp(x + dx, minX + dx, maxX + dx),
                clamp(y + dy, minY + dy, maxY + dy),
                clamp(z + dz, minZ + dz, maxZ + dz)
        };
    }

    /**
     * The comma-separated tokens of a Limit to Items list, trimmed and lowercased. A token may be a category
     * ({@code swords}), an item id or display name, {@code *}, or {@code slot 1} to {@code slot 9}.
     */
    public static List<String> itemTokens(String list) {
        List<String> tokens = new ArrayList<>();
        if (list == null) return tokens;
        for (String part : list.split(",")) {
            String token = part.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            if (!token.isEmpty()) tokens.add(token);
        }
        return tokens;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
