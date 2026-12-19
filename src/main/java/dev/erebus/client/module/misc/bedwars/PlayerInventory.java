package dev.erebus.client.module.misc.bedwars;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Builds the dossier's full known-inventory report for one player: equipped slots, held items, tools and combat
 * items, every item ever seen in their hands or armour, and every bought or picked-up item with its accumulated
 * count. Equipped slots disappear after a final kill, while the history stays; a line without an observation keeps
 * its age so old knowledge never reads as current.
 */
public final class PlayerInventory {
    private PlayerInventory() {
    }

    /** One row: its group ("Equipped", "Held", "Seen", "Bought", "Picked up"...), label, detail and icon id. */
    public record Line(String group, String label, String detail, String iconId) {
    }

    /** The full line list, how many rows each group has, and the resource totals line. */
    public record Report(List<Line> lines, Map<String, Integer> counts, String resourceLine) {
    }

    public static Report of(PlayerIntel p, long now) {
        List<Line> lines = new ArrayList<>();
        if (p == null) return new Report(List.of(), Map.of(), "No equipment, items or pickups seen yet");
        Set<String> current = new LinkedHashSet<>();
        if (p.worn != null) {
            GearReader.Seen s = p.worn.value();
            long at = p.worn.seenAt();
            addSlot(lines, current, "Equipped", "Head", s.helmet(), at, now);
            addSlot(lines, current, "Equipped", "Chest", s.chest(), at, now);
            addSlot(lines, current, "Equipped", "Legs", s.legs(), at, now);
            addSlot(lines, current, "Equipped", "Feet", s.boots(), at, now);
            addSlot(lines, current, "Held", "Main hand", s.mainHand(), at, now);
            addSlot(lines, current, "Held", "Off hand", s.offHand(), at, now);
        }
        GearReader.Gear g = p.gear == null ? null : p.gear.value();
        if (g != null) {
            String seen = "seen " + IntelGraphicsAge.age(p.gear.seenAt(), now);
            for (String tool : g.tools()) {
                String label = ItemCatalog.titleCase(tool);
                lines.add(new Line("Tools", label, seen, ItemCatalog.iconId(label)));
                current.add(label.toLowerCase(Locale.ROOT));
            }
            for (String special : g.specials()) {
                String label = ItemCatalog.titleCase(special);
                lines.add(new Line("Combat", label, seen, ItemCatalog.iconId(label)));
                current.add(label.toLowerCase(Locale.ROOT));
            }
        }
        List<Map.Entry<String, Fact<String>>> seen = new ArrayList<>(p.seen.entrySet());
        seen.sort((a, b) -> Long.compare(b.getValue().seenAt(), a.getValue().seenAt()));
        for (Map.Entry<String, Fact<String>> e : seen) {
            String label = e.getKey();
            lines.add(new Line("Seen", label, "seen " + IntelGraphicsAge.age(e.getValue().seenAt(), now),
                    ItemCatalog.iconId(label)));
        }
        List<Map.Entry<String, Integer>> bought = sortedByCount(p.boughtTotals);
        for (Map.Entry<String, Integer> e : bought) {
            long at = latestFor(p.bought, e.getKey());
            lines.add(new Line("Bought", e.getKey(), "×" + e.getValue() + ageSuffix(at, now),
                    ItemCatalog.iconId(e.getKey())));
        }
        List<Map.Entry<String, Integer>> collected = sortedByCount(p.collectedTotals);
        for (Map.Entry<String, Integer> e : collected) {
            long at = latestFor(p.collected, e.getKey());
            lines.add(new Line("Picked up", e.getKey(), "×" + e.getValue() + ageSuffix(at, now),
                    ItemCatalog.iconId(e.getKey())));
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Line l : lines) counts.merge(l.group(), 1, Integer::sum);
        List<Map.Entry<String, Integer>> resources = new ArrayList<>();
        for (Map.Entry<String, Integer> e : p.collectedTotals.entrySet()) {
            if (ItemCatalog.isResource(e.getKey())) resources.add(e);
        }
        resources.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        StringBuilder total = new StringBuilder();
        for (Map.Entry<String, Integer> e : resources) {
            if (!total.isEmpty()) total.append(" · ");
            total.append(e.getKey()).append(" ×").append(e.getValue());
        }
        String resourceLine;
        if (!total.isEmpty()) resourceLine = total.toString();
        else if (lines.isEmpty()) resourceLine = "No equipment, items or pickups seen yet";
        else resourceLine = "No resource pickups seen";
        return new Report(List.copyOf(lines), counts, resourceLine);
    }

    private static void addSlot(List<Line> lines, Set<String> current, String group, String slot, String id,
                                long at, long now) {
        if (id == null || id.isEmpty()) return;
        String label = GearReader.itemName(id);
        lines.add(new Line(group, label, slot + " · " + IntelGraphicsAge.age(at, now), id));
        current.add(label.toLowerCase(Locale.ROOT));
    }

    private static List<Map.Entry<String, Integer>> sortedByCount(Map<String, Integer> map) {
        List<Map.Entry<String, Integer>> out = new ArrayList<>(map.entrySet());
        out.sort(Comparator.<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue).reversed()
                .thenComparing(Map.Entry::getKey));
        return out;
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

    private static String ageSuffix(long at, long now) {
        return at > 0 ? " · last " + IntelGraphicsAge.age(at, now) : "";
    }

    /** Small age formatter kept here so this pure class needs no UI import. */
    private static final class IntelGraphicsAge {
        static String age(long at, long now) {
            long sec = Math.max(0, (now - at) / 1000);
            if (sec < 2) return "now";
            if (sec < 60) return sec + "s ago";
            long min = sec / 60;
            if (min < 60) return min + "m ago";
            return (min / 60) + "h ago";
        }
    }
}
