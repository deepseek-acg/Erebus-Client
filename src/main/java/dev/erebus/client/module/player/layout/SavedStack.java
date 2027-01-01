package dev.erebus.client.module.player.layout;

import java.util.Set;

/**
 * What a layout remembers of a stack, and what it compares stacks by: which item it is, and what sets it apart from
 * others of its kind. Damage and amounts are left out on purpose: a worn sword is still the sword.
 *
 * @param item    the item's id. For an item that is nothing without what's in it (a potion, a tipped arrow) that is
 *                part of it, after a {@code |}: a potion of healing never stands in for one of strength.
 * @param variant its enchantments and its name, as one line; empty for a plain one
 */
public record SavedStack(String item, String variant) {
    /** How alike two stacks are, best first. */
    public enum Match { EXACT, SAME_ITEM, SAME_KIND }

    /** Things that do the same job whatever they're made of or colored: the last part of their id. */
    private static final Set<String> KINDS = Set.of("sword", "axe", "pickaxe", "shovel", "hoe", "spear", "helmet",
            "chestplate", "leggings", "boots", "golden_apple", "wool", "planks", "terracotta", "concrete", "bed");

    /** How well {@code other} does for this one, or null when it doesn't. */
    public Match match(SavedStack other) {
        if (item.equals(other.item)) return variant.equals(other.variant) ? Match.EXACT : Match.SAME_ITEM;
        String kind = kind();
        return kind != null && kind.equals(other.kind()) ? Match.SAME_KIND : null;
    }

    private String kind() {
        String id = item.substring(item.indexOf(':') + 1);
        // the longest ending first: an enchanted golden apple is a golden apple before it is an apple
        for (int i = -1; ; ) {
            String ending = id.substring(i + 1);
            if (KINDS.contains(ending)) return ending;
            i = id.indexOf('_', i + 1);
            if (i < 0) return null;
        }
    }
}
