package dev.erebus.client.module.render.bedesp;

import dev.erebus.client.module.misc.bedwars.IntelFeed;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure rules for Bed ESP: the box around a two-block bed, its colour from the block's colour name, its label, and
 * whether a bed is drawn at all (range, and enemy beds only when the bed's colour belongs to the other team).
 */
public final class BedEspRules {
    /** The height of a bed block's shape, so the box hugs the bed instead of filling its whole block cell. */
    public static final double BED_HEIGHT = 0.5625;
    private static final Map<String, Integer> COLOURS = Map.ofEntries(
            Map.entry("white", 0xF9FFFE), Map.entry("orange", 0xF9801D), Map.entry("magenta", 0xC74EBD),
            Map.entry("light_blue", 0x3AB3DA), Map.entry("yellow", 0xFED83D), Map.entry("lime", 0x80C71F),
            Map.entry("pink", 0xF38BAA), Map.entry("gray", 0x474F52), Map.entry("light_gray", 0x9D9D97),
            Map.entry("cyan", 0x169C9C), Map.entry("purple", 0x8932B8), Map.entry("blue", 0x3C44AA),
            Map.entry("brown", 0x835432), Map.entry("green", 0x5E7C16), Map.entry("red", 0xB02E26),
            Map.entry("black", 0x1D1D21));

    private BedEspRules() {
    }

    /** A box in world coordinates. */
    public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        public double centreX() {
            return (minX + maxX) / 2;
        }

        public double centreZ() {
            return (minZ + maxZ) / 2;
        }
    }

    /** The box around the foot block and the head block one step along {@code dx, dz}. */
    public static Box boxOf(int footX, int footY, int footZ, int dx, int dz) {
        int headX = footX + dx, headZ = footZ + dz;
        return new Box(Math.min(footX, headX), footY, Math.min(footZ, headZ), Math.max(footX, headX) + 1,
                footY + BED_HEIGHT, Math.max(footZ, headZ) + 1);
    }

    /** The bed colour's RGB as 0xRRGGBB, or white when the colour name is unknown. */
    public static int colorOf(String colour) {
        if (colour == null) return 0xFFFFFF;
        return COLOURS.getOrDefault(colour.toLowerCase(Locale.ROOT), 0xFFFFFF);
    }

    /** "Light Blue bed · 3 defence", "Red bed · no defence", or "Red bed" when the layers are not known. */
    public static String labelOf(String colour, Integer layers) {
        String name = colour == null ? "Bed" : words(colour) + " bed";
        if (layers == null) return name;
        return name + (layers <= 0 ? " · no defence" : " · " + layers + " defence");
    }

    /** "light_blue" → "Light Blue". */
    private static String words(String colour) {
        String[] parts = colour.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.isEmpty() ? "Bed" : sb.toString();
    }

    /** How many measured defence layers have at least one block in them (empty layers are open air). */
    public static int defenceLayers(List<Map<String, Integer>> layers) {
        int n = 0;
        for (Map<String, Integer> layer : layers) {
            if (layer != null && !layer.isEmpty()) n++;
        }
        return n;
    }

    /** Whether the bed's colour belongs to the given team name (with the BedWars colour aliases). */
    public static boolean own(String colour, String yourTeam) {
        if (colour == null || yourTeam == null) return false;
        return IntelFeed.bedTeam("minecraft:" + colour.toLowerCase(Locale.ROOT) + "_bed", List.of(yourTeam)) != null;
    }

    /** Whether a bed at that distance is drawn: inside range, and not your own bed when enemy beds only is set. */
    public static boolean show(boolean enemyOnly, boolean own, double distSq, double range) {
        if (distSq > range * range) return false;
        return !enemyOnly || !own;
    }

    /**
     * Whether to look through the chunks on this tick, counted from 1 since the module came on or the world changed:
     * at once and then every second for the first five, as a new world's chunks are still coming in, after that every
     * five seconds.
     */
    public static boolean scanDue(int ticks) {
        return ticks % (ticks <= 100 ? 20 : 100) == 1;
    }
}
