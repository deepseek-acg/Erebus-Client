package dev.erebus.client.module.misc.bedwars;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Builds the dossier's best-guess current inventory for one player. It compares what the player received (chat
 * purchases and pickups) with what they used: items in their hands, worn armour, upgraded gear that replaced old
 * tiers, permanent tools, and everything a death took. The result is a guess, not a copy of the real inventory:
 * exact equipped and held slots stay separate, carried rows start with the estimated count and say what the guess
 * is based on, and a final kill leaves nothing carried.
 */
public final class PlayerInventory {
    /** Groups in display order: exact slots first, then carried items by kind. */
    private static final List<String> GROUP_ORDER = List.of("Equipped", "Held", "Resources", "Tools", "Gear",
            "Blocks", "Combat", "Other");
    private static final String[] ARMOR_TIERS = {"", "Chainmail", "Iron", "Diamond"};
    private static final String[] SWORD_TIERS = {"", "Stone", "Iron", "Diamond"};
    private static final String[] SWORD_NAMES = {"", "Stone Sword", "Iron Sword", "Diamond Sword"};

    private PlayerInventory() {
    }

    /** One row: its group, label, detail and icon id. */
    public record Line(String group, String label, String detail, String iconId) {
    }

    /** The full line list, how many rows each group has, and the resource estimate line. */
    public record Report(List<Line> lines, Map<String, Integer> counts, String resourceLine) {
    }

    /** Running estimate for one carried item: what arrived, what is in use, and when it was last seen. */
    private static final class Est {
        String label;
        int received;
        int used;
        int bought;
        int picked;
        long at;
    }

    /** One permanent tool from purchases or the last gear reading; the best pickaxe or axe tier is kept. */
    private static final class ToolEst {
        String label;
        String type;
        int tier;
        boolean seen;
        boolean bought;
        long at;
    }

    public static Report of(PlayerIntel p, long now) {
        List<PlayerInventory.Line> lines = new ArrayList<>();
        if (p == null) return new Report(List.of(), Map.of(), "No inventory guess yet");
        if (p.life != null && p.life.value() == PlayerIntel.Life.FINAL) {
            return new Report(List.of(), Map.of(), "Nothing carried · final kill");
        }
        if (p.worn != null) {
            GearReader.Seen s = p.worn.value();
            long at = p.worn.seenAt();
            addSlot(lines, "Equipped", "Head", s.helmet(), at, now);
            addSlot(lines, "Equipped", "Chest", s.chest(), at, now);
            addSlot(lines, "Equipped", "Legs", s.legs(), at, now);
            addSlot(lines, "Equipped", "Feet", s.boots(), at, now);
            addSlot(lines, "Held", "Main hand", s.mainHand(), at, now);
            addSlot(lines, "Held", "Off hand", s.offHand(), at, now);
        }

        GearReader.Gear g = p.gear == null ? null : p.gear.value();
        int armorTier = currentArmorTier(p, g);
        int swordTier = currentSwordTier(p, g);
        String currentArmor = armorTier > 0 ? ARMOR_TIERS[armorTier] + " Armor" : null;
        String currentSword = swordTier > 0 ? SWORD_NAMES[swordTier] : null;
        // Only worn gear is outside the carried inventory. Held stacks are not consumed by being held, so the
        // carried guess still counts them and the exact Held slots show what is in each hand right now.
        Map<String, Integer> inUse = new LinkedHashMap<>();
        if (currentArmor != null) inUse.merge(key(currentArmor), 1, Integer::sum);
        if (currentSword != null) inUse.merge(key(currentSword), 1, Integer::sum);

        Map<String, Est> estimates = new LinkedHashMap<>();
        Map<String, ToolEst> tools = new LinkedHashMap<>();
        boolean lostResources = collectReceipts(p, estimates, tools);
        collectSeenTools(g, p.gear == null ? 0 : p.gear.seenAt(), tools);
        applyGearTiers(estimates, armorTier, swordTier);
        for (Map.Entry<String, Est> e : estimates.entrySet()) {
            Est est = e.getValue();
            if (ItemCatalog.TOOLS.equals(ItemCatalog.category(est.label))) continue;
            int used = Math.min(est.received, est.used + inUse.getOrDefault(e.getKey(), 0));
            int carried = est.received - used;
            if (carried <= 0) continue;
            String group = groupFor(est.label);
            String detail = "×" + carried + " · " + basis(est, used) + staleSuffix(est.at, now);
            lines.add(new PlayerInventory.Line(group, est.label, detail, ItemCatalog.iconId(est.label)));
        }
        addToolLines(lines, tools, now);
        sortCarried(lines);
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (PlayerInventory.Line l : lines) counts.merge(l.group(), 1, Integer::sum);
        String resourceLine = resourceLine(p, estimates, lostResources);
        return new Report(List.copyOf(lines), counts, resourceLine);
    }

