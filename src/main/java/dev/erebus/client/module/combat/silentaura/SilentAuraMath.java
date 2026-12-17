package dev.erebus.client.module.combat.silentaura;

import java.util.Locale;

/**
 * Silent Aura's decisions that do not need a game: the old aim speed (for migrating it), the cone, target scoring,
 * the first-hit wait, the mace bypass and the item-list words. Kept pure so they can be tested without a client. The
 * click timing itself is Trigger Bot's and Auto Clicker's.
 */
public final class SilentAuraMath {
    private SilentAuraMath() {
    }

    /** The game's own full-hit gate: above this, a click is a full hit (Player.attack tests f > 0.9). */
    public static final float FULL_HIT = 0.9f;
    /**
     * Aim speed 1-10 as a MouseSim speed cap in degrees per second. The default 7 is about 890°/s: quick enough to
     * catch a strafing opponent, slow enough that the turn still reads as a hand rather than a snap.
     */
    public static float aimSpeed(int level) {
        int l = Math.max(1, Math.min(10, level));
        return 120f + 110f * l;
    }

    /** An angle difference in (-180, 180]. */
    public static double wrapDegrees(double degrees) {
        double d = degrees % 360.0;
        if (d >= 180.0) d -= 360.0;
        if (d < -180.0) d += 360.0;
        return d;
    }

    /** The angular distance between two views, in degrees. */
    public static double angleBetween(double yaw1, double pitch1, double yaw2, double pitch2) {
        return Math.hypot(wrapDegrees(yaw2 - yaw1), pitch2 - pitch1);
    }

    /** Whether an angle is inside a full cone of {@code maxAngle} degrees (half of it each side of the view). */
    public static boolean inCone(double angle, double maxAngle) {
        double cone = Math.max(1, Math.min(360, maxAngle));
        // a full circle takes everyone: a target straight behind is 180 degrees away give or take float rounding, and
        // 180.0001 must not fall outside a 360 degree cone
        if (cone >= 360) return true;
        return angle <= cone / 2.0;
    }

    /**
     * A target's score for one Target mode; lower is better. Threat is negated because the most dangerous target is
     * the best one, while Armor and Health prefer the weakest.
     */
    public static double score(String mode, double distance, double yaw, double armor, double threat, double health) {
        return switch (mode) {
            case "Yaw" -> yaw;
            case "Armor" -> armor;
            case "Threat" -> -threat;
            case "Health" -> health;
            default -> distance;
        };
    }

    /** A small bonus for the current target, so two close candidates do not make the aura switch every tick. */
    public static double stickyScore(double score, boolean current, double margin) {
        return current ? score - Math.max(0, margin) : score;
    }

    /** Whether the target has hit you recently enough for Select first hit. */
    public static boolean selectFirstReady(int targetId, int lastHitterId, int ticksSinceHit, int windowTicks) {
        return targetId == lastHitterId && ticksSinceHit >= 0 && ticksSinceHit <= Math.max(0, windowTicks);
    }

    /** A rough danger score for Target mode Threat: armor, health, the weapon in hand and a raised shield. */
    public static double threatScore(double armor, double health, double weapon, boolean shield) {
        return Math.max(0, armor) * 0.5 + Math.max(0, health) * 0.25 + Math.max(0, weapon) + (shield ? 2 : 0);
    }

    /** A Vape-style item-list word, normalised for matching: lower case, no minecraft: prefix, spaces as underscores. */
    public static String normalizeItemToken(String token) {
        if (token == null) return "";
        String t = token.trim().toLowerCase(Locale.ROOT);
        if (t.startsWith("minecraft:")) t = t.substring("minecraft:".length());
        return t.replace(' ', '_');
    }

    /** A mace smash is allowed to bypass the normal cooldown. */
    public static boolean maceBypass(boolean mace, boolean smash) {
        return mace && smash;
    }
}
