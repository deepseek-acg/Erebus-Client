package dev.erebus.client.sets;

import dev.erebus.client.setting.KeybindSetting;

import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * A named set of modules for one purpose (a PvP gamemode, building, travelling), with the kit items auto detect matches
 * it by and an optional key that switches straight to it.
 */
public final class ModuleSet {
    /** Longest name a set can have. */
    public static final int NAME_MAX = 32;

    public String name;
    /** The modules that are on while this set is active, by name. */
    public final Set<String> modules = new LinkedHashSet<>();
    /** The kit items auto detect picks this set by; none keeps it out of auto detect. */
    public final Set<Material> materials = EnumSet.noneOf(Material.class);
    /** A key that switches straight to this set, or {@link KeybindSetting#NONE}. */
    public int key = KeybindSetting.NONE;
    /** The default set this one started as, so it can be reset to it; null for a set the player made. */
    public String preset;

    public ModuleSet(String name) {
        this.name = name;
    }

    public ModuleSet copy(String newName) {
        ModuleSet c = new ModuleSet(newName);
        c.modules.addAll(modules);
        c.materials.addAll(materials);
        return c;
    }
}
