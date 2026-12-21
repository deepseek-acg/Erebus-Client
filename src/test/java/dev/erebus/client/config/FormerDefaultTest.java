package dev.erebus.client.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.AnchorAura;
import dev.erebus.client.module.combat.AutoSafeAnchor;
import dev.erebus.client.module.combat.CrystalAura;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.setting.Setting;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: a default that changed reaches an old config once, and a value set by hand later survives every restart. */
class FormerDefaultTest {
    private final NumberSetting pull = new NumberSetting("Pull", "", 70, 0, 100, 1).formerDefault(1, 100);
    private final NumberSetting curve = new NumberSetting("Curve", "", 0.18, 0, 0.6, 0.02).formerDefault(1, 0.08, 0.1);
    private final RangeSetting gap = new RangeSetting("Gap", "", 0, 50, 0, 600, 5).formerDefault(1, 60, 140);
    private final List<Setting<?>> all = List.of(pull, curve, gap);

    private static JsonObject oldFile() {
        return JsonParser.parseString("{\"pull\":100.0,\"curve\":0.1,\"gap\":[60.0,140.0]}").getAsJsonObject();
    }

    private void restart() {
        JsonObject saved = ConfigManager.saveSettings(all);
        for (Setting<?> s : all) s.reset();
        ConfigManager.loadSettings(all, saved);
    }

    @Test
    void anOldFileMovesToTheNewDefaultsOnce() {
        ConfigManager.loadSettings(all, oldFile());
        assertEquals(70, pull.get(), 1e-9);
        assertEquals(0.18, curve.get(), 1e-9);
        assertEquals(new RangeSetting.Range(0, 50), gap.get());
    }

    @Test
    void theOldDefaultSetByHandSurvivesEveryRestart() {
        ConfigManager.loadSettings(all, oldFile());
        pull.set(100.0);
        curve.set(0.1);
        gap.set(new RangeSetting.Range(60, 140));
        for (int i = 0; i < 3; i++) {
            restart();
            assertEquals(100, pull.get(), 1e-9);
            assertEquals(0.1, curve.get(), 1e-9);
            assertEquals(new RangeSetting.Range(60, 140), gap.get());
        }
    }

    @Test
    void anythingElseInAnOldFileWasPickedAndStays() {
        JsonObject o = new JsonObject();
        o.addProperty("pull", 40);
        o.addProperty("curve", 0.3);
        JsonArray a = new JsonArray();
        a.add(60);
        a.add(145);
        o.add("gap", a);
        ConfigManager.loadSettings(all, o);
        assertEquals(40, pull.get(), 1e-9);
        assertEquals(0.3, curve.get(), 1e-9);
        assertEquals(new RangeSetting.Range(60, 145), gap.get());
    }

    @Test
    void onlyAFileFromBeforeTheChangeIsMoved() {
        NumberSetting later = new NumberSetting("Later", "", 5, 0, 10, 1).formerDefault(3, 7);
        for (int version = 0; version < 5; version++) {
            later.fromSaved(JsonParser.parseString("7"), version);
            assertEquals(version < 3 ? 5 : 7, later.get(), 1e-9, "saved by version " + version);
        }
    }

    @Test
    void pullIsTheSameSettingInAllThreeModules() {
        for (Module m : List.of(new CrystalAura(), new AnchorAura(), new AutoSafeAnchor())) {
            NumberSetting p = (NumberSetting) m.settings().stream().filter(s -> s.id.equals("pull")).findFirst()
                    .orElseThrow();
            assertEquals(70, p.defaultValue(), 1e-9, m.name);
            assertEquals(0, p.min, 1e-9, m.name);
            assertEquals(100, p.max, 1e-9, m.name);
            ConfigManager.loadSettings(m.settings(), JsonParser.parseString("{\"pull\":100.0}").getAsJsonObject());
            assertEquals(70, p.get(), 1e-9, m.name);
            p.set(100.0);
            JsonObject saved = ConfigManager.saveSettings(m.settings());
            p.reset();
            ConfigManager.loadSettings(m.settings(), saved);
            assertEquals(100, p.get(), 1e-9, m.name);
        }
    }

    @Test
    void anUnreadableVersionCountsAsTheOldest() {
        for (String v : new String[]{"\"x\"", "null", "{}", "true"}) {
            JsonObject o = oldFile();
            o.add(ConfigManager.SETTINGS_VERSION_KEY, JsonParser.parseString(v));
            ConfigManager.loadSettings(all, o);
            assertEquals(70, pull.get(), 1e-9, v);
        }
    }

    @Test
    void aShareCarriesItsVersionButItIsNoDifference() {
        SettingsShare.Options opt = new SettingsShare.Options(java.util.Set.of(), false, false, false);
        pull.set(100.0);
        JsonObject shared = SettingsShare.filterSettings(all, ConfigManager.saveSettings(all), opt);
        pull.reset();
        ConfigManager.loadSettings(all, shared);
        assertEquals(100, pull.get(), 1e-9);

        JsonObject other = ConfigManager.saveSettings(all);
        other.addProperty(ConfigManager.SETTINGS_VERSION_KEY, 99);
        assertFalse(SettingsShare.differs(other, ConfigManager.saveSettings(all)));
        assertTrue(SettingsShare.differs(oldFile(), ConfigManager.saveSettings(List.of(curve))));
    }
}
