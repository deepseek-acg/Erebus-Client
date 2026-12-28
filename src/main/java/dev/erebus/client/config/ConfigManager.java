package dev.erebus.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.erebus.client.Erebus;
import dev.erebus.client.hud.HudElement;
import dev.erebus.client.hud.elements.NotificationsElement;
import dev.erebus.client.input.CameraStyle;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.setting.Setting;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.theme.ThemeColor;
import dev.erebus.client.theme.ThemePreset;
import dev.erebus.client.util.Colors;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

/** Reads and writes config/erebus/*.json. */
public final class ConfigManager {
    private static final Logger LOG = LoggerFactory.getLogger("Erebus");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /**
     * The version of the settings this build writes. Raise it by one when a default changes and the setting names its
     * {@code formerDefault}: a config with a lower version, or none, still holds defaults nobody picked.
     *
     * <p>8 is the 26.4 SDL key codes. 7 was released as 1.1.0 with GLFW key codes, so every older config holds GLFW keys.
     */
    static final int SETTINGS_VERSION = 8;
    /** The settings version since which every switch starts off (see {@link BoolSetting}). */
    private static final int ALL_OFF_SINCE = 5;
    /** Written with every group of settings, so a share or a single module's settings carry it along. */
    static final String SETTINGS_VERSION_KEY = "settings_version";

    final Path dir = FabricLoader.getInstance().getConfigDir().resolve("erebus");

    public void load() {
        read("theme.json", this::loadTheme);
        read("hud.json", json -> {
            if (json.get("elements") instanceof JsonObject els) {
                for (HudElement e : Erebus.hud().all()) {
                    if (els.get(e.id) instanceof JsonObject j && j.get("settings") instanceof JsonObject s) {
                        keepOlder(e.settings(), s);
                    }
                }
            }
            loadHud(json);
        });
        // the side is a client setting, and it has to be known before the modules load: a saved on for a combat module the
        // legacy side rules out is kept for the modern side rather than turned on against a server with nothing for it
        boolean[] sideStored = {false};
        read("client.json", json -> {
            sideStored[0] = json.has(Erebus.client().legacyMode.id);
            loadOwn(Erebus.client().all(), json);
        });
        read("macros.json", dev.erebus.client.macro.Macros::load);
        read("camera.json", CameraStyle::load);
        java.util.Set<String> loaded = new java.util.HashSet<>();
        read("modules.json", json -> {
            if (!sideStored[0]) dev.erebus.client.LegacyMode.migrate(json); // an Auto Clicker 1.8 switch from before the side
            for (dev.erebus.client.module.Module m : Erebus.modules().registered()) {
                if (json.get(savedName(m, json)) instanceof JsonObject j && j.get("settings") instanceof JsonObject s) {
                    keepOlder(m.settings(), s);
                }
            }
            loadModules(json, loaded);
        });
        for (dev.erebus.client.module.Module m : Erebus.modules().registered()) {
            if (!loaded.contains(m.name)) m.loadEnabled(false);
        }
        // after the modules: a set's module names are checked against them
        read("sets.json", dev.erebus.client.sets.ModuleSets::load);
        read("menu.json", json -> dev.erebus.client.gui.MenuState.load(json, name -> {
            dev.erebus.client.module.Module m = Erebus.modules().byName(name); // follows a module's rename
            return m == null ? name : m.name;
        }));
        if (Erebus.hud().get("notifications") instanceof NotificationsElement n) n.syncDuration();
    }

    public void save() {
        write("theme.json", saveTheme());
        write("hud.json", saveHud());
        write("client.json", saveSettings(Erebus.client().all()));
        write("macros.json", dev.erebus.client.macro.Macros.save());
        write("modules.json", saveModules());
        write("sets.json", dev.erebus.client.sets.ModuleSets.save());
        write("menu.json", dev.erebus.client.gui.MenuState.save());
        saveCamera();
    }

    /**
     * Writes the learned camera style, or removes camera.json when there is none left: a recording of the player's hand
     * is personal data, so deleting it leaves no file behind.
     */
    public void saveCamera() {
        JsonObject camera = CameraStyle.toJson();
        if (camera != null) {
            write("camera.json", camera);
            return;
        }
        try {
            Files.deleteIfExists(dir.resolve("camera.json"));
        } catch (IOException e) {
            LOG.warn("Could not delete camera.json", e);
        }
    }

    // ------------------------------------------------------------------ modules

    JsonObject saveModules() {
        JsonObject o = new JsonObject();
        for (dev.erebus.client.module.Module m : Erebus.modules().registered()) {
            JsonObject j = new JsonObject();
            j.addProperty("enabled", m.savedEnabled());
            j.add("keybind", m.keybind.toJson());
            j.add("settings", saveSettings(m.settings()));
            o.add(m.name, j);
        }
        return o;
    }