    private static boolean collectReceipts(PlayerIntel p, Map<String, Est> out, Map<String, ToolEst> tools) {
        List<PlayerIntel.Receipt> receipts = p.receipts.isEmpty() ? fallbackReceipts(p) : p.receipts;
        boolean lostResources = false;
        for (PlayerIntel.Receipt r : receipts) {
            if (ItemCatalog.isTeamUpgrade(r.name())) continue;
            String label = cleanLabel(r.name());
            if (label.isEmpty()) continue;
            String category = ItemCatalog.category(label);
            boolean permanent = ItemCatalog.GEAR.equals(category) || ItemCatalog.TOOLS.equals(category);
            if (!permanent && p.lastDeathAt > 0 && r.at() <= p.lastDeathAt) {
                if (ItemCatalog.RESOURCES.equals(category)) lostResources = true;
                continue;
            }
            if (ItemCatalog.TOOLS.equals(category)) {
                addTool(tools, label, r.bought(), false, r.at());
                continue;
            }
            Est est = out.computeIfAbsent(key(label), k -> new Est());
            if (est.label == null) est.label = label;
            est.received += r.units();
            if (r.bought()) est.bought += r.units();
            else est.picked += r.units();
            est.at = Math.max(est.at, r.at());
        }
        return lostResources;
    }

