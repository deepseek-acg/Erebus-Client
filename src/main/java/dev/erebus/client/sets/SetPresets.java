package dev.erebus.client.sets;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static dev.erebus.client.sets.Material.*;

/**
 * The default module sets, one per common PvP gamemode (the ones duel servers and tier lists rank: Crystal, Sword, Axe,
 * UHC, Pot, Neth Pot, SMP and Mace), and which kit items each combat module works with.
 *
 * <p>Each set's items are what that gamemode's kit usually carries, so auto detect can tell them apart: UHC is Axe's kit
 * plus lava and cobwebs, Neth Pot is Pot's plus totems, experience and netherite.
 */
public final class SetPresets {
    private SetPresets() {
    }

    /** One default set: its id (kept in the saved set so it can be reset), name, modules and kit items. */
    public record Preset(String id, String name, List<String> modules, Set<Material> materials) {
        public ModuleSet create() {
            ModuleSet s = new ModuleSet(name);
            s.modules.addAll(modules);
            s.materials.addAll(materials);
            s.preset = id;
            return s;
        }
    }

    /** The melee modules every sword or axe gamemode uses. */
    private static final List<String> MELEE = List.of("Trigger Bot", "Aim Assist", "W Tap", "Velocity", "Hit Select");

    private static List<String> melee(String... more) {
        List<String> l = new ArrayList<>(List.of(more));
        l.addAll(MELEE);
        return List.copyOf(l);
    }

    public static final List<Preset> ALL = List.of(
            new Preset("crystal", "Crystal",
                    List.of("Crystal Aura", "Anti Crystal", "Auto Hit Crystal", "Anchor Aura", "Auto Totem", "Anti D-Tap"),
                    EnumSet.of(CRYSTAL, OBSIDIAN, ANCHOR, GLOWSTONE, TOTEM, PEARL, XP, GAPPLE, NETHERITE)),
            new Preset("sword", "Sword", melee("Auto P-Crit"), EnumSet.of(SWORD)),
            new Preset("axe", "Axe", melee("Shield Breaker"), EnumSet.of(AXE, SHIELD, SWORD, BOW)),
            new Preset("uhc", "UHC", melee("Shield Breaker", "Auto P-Crit"),
                    EnumSet.of(SWORD, AXE, SHIELD, BOW, LAVA, COBWEB, GAPPLE)),
            new Preset("pot", "Pot", melee("Auto Pot"), EnumSet.of(SWORD, HEAL_SPLASH, BUFF_SPLASH, PEARL)),
            new Preset("nethpot", "Neth Pot", melee("Auto Pot", "Auto Totem"),
                    EnumSet.of(SWORD, HEAL_SPLASH, BUFF_SPLASH, TOTEM, XP, GAPPLE, NETHERITE, PEARL)),
            new Preset("smp", "SMP", melee("Shield Breaker", "Auto Shield", "Auto Totem", "Auto Pot"),
                    EnumSet.of(SWORD, AXE, SHIELD, TOTEM, PEARL, GAPPLE, XP, NETHERITE, BUFF_SPLASH)),
            new Preset("mace", "Mace",
                    List.of("Auto Mace", "Auto Stun Slam", "Shield Nuker", "Shield Breaker", "Auto Shield", "Wind Jump",
                            "Auto Totem", "Aim Assist", "Hit Select", "Velocity"),
                    EnumSet.of(MACE, WIND_CHARGE, AXE, SHIELD, SWORD, TOTEM, PEARL, ELYTRA)),
            // no kit: a 1.8 fight looks like Sword by its items, and which side to be on isn't for a kit to decide
            new Preset("legacy", "1.8", List.of("Auto Clicker (1.8)", "Sprint Reset", "Auto Block", "Velocity", "Auto Rod",
                    "Auto Heal", "Aim Assist"),
                    EnumSet.noneOf(Material.class)));

    /** The default set with this id, or null. */
    public static Preset byId(String id) {
        for (Preset p : ALL) if (p.id.equals(id)) return p;
        return null;
    }

    /** The kit items a module works with, for a new set's starting items. */
    private static final Map<String, Set<Material>> NEEDS = Map.ofEntries(
            Map.entry("Crystal Aura", EnumSet.of(CRYSTAL, OBSIDIAN)),
            Map.entry("Anti Crystal", EnumSet.of(OBSIDIAN)),
            Map.entry("Auto Hit Crystal", EnumSet.of(CRYSTAL, PEARL)),
            Map.entry("Anchor Aura", EnumSet.of(ANCHOR, GLOWSTONE)),
            Map.entry("Safe Anchor", EnumSet.of(ANCHOR, GLOWSTONE)),
            Map.entry("Auto Totem", EnumSet.of(TOTEM)),
            Map.entry("Anti D-Tap", EnumSet.of(TOTEM)),
            Map.entry("Auto Pot", EnumSet.of(HEAL_SPLASH)),
            Map.entry("Auto Pearl", EnumSet.of(PEARL)),
            Map.entry("Pearl Catch", EnumSet.of(PEARL, WIND_CHARGE)),
            Map.entry("Auto Mace", EnumSet.of(MACE)),
            Map.entry("Auto Stun Slam", EnumSet.of(MACE, AXE)),
            Map.entry("Shield Nuker", EnumSet.of(MACE)),
            Map.entry("Shield Breaker", EnumSet.of(AXE)),
            Map.entry("Auto Shield", EnumSet.of(SHIELD)),
            Map.entry("Wind Jump", EnumSet.of(WIND_CHARGE)),
            Map.entry("Attribute Swap", EnumSet.of(SPEAR)),
            Map.entry("Auto Mend", EnumSet.of(XP)),
            Map.entry("Elytra Fly", EnumSet.of(ELYTRA)));

    /** The kit items the given modules work with together. */
    public static Set<Material> needs(Iterable<String> modules) {
        Set<Material> out = EnumSet.noneOf(Material.class);
        for (String m : modules) {
            Set<Material> n = NEEDS.get(m);
            if (n != null) out.addAll(n);
        }
        return out;
    }
}
