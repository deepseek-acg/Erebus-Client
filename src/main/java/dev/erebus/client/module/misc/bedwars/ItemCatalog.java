package dev.erebus.client.module.misc.bedwars;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads item names from chat and the board into a clean name, a count, a category and a registry icon id. Pure
 * strings: the dossier and its tests use the same rules, and names the table does not know stay "Other" with no
 * invented icon.
 */
public final class ItemCatalog {
    public static final String GEAR = "Gear";
    public static final String TOOLS = "Tools";
    public static final String COMBAT = "Combat";
    public static final String RESOURCES = "Resources";
    public static final String BLOCKS = "Blocks";
    public static final String OTHER = "Other";

    private static final Pattern LEADING = Pattern.compile("^\\s*(\\d{1,4})\\s*[x×]?\\s+(.+)$");
    private static final Pattern TRAILING = Pattern.compile("^(.+?)\\s*[x×]\\s*(\\d{1,4})\\s*$");
    private static final String[] TEAM_UPGRADES = {"sharpened", "reinforced", "trap", "heal pool", "dragon", "forge",
            "miner", "alarm", "counter", "blindness", "mining fatigue"};
    private static final Pattern LEVEL = Pattern.compile("(?i)^(.+?)\\s+(I{1,3}|IV|V|\\d)$");
    /** The forge is the one upgrade with a name of its own for each level, in this order. */
    private static final List<String> FORGES = List.of("iron forge", "golden forge", "emerald forge", "molten forge");
    /** Standard BedWars shop pack sizes for blocks sold without a count in chat; a best guess, never a hard fact. */
    private static final Map<String, Integer> PACKS = Map.ofEntries(
            Map.entry("wool", 16), Map.entry("white wool", 16), Map.entry("wood", 16),
            Map.entry("planks", 16), Map.entry("oak planks", 16), Map.entry("hardened clay", 16),
            Map.entry("terracotta", 16), Map.entry("end stone", 12), Map.entry("obsidian", 4));
    private static final Map<String, String> ICONS = Map.ofEntries(
            Map.entry("iron", "iron_ingot"), Map.entry("gold", "gold_ingot"),
            Map.entry("emerald", "emerald"), Map.entry("diamond", "diamond"),
            Map.entry("wool", "white_wool"), Map.entry("white wool", "white_wool"),
            Map.entry("fire charge", "fire_charge"), Map.entry("fireball", "fire_charge"),
            Map.entry("fireballs", "fire_charge"), Map.entry("fire charges", "fire_charge"),
            Map.entry("golden apple", "golden_apple"), Map.entry("gapple", "golden_apple"),
            Map.entry("gapples", "golden_apple"), Map.entry("golden apples", "golden_apple"),
            Map.entry("ender pearl", "ender_pearl"), Map.entry("pearl", "ender_pearl"),
            Map.entry("ender pearls", "ender_pearl"), Map.entry("pearls", "ender_pearl"),
            Map.entry("tnt", "tnt"), Map.entry("bow", "bow"), Map.entry("crossbow", "crossbow"),
            Map.entry("water bucket", "water_bucket"), Map.entry("sponge", "sponge"),
            Map.entry("shears", "shears"), Map.entry("fishing rod", "fishing_rod"),
            Map.entry("snowball", "snowball"), Map.entry("snowballs", "snowball"),
            Map.entry("egg", "egg"), Map.entry("eggs", "egg"), Map.entry("potion", "potion"),
            Map.entry("potions", "potion"), Map.entry("wood", "oak_planks"), Map.entry("planks", "oak_planks"),
            Map.entry("oak planks", "oak_planks"), Map.entry("end stone", "end_stone"),
            Map.entry("glass", "glass"), Map.entry("obsidian", "obsidian"), Map.entry("stone", "stone"),
            Map.entry("ladder", "ladder"), Map.entry("ladders", "ladder"),
            Map.entry("iron golem", "iron_golem_spawn_egg"), Map.entry("golem", "iron_golem_spawn_egg"),
            Map.entry("dream defender", "iron_golem_spawn_egg"), Map.entry("bedbug", "silverfish_spawn_egg"),
            Map.entry("pop-up tower", "chest"), Map.entry("tower", "chest"), Map.entry("blocks", "stone"),
            Map.entry("diamond armor", "diamond_chestplate"), Map.entry("diamond armour", "diamond_chestplate"),
            Map.entry("iron armor", "iron_chestplate"), Map.entry("iron armour", "iron_chestplate"),
            Map.entry("chainmail armor", "chainmail_chestplate"),
            Map.entry("chainmail armour", "chainmail_chestplate"),
            Map.entry("leather armor", "leather_chestplate"), Map.entry("leather armour", "leather_chestplate"),
            Map.entry("magic milk", "milk_bucket"), Map.entry("bridge egg", "egg"),
            Map.entry("silverfish", "silverfish_spawn_egg"), Map.entry("compact tower", "chest"));

