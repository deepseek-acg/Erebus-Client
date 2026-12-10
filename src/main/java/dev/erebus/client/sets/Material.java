package dev.erebus.client.sets;

import java.util.Locale;

/**
 * A kind of PvP item that tells one kit from another. Auto detect sees which of these are in the inventory, hotbar,
 * offhand and armour, and each module set lists the ones its gamemode's kit carries.
 *
 * <p>The weight is how much the item says about the gamemode: an end crystal or a mace all but names it, an ender pearl
 * or a golden apple is in nearly every kit.
 */
public enum Material {
    CRYSTAL("End crystals", 4),
    OBSIDIAN("Obsidian", 1),
    ANCHOR("Respawn anchors", 3),
    GLOWSTONE("Glowstone", 0.5),
    TOTEM("Totems", 1.5),
    PEARL("Ender pearls", 0.5),
    WIND_CHARGE("Wind charges", 1.5),
    MACE("Mace", 4),
    SPEAR("Spear", 3),
    SWORD("Sword", 1),
    AXE("Axe", 1.5),
    SHIELD("Shield", 1.5),
    BOW("Bow or crossbow", 1),
    HEAL_SPLASH("Splash healing potions", 3),
    BUFF_SPLASH("Other splash potions", 1),
    GAPPLE("Golden apples", 0.5),
    XP("Bottles o' enchanting", 1),
    LAVA("Lava buckets", 2),
    COBWEB("Cobwebs", 2),
    ELYTRA("Elytra", 1),
    NETHERITE("Netherite armour", 1);

    public final String label;
    public final double weight;
    /** The name saved in sets.json (stable across renames of the label). */
    public final String id;

    Material(String label, double weight) {
        this.label = label;
        this.weight = weight;
        this.id = name().toLowerCase(Locale.ROOT);
    }

    /** The material saved under {@code id}, or null. */
    public static Material byId(String id) {
        for (Material m : values()) if (m.id.equals(id)) return m;
        return null;
    }
}
