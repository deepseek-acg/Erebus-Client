package dev.erebus.client.module;

import dev.erebus.client.render.font.Icon;

/** The groups a big category is split into, in the order they are listed. */
public enum ModuleGroup {
    CLICKS("Aim & clicks", Icon.AIM),
    KNOCKBACK("Knockback & combos", Icon.KEY_W),
    CRYSTALS("Crystals & anchors", Icon.CRYSTAL),
    WEAPONS("Mace, axe & spear", Icon.MACE),
    DEFENSE("Defense", Icon.SHIELD),
    HEALING("Healing & throwables", Icon.POTION),
    PACKETS("Packets", Icon.SIGNAL);

    public final String label;
    public final Icon icon;

    ModuleGroup(String label, Icon icon) {
        this.label = label;
        this.icon = icon;
    }
}