    private ItemCatalog() {
    }

    /** A team upgrade without its level ("reinforced armor") and that level, 1 when the name has none. */
    public record TeamUpgrade(String family, int level) {
    }

    /** A clean item name and how many were picked up or bought. */
    public record Parsed(String name, int count) {
    }

    /** Splits "2 Emeralds" or "Wool x12" into name and count; a label without a number counts as one. */
    public static Parsed parse(String raw) {
        if (raw == null) return new Parsed("", 1);
        String s = raw.trim();
        if (s.isEmpty()) return new Parsed("", 1);
        while (s.endsWith(".") || s.endsWith("!")) s = s.substring(0, s.length() - 1).trim();
        int count = 1;
        Matcher m = LEADING.matcher(s);
        if (m.matches()) {
            count = Integer.parseInt(m.group(1));
            s = m.group(2).trim();
        } else {
            m = TRAILING.matcher(s);
            if (m.matches()) {
                s = m.group(1).trim();
                count = Integer.parseInt(m.group(2));
            }
        }
        return new Parsed(canonical(s), Math.max(1, count));
    }

    /** A stable display name: resources become singular, other names keep their words with spacing cleaned. */
    public static String canonical(String raw) {
        if (raw == null) return "";
        String s = raw.trim().replaceAll("\\s+", " ");
        while (s.endsWith(".") || s.endsWith("!")) s = s.substring(0, s.length() - 1).trim();
        String low = s.toLowerCase(Locale.ROOT);
        return switch (low) {
            case "iron", "iron ingot", "iron ingots" -> "Iron";
            case "gold", "gold ingot", "gold ingots" -> "Gold";
            case "diamond", "diamonds" -> "Diamond";
            case "emerald", "emeralds" -> "Emerald";
            default -> s;
        };
    }

    /** Whether an entry names a raw resource (iron, gold, diamond or emerald), not a tool or armour made from it. */
    public static boolean isResource(String raw) {
        String name = parse(raw).name().toLowerCase(Locale.ROOT);
        return name.equals("iron") || name.equals("gold") || name.equals("diamond") || name.equals("emerald");
    }

    /** A broad group for the known-inventory list: resources, gear, tools, combat items, blocks or other. */
    public static String category(String raw) {
        String name = parse(raw).name().toLowerCase(Locale.ROOT);
        if (name.isEmpty()) return OTHER;
        if (name.contains("sharpened") || name.contains("reinforced") || name.contains("heal pool")
                || name.contains("dragon buff")) {
            return OTHER;
        }
        if (name.equals("iron") || name.equals("gold") || name.equals("diamond") || name.equals("emerald")) {
            return RESOURCES;
        }
        if (containsAny(name, "pickaxe", "shears", "shovel", "flint and steel", " axe")) return TOOLS;
        if (containsAny(name, "sword", "helmet", "chestplate", "leggings", "boots", "armor", "armour", "bow",
                "crossbow")) {
            return GEAR;
        }
        if (containsAny(name, "fire charge", "fireball", "tnt", "pearl", "golden apple", "gapple", "potion",
                "snowball", "egg", "water bucket", "sponge", "golem", "bedbug", "milk", "tower", "silverfish")) {
            return COMBAT;
        }
        if (containsAny(name, "wool", "plank", "obsidian", "end stone", "glass", "stone", "terracotta", "clay",
                "ladder", "wood", "block", "sandstone", "cobblestone", "concrete", "brick", "chest")) {
            return BLOCKS;
        }
        return OTHER;
    }

