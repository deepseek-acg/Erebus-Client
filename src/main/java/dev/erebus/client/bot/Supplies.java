package dev.erebus.client.bot;

import java.util.List;

/**
 * What we carry that decides a crystal fight. Totems are kept apart by place: the one in the offhand saves us now, one
 * in the hotbar is a key away, and the rest need an open inventory.
 *
 * @param totems   all of them, the offhand and the hotbar included
 * @param crystals end crystals; like everything below, wherever they are
 * @param apples   golden apples, enchanted ones included
 */
public record Supplies(boolean offhandTotem, int hotbarTotems, int totems, int crystals, int obsidian, int anchors,
                       int glowstone, int apples, int pearls) {
    private static final String TOTEM = "minecraft:totem_of_undying";

    /** One slot: the item's id and how many. */
    public record Stack(String item, int count) {
    }

    /** Counts the nine hotbar slots, the rest of the inventory and the offhand. */
    public static Supplies of(List<Stack> hotbar, List<Stack> rest, Stack offhand) {
        List<List<Stack>> all = List.of(hotbar, rest, List.of(offhand));
        return new Supplies(count(List.of(List.of(offhand)), TOTEM) > 0, count(List.of(hotbar), TOTEM),
                count(all, TOTEM),
                count(all, "minecraft:end_crystal"), count(all, "minecraft:obsidian"),
                count(all, "minecraft:respawn_anchor"), count(all, "minecraft:glowstone"),
                count(all, "minecraft:golden_apple") + count(all, "minecraft:enchanted_golden_apple"),
                count(all, "minecraft:ender_pearl"));
    }

    private static int count(List<List<Stack>> places, String item) {
        int n = 0;
        for (List<Stack> place : places) for (Stack s : place) if (s.item().equals(item)) n += s.count();
        return n;
    }
}