    /** The name {@code m} is saved under in {@code o}: its own, or one from before a rename. */
    private static String savedName(dev.erebus.client.module.Module m, JsonObject o) {
        String key = m.name;
        for (String former : m.formerNames()) {
            if (o.has(key) && o.get(key).isJsonObject()) break;
            key = former;
        }
        return key;
    }

    void loadModules(JsonObject o, java.util.Set<String> loaded) {
        dev.erebus.client.CombatRules.mergeJumpReset(o); // two saved modules that are one now
        // settings first for every module, so a saved on/off meets the side it was saved with whichever order the two
        // happen to be stored in (the side decides which combat modules may run)
        java.util.Map<dev.erebus.client.module.Module, Boolean> saved = new java.util.LinkedHashMap<>();
        for (dev.erebus.client.module.Module m : Erebus.modules().registered()) {
            String key = savedName(m, o);
            if (!o.has(key) || !o.get(key).isJsonObject()) continue;
            JsonObject j = o.getAsJsonObject(key);
            if (j.has("settings") && j.get("settings").isJsonObject()) {
                JsonObject settings = j.getAsJsonObject("settings");
                m.migrateSettings(settings); // an older version's defaults or names, before they are read
                loadSettings(m.settings(), settings);
            }
            if (j.has("keybind")) { // stored next to the settings, so it is converted with their version
                int keyVersion = j.get("settings") instanceof JsonObject set ? num(set, SETTINGS_VERSION_KEY, 0) : 0;
                m.keybind.fromSaved(j.get("keybind"), keyVersion);
            }
            saved.put(m, bool(j, "enabled", false));
            loaded.add(m.name);
        }
        for (var e : saved.entrySet()) e.getKey().loadEnabled(e.getValue());
        // an import that opened the modern side puts back what the legacy side had switched off, too
        dev.erebus.client.LegacyMode.apply(false);
    }

    // ------------------------------------------------------------------ theme

    JsonObject saveTheme() {
        Theme t = Erebus.theme();
        JsonObject o = new JsonObject();
        o.addProperty("base", t.base().id);
        o.addProperty("modified", t.modified());
        JsonObject colors = new JsonObject();
        for (ThemeColor c : ThemeColor.values()) colors.addProperty(c.id, Colors.toHex(t.get(c), true));
        o.add("colors", colors);
        o.addProperty("radius", t.radius);
        o.addProperty("panelOpacity", t.panelOpacity);
        o.addProperty("shadow", t.shadow);
        o.addProperty("blur", t.blur);
        o.addProperty("textShadow", t.textShadow);
        o.addProperty("animations", t.animations);
        o.addProperty("customFont", t.customFont);
        o.addProperty("backdrop", t.backdrop.id);
        o.addProperty("backdropSpeed", t.backdropSpeed);
        return o;
    }

    void loadTheme(JsonObject o) {
        Theme t = Erebus.theme();
        t.apply(ThemePreset.byId(str(o, "base", "void")));
        if (o.has("colors") && o.get("colors").isJsonObject()) {
            for (var e : o.getAsJsonObject("colors").entrySet()) {
                ThemeColor c = ThemeColor.byId(e.getKey());
                Integer v = e.getValue().isJsonPrimitive() ? Colors.parseHex(e.getValue().getAsString()) : null;
                if (c != null && v != null) t.set(c, v);
            }
        }
        t.radius = Math.max(0, Math.min(12, num(o, "radius", t.radius)));
        t.panelOpacity = (float) Math.max(0.3, Math.min(1.0, dbl(o, "panelOpacity", t.panelOpacity)));
        t.shadow = bool(o, "shadow", t.shadow);
        t.blur = bool(o, "blur", t.blur);
        t.textShadow = bool(o, "textShadow", t.textShadow);
        t.setAnimations(bool(o, "animations", true));
        t.customFont = bool(o, "customFont", true);
        t.backdrop = dev.erebus.client.theme.MenuBackdrop.byId(str(o, "backdrop", "flow"));
        t.backdropSpeed = (float) Math.max(0.25, Math.min(2.0, dbl(o, "backdropSpeed", t.backdropSpeed)));
        t.setModified(bool(o, "modified", false));
    }

    // ------------------------------------------------------------------ hud

    JsonObject saveHud() {
        JsonObject o = new JsonObject();
        if (Erebus.hud().preset() != null) o.addProperty("preset", Erebus.hud().preset());
        JsonObject els = new JsonObject();
        for (HudElement e : Erebus.hud().all()) {
            JsonObject j = new JsonObject();
            j.addProperty("enabled", e.isEnabled());
            j.addProperty("h", e.hAnchor.name());
            j.addProperty("v", e.vAnchor.name());
            j.addProperty("x", e.offX);
            j.addProperty("y", e.offY);
            j.add("settings", saveSettings(e.settings()));
            els.add(e.id, j);
        }
        o.add("elements", els);
        return o;
    }