    /** A registry item id for common BedWars labels, a slug id for other labels, or "" when the label is blank. */
    public static String iconId(String raw) {
        if (raw == null) return "";
        String name = parse(raw).name();
        if (name.isEmpty()) return "";
        if (name.indexOf(':') >= 0) return name;
        String low = name.toLowerCase(Locale.ROOT);
        String known = ICONS.get(low);
        if (known != null) return "minecraft:" + known;
        if (low.endsWith("s") && !low.endsWith("ss") && !low.endsWith("glass") && !low.endsWith("shears")
                && !low.endsWith("boots") && !low.endsWith("leggings")) {
            known = ICONS.get(low.substring(0, low.length() - 1));
            if (known != null) return "minecraft:" + known;
        }
        String slug = low.replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (slug.isEmpty()) return "";
        return "minecraft:" + slug;
    }

    /**
     * How many units one bought item gives for the inventory guess: an explicit chat count wins, otherwise standard
     * BedWars block packs give their usual size and everything else gives one. Server shops can differ, so the
     * dossier labels this as an estimate.
     */
    public static int purchaseUnits(String raw) {
        Parsed parsed = parse(raw);
        if (parsed.name().isEmpty()) return parsed.count();
        if (raw != null && raw.matches(".*\\d.*")) return parsed.count();
        Integer pack = PACKS.get(parsed.name().toLowerCase(Locale.ROOT));
        return pack == null ? 1 : pack;
    }

    /** Whether a purchase names a team upgrade rather than an item a player carries. */
    public static boolean isTeamUpgrade(String name) {
        if (name == null) return false;
        String low = name.toLowerCase(Locale.ROOT);
        for (String word : TEAM_UPGRADES) {
            if (low.contains(word)) return true;
        }
        return false;
    }

    /** Which upgrade a name is a level of: "Reinforced Armor II" and "Reinforced Armor 2" are the same one. */
    public static TeamUpgrade teamUpgrade(String name) {
        String low = name.trim().toLowerCase(Locale.ROOT);
        int forge = FORGES.indexOf(low);
        if (forge >= 0) return new TeamUpgrade("forge", forge + 1);
        Matcher m = LEVEL.matcher(low);
        return m.matches() ? new TeamUpgrade(m.group(1), BedwarsTexts.roman(m.group(2))) : new TeamUpgrade(low, 1);
    }

    /** Whether BedWars gives a bought item back after a death: tools and armour, not swords and bows. */
    public static boolean keptOnDeath(String raw) {
        String category = category(raw);
        String name = parse(raw).name().toLowerCase(Locale.ROOT);
        return TOOLS.equals(category) || GEAR.equals(category) && !name.contains("sword") && !name.contains("bow");
    }

    /** A readable name from a lower-case label such as "iron pickaxe" or "fire charge". */
    public static String titleCase(String label) {
        if (label == null || label.isBlank()) return "";
        StringBuilder sb = new StringBuilder();
        for (String word : label.trim().split("\\s+")) {
            if (word.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return sb.toString();
    }

    private static boolean containsAny(String text, String... needles) {
        for (String needle : needles) {
            if (needle.startsWith(" ")) {
                if (text.endsWith(needle) || text.contains(needle)) return true;
            } else if (text.contains(needle)) {
                return true;
            }
        }
        return false;
    }
}
