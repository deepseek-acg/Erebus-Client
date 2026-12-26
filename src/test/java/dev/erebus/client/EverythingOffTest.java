package dev.erebus.client;

import com.google.gson.JsonObject;
import dev.erebus.client.hud.HudElement;
import dev.erebus.client.hud.HudManager;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.ModuleManager;
import dev.erebus.client.module.Modules;
import dev.erebus.client.sets.ModuleSets;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.Setting;
import dev.erebus.client.theme.MenuBackdrop;
import dev.erebus.client.theme.Theme;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A fresh install starts with every module, switch and HUD element off. */
class EverythingOffTest {
    private static ModuleManager modules;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        modules = new ModuleManager();
        Modules.registerAll(modules);
    }

    @AfterEach
    void advancedBackOn() {
        Setting.advancedMode(() -> true);
    }

    /** What is on in {@code settings}: a switch that is on, or a mode that isn't Off though it could be. */
    private static List<String> on(String owner, List<? extends Setting<?>> settings) {
        List<String> on = new ArrayList<>();
        for (Setting<?> s : settings) {
            if (s instanceof BoolSetting b && (b.chosen() || b.defaultValue())) on.add(owner + ": " + s.name);
            if (s instanceof ModeSetting m && m.modes().stream().anyMatch(ModeSetting::meansOff)
                    && !ModeSetting.meansOff(m.chosen())) on.add(owner + ": " + s.name + " = " + m.chosen());
        }
        return on;
    }

    @Test
    void everyModuleAndItsSwitches() {
        List<String> on = new ArrayList<>();
        for (Module m : modules.registered()) {
            if (m.isEnabled()) on.add(m.name);
            on.addAll(on(m.name, m.settings()));
        }
        assertEquals(List.of(), on);
    }

    @Test
    void theClientPageAndModuleSets() {
        assertEquals(List.of(), on("Client", new ClientSettings().all()));
        assertEquals(List.of(), on("Sets", ModuleSets.settings()));
    }

    @Test
    void everyHudElement() {
        HudManager hud = new HudManager();
        hud.registerDefaults();
        List<String> on = new ArrayList<>();
        for (HudElement e : hud.all()) {
            if (e.isEnabled()) on.add(e.name);
            on.addAll(on(e.name, e.settings()));
        }
        assertEquals(List.of(), on);
        assertNull(hud.preset());
    }

    @Test
    void theThemesSwitches() {
        Theme t = Theme.plain();
        assertFalse(t.shadow || t.blur || t.textShadow || t.animations || t.customFont);
        assertEquals(MenuBackdrop.NONE, t.backdrop);
    }

    @Test
    void aSwitchHiddenByAdvancedModeKeepsWhatTheModuleNeeds() {
        Setting.advancedMode(() -> false);
        BoolSetting swapBack = new BoolSetting("Swap back", "", true).advanced();
        ModeSetting refill = new ModeSetting("Refill", "", "When needed", "When needed", "Off").advanced();
        assertTrue(swapBack.get());
        assertTrue(refill.is("When needed"));
        assertFalse(swapBack.chosen());
        Setting.advancedMode(() -> true);
        assertFalse(swapBack.get());
        assertTrue(refill.is("Off"));
    }

    @Test
    void aSavedSetupStaysAsItIs() {
        BoolSetting stored = new BoolSetting("Stored", "", true), missing = new BoolSetting("Missing", "", true);
        JsonObject old = new JsonObject();
        old.addProperty("settings_version", 4);
        old.addProperty("stored", true);
        dev.erebus.client.config.ConfigManager.loadOwn(List.of(stored, missing), old);
        assertTrue(stored.get());
        assertTrue(missing.get(), "an older file without it was made while this one started on");

        BoolSetting later = new BoolSetting("Later", "", true);
        JsonObject now = new JsonObject();
        now.addProperty("settings_version", 5);
        dev.erebus.client.config.ConfigManager.loadOwn(List.of(later), now);
        assertFalse(later.get());
    }
}
