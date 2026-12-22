package dev.erebus.client.module.misc.bedwars;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns a player's equipment into tiers and items: armour tier from the leggings and boots (BedWars sells armour in
 * those slots), sword tier from the sword in hand, tools (pickaxe, axe, shears) and special items seen in either hand.
 * Seen once in hand counts as owned until the player dies: {@link #read} keeps the higher tier and the tools and
 * specials of the previous reading, {@link #afterDeath(Gear)} what a death leaves of it.
 */
public final class GearReader {
    private static final String[] TOOL_TIERS = {"wooden", "stone", "iron", "diamond", "golden", "netherite"};
    private static final Map<String, String> SPECIALS = Map.ofEntries(
            Map.entry("fire_charge", "fire charge"), Map.entry("tnt", "tnt"), Map.entry("ender_pearl", "ender pearl"),
            Map.entry("egg", "egg"), Map.entry("golden_apple", "golden apple"), Map.entry("bow", "bow"),
            Map.entry("crossbow", "crossbow"), Map.entry("water_bucket", "water bucket"), Map.entry("sponge", "sponge"),
            Map.entry("iron_golem_spawn_egg", "iron golem spawn egg"));

    private GearReader() {
    }

    /**
     * What the client sees on a player: item ids such as {@code minecraft:iron_leggings}, enchantment ids such as
     * {@code minecraft:sharpness}, and whether the player is invisible. Empty strings mean nothing in that slot.
     */
    public record Seen(String helmet, String chest, String legs, String boots, String mainHand, String offHand,
                       Map<String, Integer> mainEnchants, Map<String, Integer> armourEnchants, boolean invisible) {
    }

    /**
     * The reading: {@code armour} 0 leather, 1 chainmail, 2 iron, 3 diamond; {@code sword} 0 none or wood, 1 stone,
     * 2 iron, 3 diamond; {@code tools} names like "iron pickaxe" and "shears"; {@code specials} names like
     * "fire charge"; {@code sharpness} and {@code protection} enchantment levels.
     */
    public record Gear(int armour, int sword, Set<String> tools, Set<String> specials, int sharpness, int protection,
                       boolean invisible) {
    }

    public static Gear read(Seen s, Gear previous) {
        int armour = previous == null ? 0 : previous.armour();
        armour = Math.max(armour, Math.max(armourTier(s.legs()), armourTier(s.boots())));
        int sword = previous == null ? 0 : previous.sword();
        sword = Math.max(sword, swordTier(s.mainHand()));
        Set<String> tools = new LinkedHashSet<>(previous == null ? Set.of() : previous.tools());
        Set<String> specials = new LinkedHashSet<>(previous == null ? Set.of() : previous.specials());
        for (String id : new String[]{s.mainHand(), s.offHand()}) {
            String path = path(id);
            if (path == null) continue;
            for (String tier : TOOL_TIERS) {
                if (path.equals(tier + "_pickaxe") || path.equals(tier + "_axe")) {
                    tools.add(tier + " " + (path.endsWith("_pickaxe") ? "pickaxe" : "axe"));
                }
            }
            if (path.equals("shears")) tools.add("shears");
            String special = SPECIALS.get(path);
            if (special != null) specials.add(special);
        }
        int sharpness = previous == null ? 0 : previous.sharpness();
        if (s.mainEnchants() != null) {
            sharpness = Math.max(sharpness, s.mainEnchants().getOrDefault("minecraft:sharpness", 0));
        }
        int protection = previous == null ? 0 : previous.protection();
        if (s.armourEnchants() != null) {
            protection = Math.max(protection, s.armourEnchants().getOrDefault("minecraft:protection", 0));
        }
        return new Gear(armour, sword, Set.copyOf(tools), Set.copyOf(specials), sharpness, protection, s.invisible());
    }

    /**
     * What is left of a reading after a death with the bed standing. BedWars gives back the armour, the team's
     * enchantments and the shears; the sword is wood again and the rest is lost. A pickaxe or axe comes back a tier
     * lower, so which one they have now is not known until it is seen.
     */
    public static Gear afterDeath(Gear g) {
        return new Gear(g.armour(), 0, g.tools().contains("shears") ? Set.of("shears") : Set.of(), Set.of(),
                g.sharpness(), g.protection(), false);
    }

    /** What is left of a sighting after a death with the bed standing: the armour, with nothing in the hands. */
    public static Seen afterDeath(Seen s) {
        return new Seen(s.helmet(), s.chest(), s.legs(), s.boots(), "", "", Map.of(), s.armourEnchants(), false);
    }

    /** Item ids in the slots a player wears and holds: helmet, chest, legs, boots, main hand, off hand. */
    public static List<String> itemIds(Seen s) {
        List<String> out = new ArrayList<>(6);
        if (s == null) return out;
        for (String id : new String[]{s.helmet(), s.chest(), s.legs(), s.boots(), s.mainHand(), s.offHand()}) {
            if (id != null && !id.isEmpty()) out.add(id);
        }
        return out;
    }

    /** "minecraft:diamond_sword" → "Diamond Sword"; empty or null gives "?". */
    public static String itemName(String id) {
        String p = path(id);
        if (p == null) return "?";
        StringBuilder sb = new StringBuilder();
        for (String word : p.split("_")) {
            if (word.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return sb.isEmpty() ? "?" : sb.toString();
    }

    public static String armourName(int tier) {
        return switch (tier) {
            case 0 -> "leather";
            case 1 -> "chainmail";
            case 2 -> "iron";
            case 3 -> "diamond";
            default -> "?";
        };
    }

    public static String swordName(int tier) {
        return switch (tier) {
            case 0 -> "no sword";
            case 1 -> "stone sword";
            case 2 -> "iron sword";
            case 3 -> "diamond sword";
            default -> "?";
        };
    }

    /** The item path after {@code minecraft:}, or null for an empty or absent slot. */
    private static String path(String id) {
        if (id == null || id.isEmpty()) return null;
        int colon = id.indexOf(':');
        return colon < 0 ? id : id.substring(colon + 1);
    }

    private static int armourTier(String id) {
        String p = path(id);
        if (p == null) return 0;
        int best = 0;
        for (String piece : new String[]{"_leggings", "_boots"}) {
            if (!p.endsWith(piece)) continue;
            String mat = p.substring(0, p.length() - piece.length());
            best = Math.max(best, switch (mat) {
                case "leather" -> 0;
                case "chainmail" -> 1;
                case "iron" -> 2;
                case "diamond" -> 3;
                default -> 0;
            });
        }
        return best;
    }

    private static int swordTier(String id) {
        String p = path(id);
        if (p == null) return 0;
        return switch (p) {
            case "stone_sword" -> 1;
            case "iron_sword" -> 2;
            case "diamond_sword" -> 3;
            default -> 0;
        };
    }
}
