package dev.erebus.client.input;

import com.mojang.blaze3d.platform.InputConstants;
import dev.erebus.client.Erebus;
import dev.erebus.client.LegacyMode;
import dev.erebus.client.hud.HudElement;
import dev.erebus.client.macro.Macro;
import dev.erebus.client.macro.Macros;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.ModuleManager;
import dev.erebus.client.sets.ModuleSet;
import dev.erebus.client.sets.ModuleSets;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.setting.Setting;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;

import java.util.ArrayList;
import java.util.List;

/** What every key does: the game's own controls, other mods' and everything in Erebus that has a key. */
public final class KeyUses {
    /**
     * One thing a key does.
     *
     * @param owner the setting, macro, set or key mapping the key belongs to
     */
    public record Use(int key, Object owner, String name) {
    }

    private KeyUses() {
    }

    /** Everything that has a key right now. Modules that are hidden, or not on the open side, are left out. */
    public static List<Use> all() {
        List<Use> out = new ArrayList<>();
        for (KeyMapping k : Minecraft.getInstance().options.keyMappings) {
            // debug keys only count together with F3, and the creative ones in the creative inventory
            if (k.getCategory() == KeyMapping.Category.DEBUG || k.getCategory() == KeyMapping.Category.CREATIVE) {
                continue;
            }
            InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(k);
            if (bound.getType() == InputConstants.Type.KEYBOARD) {
                out.add(new Use(bound.getValue(), k, I18n.get(k.getName())));
            }
        }
        boolean legacy = LegacyMode.active();
        for (Module m : Erebus.modules().all()) {
            if (!ModuleManager.onSide(m, legacy)) continue;
            out.add(new Use(m.keybind.get(), m.keybind, m.name));
            settings(out, m.settings(), m.name);
        }
        for (HudElement e : Erebus.hud().all()) settings(out, e.settings(), e.name);
        settings(out, ModuleSets.settings(), "Module sets");
        for (ModuleSet s : ModuleSets.all()) out.add(new Use(s.key, s, "Set " + s.name));
        for (Macro m : Macros.all()) out.add(new Use(m.key, m, "Macro " + m.name));
        return out;
    }

    private static void settings(List<Use> out, List<? extends Setting<?>> settings, String of) {
        for (Setting<?> s : settings) {
            if (s instanceof KeybindSetting k && k.isVisible()) out.add(new Use(k.get(), k, of + ": " + k.name));
        }
    }

    /** What {@code key} does besides {@code owner}, each named once. */
    public static List<String> others(List<Use> all, int key, Object owner) {
        if (!KeybindSetting.isBindable(key)) return List.of();
        return all.stream().filter(u -> u.key() == key && u.owner() != owner).map(Use::name).distinct().toList();
    }
}