    private static List<PlayerIntel.Receipt> fallbackReceipts(PlayerIntel p) {
        List<PlayerIntel.Receipt> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : p.boughtTotals.entrySet()) {
            if (e.getValue() != null && e.getValue() > 0) {
                // legacy totals count purchases, not units; apply the pack guess for block names
                int units = e.getValue() * Math.max(1, ItemCatalog.purchaseUnits(e.getKey()));
                out.add(new PlayerIntel.Receipt(e.getKey(), units, true, latestFor(p.bought, e.getKey())));
            }
        }
        for (Map.Entry<String, Integer> e : p.collectedTotals.entrySet()) {
            if (e.getValue() != null && e.getValue() > 0) {
                out.add(new PlayerIntel.Receipt(e.getKey(), e.getValue(), false,
                        latestFor(p.collected, e.getKey())));
            }
        }
        return out;
    }

    /** Marks received armour and swords that are in use or were replaced by a better tier the player now wears. */
    private static void applyGearTiers(Map<String, Est> estimates, int armorTier, int swordTier) {
        for (Est est : estimates.values()) {
            String low = est.label.toLowerCase(Locale.ROOT);
            if (low.endsWith(" armor")) {
                if (armorTier(est.label) < armorTier) est.used = est.received;
            } else if (low.endsWith(" sword")) {
                if (swordTier(est.label) < swordTier) est.used = est.received;
            }
        }
    }

    private static int currentArmorTier(PlayerIntel p, GearReader.Gear g) {
        int tier = g != null ? g.armour() : 0;
        if (p.worn != null) {
            GearReader.Seen s = p.worn.value();
            for (String id : new String[]{s.helmet(), s.chest(), s.legs(), s.boots()}) {
                tier = Math.max(tier, armorMaterialTier(id));
            }
        }
        return tier;
    }

    private static int armorMaterialTier(String id) {
        if (id == null) return 0;
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        if (path.startsWith("diamond_")) return 3;
        if (path.startsWith("iron_")) return 2;
        if (path.startsWith("chainmail_")) return 1;
        return 0;
    }

    private static int currentSwordTier(PlayerIntel p, GearReader.Gear g) {
        int tier = g != null ? g.sword() : 0;
        if (p.worn != null) {
            String main = p.worn.value().mainHand();
            if (main != null) {
                String path = main.contains(":") ? main.substring(main.indexOf(':') + 1) : main;
                if (path.equals("diamond_sword")) tier = Math.max(tier, 3);
                else if (path.equals("iron_sword")) tier = Math.max(tier, 2);
                else if (path.equals("stone_sword")) tier = Math.max(tier, 1);
            }
        }
        return tier;
    }

    private static int armorTier(String label) {
        String low = label.toLowerCase(Locale.ROOT);
        if (low.startsWith("diamond")) return 3;
        if (low.startsWith("iron")) return 2;
        if (low.startsWith("chainmail")) return 1;
        return 0;
    }

    private static int swordTier(String label) {
        String low = label.toLowerCase(Locale.ROOT);
        if (low.startsWith("diamond")) return 3;
        if (low.startsWith("iron")) return 2;
        if (low.startsWith("stone")) return 1;
        return 0;
    }

    private static void collectSeenTools(GearReader.Gear g, long at, Map<String, ToolEst> tools) {
        if (g == null) return;
        for (String tool : g.tools()) {
            String label = cleanLabel(tool);
            if (!label.isEmpty()) addTool(tools, label, false, true, at);
        }
    }

    private static void addTool(Map<String, ToolEst> tools, String label, boolean bought, boolean seen, long at) {
        String type = toolType(label);
        int tier = toolTier(label);
        String bucket = type.equals("pickaxe") || type.equals("axe") ? type : key(label);
        ToolEst cur = tools.get(bucket);
        if (cur == null) {
            cur = new ToolEst();
            cur.type = type;
            tools.put(bucket, cur);
        }
        if (tier > cur.tier) {
            cur.tier = tier;
            cur.label = label;
            cur.bought = false;
            cur.seen = false;
        }
        if (cur.label == null || key(cur.label).equals(key(label)) || tier >= cur.tier) {
            if (cur.label == null) cur.label = label;
            if (bought && tier >= cur.tier) cur.bought = true;
            if (seen && tier >= cur.tier) cur.seen = true;
            cur.at = Math.max(cur.at, at);
        }
    }

    private static String toolType(String label) {
        String low = label.toLowerCase(Locale.ROOT);
        if (low.contains("pickaxe")) return "pickaxe";
        if (low.endsWith("axe") || low.contains(" axe")) return "axe";
        return "single";
    }

    private static int toolTier(String label) {
        String low = label.toLowerCase(Locale.ROOT);
        if (low.startsWith("wooden")) return 1;
        if (low.startsWith("stone")) return 2;
        if (low.startsWith("iron")) return 3;
        if (low.startsWith("diamond")) return 4;
        if (low.startsWith("golden") || low.startsWith("gold")) return 5;
        if (low.startsWith("netherite")) return 6;
        return 0;
    }

    private static void addToolLines(List<PlayerInventory.Line> lines, Map<String, ToolEst> tools, long now) {
        List<ToolEst> sorted = new ArrayList<>(tools.values());
        sorted.sort(Comparator.comparing((ToolEst t) -> t.label == null ? "" : t.label));
        for (ToolEst t : sorted) {
            if (t.label == null || t.label.isEmpty()) continue;
            String basis = t.seen && t.bought ? "bought · seen in hand" : t.seen ? "seen in hand" : "bought";
            String detail = "×1 · " + basis + staleSuffix(t.at, now);
            lines.add(new PlayerInventory.Line("Tools", t.label, detail, ItemCatalog.iconId(t.label)));
        }
    }

    private static void sortCarried(List<PlayerInventory.Line> lines) {
        lines.sort((a, b) -> {
            int ga = GROUP_ORDER.indexOf(a.group());
            int gb = GROUP_ORDER.indexOf(b.group());
            if (ga != gb) return Integer.compare(ga < 0 ? 99 : ga, gb < 0 ? 99 : gb);
            int ca = countOf(a.detail());
            int cb = countOf(b.detail());
            if (ca != cb) return Integer.compare(cb, ca);
            return a.label().compareToIgnoreCase(b.label());
        });
    }

    private static int countOf(String detail) {
        if (detail == null || detail.length() < 2 || detail.charAt(0) != '×') return 0;
        int end = 1;
        while (end < detail.length() && Character.isDigit(detail.charAt(end))) end++;
        try {
            return Integer.parseInt(detail.substring(1, end));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String basis(Est est, int used) {
        StringBuilder sb = new StringBuilder();
        if (est.bought > 0 && est.picked > 0) {
            sb.append("received ").append(est.received).append(" (").append(est.bought).append(" bought, ")
                    .append(est.picked).append(" picked up)");
        } else if (est.bought > 0) {
            sb.append("bought ").append(est.bought);
        } else {
            sb.append("picked up ").append(est.picked);
        }
        if (used > 0) sb.append(", ").append(used).append(" equipped");
        return sb.toString();
    }

    private static String resourceLine(PlayerIntel p, Map<String, Est> estimates, boolean lostResources) {
        List<Est> resources = new ArrayList<>();
        for (Map.Entry<String, Est> e : estimates.entrySet()) {
            if (ItemCatalog.RESOURCES.equals(ItemCatalog.category(e.getValue().label))) {
                resources.add(e.getValue());
            }
        }
        resources.sort(Comparator.comparingInt((Est e) -> -e.received).thenComparing(e -> e.label));
        StringBuilder total = new StringBuilder();
        for (Est e : resources) {
            if (!total.isEmpty()) total.append(" · ");
            total.append(e.label).append(" ×").append(e.received);
        }
        if (!total.isEmpty()) return total.toString();
        boolean everLooted = false;
        for (String name : p.collectedTotals.keySet()) {
            if (ItemCatalog.isResource(name)) everLooted = true;
        }
        if (everLooted && p.lastDeathAt > 0) return "No resources left after last death";
        if (lostResources) return "No resources left after last death";
        boolean anyInventory = p.worn != null || p.gear != null || !p.collectedTotals.isEmpty()
                || !p.boughtTotals.isEmpty();
        if (!anyInventory) return "No inventory guess yet";
        return "No resource pickups seen";
    }

    private static String groupFor(String label) {
        return switch (ItemCatalog.category(label)) {
            case ItemCatalog.GEAR -> "Gear";
            case ItemCatalog.RESOURCES -> "Resources";
            case ItemCatalog.BLOCKS -> "Blocks";
            case ItemCatalog.COMBAT -> "Combat";
            case ItemCatalog.TOOLS -> "Tools";
            default -> "Other";
        };
    }

    /** Clean display name: proper spacing, armour spelled the same way, and common purchase aliases merged. */
    private static String cleanLabel(String raw) {
        String name = GearReader.itemName(raw);
        if (name.equals("?") || name.isEmpty()) {
            ItemCatalog.Parsed parsed = ItemCatalog.parse(raw);
            name = parsed.name();
        }
        if (name.isEmpty()) return "";
        String low = name.toLowerCase(Locale.ROOT).trim();
        if (low.endsWith(" armour")) low = low.substring(0, low.length() - " armour".length()) + " armor";
        return switch (low) {
            case "fireball", "fireballs", "fire charges" -> "Fire Charge";
            case "gapple", "gapples", "golden apples" -> "Golden Apple";
            case "pearl", "pearls", "ender pearls" -> "Ender Pearl";
            case "diamonds" -> "Diamond";
            case "emeralds" -> "Emerald";
            case "iron ingot", "iron ingots" -> "Iron";
            case "gold ingot", "gold ingots" -> "Gold";
            case "tnt" -> "TNT";
            case "oak planks", "wood", "planks" -> "Wood";
            default -> ItemCatalog.titleCase(low);
        };
    }

    private static String key(String label) {
        return label == null ? "" : label.trim().toLowerCase(Locale.ROOT);
    }

    private static void addSlot(List<PlayerInventory.Line> lines, String group, String slot, String id, long at,
                                long now) {
        if (id == null || id.isEmpty()) return;
        String label = GearReader.itemName(id);
        lines.add(new PlayerInventory.Line(group, label, slot + " · " + age(at, now), id));
    }

    private static long latestFor(Map<String, Fact<String>> facts, String name) {
        long best = 0;
        for (Map.Entry<String, Fact<String>> e : facts.entrySet()) {
            if (e.getKey().equalsIgnoreCase(name) || ItemCatalog.canonical(e.getKey()).equalsIgnoreCase(name)) {
                best = Math.max(best, e.getValue().seenAt());
            }
        }
        return best;
    }

    private static String staleSuffix(long at, long now) {
        long sec = Math.max(0, (now - at) / 1000);
        return at > 0 && sec >= 60 ? " · " + age(at, now) : "";
    }

    private static String age(long at, long now) {
        long sec = Math.max(0, (now - at) / 1000);
        if (sec < 2) return "now";
        if (sec < 60) return sec + "s ago";
        long min = sec / 60;
        if (min < 60) return min + "m ago";
        return (min / 60) + "h ago";
    }
}