    void loadHud(JsonObject o) {
        Erebus.hud().setPreset(o.has("preset") ? str(o, "preset", null) : null);
        if (!o.has("elements") || !o.get("elements").isJsonObject()) return;
        JsonObject els = o.getAsJsonObject("elements");
        for (HudElement e : Erebus.hud().all()) {
            if (!els.has(e.id) || !els.get(e.id).isJsonObject()) continue;
            JsonObject j = els.getAsJsonObject(e.id);
            e.setEnabled(bool(j, "enabled", false));
            try {
                e.hAnchor = HudElement.HAnchor.valueOf(str(j, "h", e.hAnchor.name()));
                e.vAnchor = HudElement.VAnchor.valueOf(str(j, "v", e.vAnchor.name()));
            } catch (IllegalArgumentException ignored) {
                e.resetPosition();
            }
            // a shared or hand-edited file can park an element far off-screen: keep it recoverable
            e.offX = Math.max(-4096, Math.min(4096, Math.round(num(j, "x", e.offX))));
            e.offY = Math.max(-4096, Math.min(4096, Math.round(num(j, "y", e.offY))));
            if (j.has("settings") && j.get("settings").isJsonObject()) loadSettings(e.settings(), j.getAsJsonObject("settings"));
        }
    }

    // ------------------------------------------------------------------ settings

    static JsonObject saveSettings(List<? extends Setting<?>> settings) {
        JsonObject o = new JsonObject();
        o.addProperty(SETTINGS_VERSION_KEY, SETTINGS_VERSION);
        for (Setting<?> s : settings) o.add(s.id, s.toJson());
        return o;
    }

    /** Reads settings from the player's own config file, which may be older than some of them. */
    public static void loadOwn(List<? extends Setting<?>> settings, JsonObject o) {
        keepOlder(settings, o);
        loadSettings(settings, o);
    }

    /**
     * A config from before every switch started off leaves out the ones that are newer than it. Updating used to turn
     * those on where the module was built that way, so they still are: only a fresh install starts with them off. Not
     * for a share, where a setting left out means the player keeps their own.
     */
    private static void keepOlder(List<? extends Setting<?>> settings, JsonObject o) {
        if (num(o, SETTINGS_VERSION_KEY, 0) >= ALL_OFF_SINCE) return;
        for (Setting<?> s : settings) if (!o.has(s.id)) s.useWorking();
    }

    static void loadSettings(List<? extends Setting<?>> settings, JsonObject o) {
        int version = num(o, SETTINGS_VERSION_KEY, 0); // up to 0.9.64 none was written
        for (Setting<?> s : settings) {
            if (o.has(s.id)) {
                s.fromSaved(o.get(s.id), version);
            } else if (s instanceof RangeSetting r) {
                r.fromLegacy(o); // a config from before the two sliders became one range
            }
        }
    }

    // ------------------------------------------------------------------ io

    private interface Loader {
        void load(JsonObject json);
    }

    private void read(String file, Loader loader) {
        Path p = dir.resolve(file);
        if (!Files.isRegularFile(p)) return;
        try {
            JsonElement json = JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8));
            if (json.isJsonObject()) loader.load(json.getAsJsonObject());
        } catch (Exception e) {
            LOG.warn("Could not read {}; using defaults", p, e);
        }
    }

    private void write(String file, JsonObject json) {
        try {
            Files.createDirectories(dir);
            Path target = dir.resolve(file);
            Path tmp = dir.resolve(file + ".tmp");
            Files.writeString(tmp, GSON.toJson(json), StandardCharsets.UTF_8);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            LOG.warn("Could not save {}", file, e);
        }
    }

    private static String str(JsonObject o, String k, String def) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : def;
    }

    private static int num(JsonObject o, String k, int def) {
        return o.has(k) && o.get(k).isJsonPrimitive() && o.get(k).getAsJsonPrimitive().isNumber() ? o.get(k).getAsInt() : def;
    }

    private static double dbl(JsonObject o, String k, double def) {
        return o.has(k) && o.get(k).isJsonPrimitive() && o.get(k).getAsJsonPrimitive().isNumber() ? o.get(k).getAsDouble() : def;
    }

    private static boolean bool(JsonObject o, String k, boolean def) {
        return o.has(k) && o.get(k).isJsonPrimitive() && o.get(k).getAsJsonPrimitive().isBoolean() ? o.get(k).getAsBoolean() : def;
    }
}
