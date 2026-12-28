package dev.erebus.client.sets;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.erebus.client.Erebus;
import dev.erebus.client.LegacyMode;
import dev.erebus.client.module.Module;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.setting.Setting;
import net.minecraft.client.Minecraft;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The player's module sets: named sets of modules for different purposes, switched from the dashboard, by a key that
 * cycles through them, by each set's own key, or by auto detect, which picks the set whose kit matches what the player
 * carries.
 *
 * <p>Switching to a set turns its modules on and turns off the modules that only other sets use. A module no set lists
 * is never touched, so a render or world module stays as the player left it unless they put it in a set. One-shot
 * modules (Safe Anchor, Auto Pearl, Pearl Catch) run when turned on, so they can't be part of a set.
 *
 * <p>Auto detect only acts when the kit it sees changes (a duel's kit handed out, items swapped for another gamemode),
 * and only once the new kit has stayed the same for {@link #SETTLE_TICKS}. A set picked by hand is kept until then, so
 * picking one doesn't get undone a moment later.
 */
public final class ModuleSets {
    private ModuleSets() {
    }

    /** Most sets kept. */
    public static final int COUNT_MAX = 32;
    /** How long a newly seen kit has to stay the same before auto detect switches to its set (2 s). */
    static final int SETTLE_TICKS = 40;
    /** How often auto detect reads the inventory. */
    private static final int SCAN_EVERY = 5;

    public static final BoolSetting AUTO_DETECT = new BoolSetting("Auto detect",
            "Switches to the set whose kit items best match what you carry in your inventory, hotbar, offhand and armor. "
            + "Works when a duel kit is handed out or you swap items for another gamemode. A set you pick yourself stays "
            + "active until your kit changes again.", true);
    public static final KeybindSetting CYCLE_KEY = new KeybindSetting("Cycle key",
            "Switches to the next set in the list each time you press it.", KeybindSetting.NONE);

    private static final List<ModuleSet> SETS = new ArrayList<>();
    private static String active;

    // auto detect
    private static String seen;
    private static int seenSince;
    private static String actedOn;
    private static boolean everActed;
    private static boolean autoWasOn;
    private static int ticks;

    static {
        restoreDefaults();
    }

    /** The settings shown at the top of the Module Sets page. */
    public static List<Setting<?>> settings() {
        return List.of(AUTO_DETECT, CYCLE_KEY);
    }

    public static List<ModuleSet> all() {
        return Collections.unmodifiableList(SETS);
    }

    /** The set switched to last, or null. */
    public static ModuleSet active() {
        return byName(active);
    }

    /** The set auto detect would pick for what is carried now, or null (also while it is off or out of a world). */
    public static ModuleSet detected() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return null;
        return SetMatcher.best(SETS, KitScanner.scan(mc.player), active());
    }

    public static ModuleSet byName(String name) {
        if (name == null) return null;
        for (ModuleSet s : SETS) if (s.name.equalsIgnoreCase(name)) return s;
        return null;
    }

    /** Whether a module can be in a set: one that runs once when turned on can't. */
    public static boolean selectable(Module m) {
        // a set cannot turn on the Blatant section: those modules are confirmed one at a time, on one server
        return !m.oneShot() && m.category != dev.erebus.client.module.Category.BLATANT;
    }

    // =====================================================================================================
    // Switching
    // =====================================================================================================

    /**
     * Switches to {@code s}: its modules on, every module only other sets list off. {@code why} goes in the message
     * ("matched your kit"); null for a switch the player made.
     */
    public static void apply(ModuleSet s, String why) {
        Set<String> managed = new HashSet<>();
        for (ModuleSet o : SETS) for (String n : o.modules) managed.add(n.toLowerCase(Locale.ROOT));
        Set<String> wanted = new HashSet<>();
        for (String n : s.modules) wanted.add(n.toLowerCase(Locale.ROOT));
        int on = 0, off = 0;
        List<String> refused = new ArrayList<>();
        for (Module m : Erebus.modules().all()) {
            if (!selectable(m)) continue;
            String key = m.name.toLowerCase(Locale.ROOT);
            boolean in = wanted.contains(key);
            if (!in && !managed.contains(key)) continue;
            if (LegacyMode.blocked(m) != null) { // of the other side (modern or legacy): it follows the set there
                m.loadEnabled(in);
                continue;
            }
            if (m.isEnabled() == in) {
                if (in) on++;
                continue;
            }
            // quietly: one message for the whole switch, not one toast per module
            m.setEnabled(in, false);
            if (m.isEnabled() == in) {
                if (in) on++;
                else off++;
            } else if (in) {
                refused.add(m.name); // it turned itself back off
            }
        }
        active = s.name;
        StringBuilder msg = new StringBuilder(s.name);
        if (why != null) msg.append(" (").append(why).append(")");
        msg.append(": ").append(on).append(on == 1 ? " module on" : " modules on");
        if (off > 0) msg.append(", ").append(off).append(" turned off");
        if (!refused.isEmpty()) msg.append(". Couldn't turn on ").append(String.join(", ", refused));
        Notifications.info("Module sets", msg.toString());
    }

    /** Switches to the next set in the list (the first when none is active). */
    public static void cycle() {
        if (SETS.isEmpty()) {
            Notifications.info("Module sets", "No sets yet. Add one on the Module Sets page.");
            return;
        }
        int i = SETS.indexOf(active());
        apply(SETS.get((i + 1) % SETS.size()), null);
    }

    /** A key press in the world (no screen open): the cycle key, or a set's own key. */
    public static void onKey(int key) {
        if (!KeybindSetting.isBindable(key)) return;
        if (CYCLE_KEY.get() == key) {
            cycle();
            return;
        }
        for (ModuleSet s : SETS) {
            if (s.key == key) {
                apply(s, null);
                return;
            }
        }
    }

    /** Every client tick: auto detect. */
    public static void tick() {
        ticks++;
        boolean auto = AUTO_DETECT.get();
        if (auto && !autoWasOn) everActed = false; // just turned on: act on the kit as it is now
        autoWasOn = auto;
        Minecraft mc = Minecraft.getInstance();
        if (!auto || mc.player == null || ticks % SCAN_EVERY != 0) return;
        ModuleSet best = SetMatcher.best(SETS, KitScanner.scan(mc.player), active());
        String now = best == null ? null : best.name;
        if (!same(now, seen)) {
            seen = now;
            seenSince = ticks;
            return;
        }
        if (ticks - seenSince < SETTLE_TICKS) return;
        if (everActed && same(now, actedOn)) return;
        everActed = true;
        actedOn = now;
        if (best != null && best != active()) apply(best, "matched your kit");
    }

    private static boolean same(String a, String b) {
        return a == null ? b == null : a.equalsIgnoreCase(b);
    }

    // =====================================================================================================
    // Editing
    // =====================================================================================================

    /**
     * A new set: with the modules on now (that a set can hold) when {@code fromCurrent}, otherwise empty; its kit items are
     * the ones those modules work with. Null when the list is full.
     */
    public static ModuleSet create(boolean fromCurrent) {
        if (SETS.size() >= COUNT_MAX) return null;
        ModuleSet s = new ModuleSet(uniqueName("New set", null));
        if (fromCurrent) {
            for (Module m : Erebus.modules().all()) if (selectable(m) && m.savedEnabled()) s.modules.add(m.name);
            s.materials.addAll(SetPresets.needs(s.modules));
        }
        SETS.add(s);
        return s;
    }

    /** A copy of {@code s} under a new name, after it in the list; null when the list is full. */
    public static ModuleSet duplicate(ModuleSet s) {
        if (SETS.size() >= COUNT_MAX) return null;
        ModuleSet c = s.copy(uniqueName(s.name, null));
        SETS.add(SETS.indexOf(s) + 1, c);
        return c;
    }

    public static void remove(ModuleSet s) {
        SETS.remove(s);
        if (s.name.equalsIgnoreCase(active)) active = null;
    }

    /** Renames {@code s}; false (and nothing changes) when the name is blank or another set has it. */
    public static boolean rename(ModuleSet s, String name) {
        String n = clean(name);
        if (n.isEmpty()) return false;
        ModuleSet other = byName(n);
        if (other != null && other != s) return false;
        if (s.name.equalsIgnoreCase(active)) active = n;
        s.name = n;
        return true;
    }

    /** Puts a default set's modules and kit items back as they shipped (its name and key are kept). */
    public static void resetToPreset(ModuleSet s) {
        SetPresets.Preset p = SetPresets.byId(s.preset);
        if (p == null) return;
        s.modules.clear();
        s.modules.addAll(p.modules());
        s.materials.clear();
        s.materials.addAll(p.materials());
    }

    /** Adds back every default set that isn't in the list any more. Returns how many. */
    public static int restoreDefaults() {
        int n = 0;
        for (SetPresets.Preset p : SetPresets.ALL) {
            boolean there = false;
            for (ModuleSet s : SETS) if (p.id().equals(s.preset)) there = true;
            if (there || SETS.size() >= COUNT_MAX) continue;
            ModuleSet s = p.create();
            s.name = uniqueName(s.name, null);
            SETS.add(s);
            n++;
        }
        return n;
    }

    /** Moves {@code s} one place up (-1) or down (+1) in the list, which is also the cycle order. */
    public static void move(ModuleSet s, int dir) {
        int i = SETS.indexOf(s), j = i + dir;
        if (i < 0 || j < 0 || j >= SETS.size()) return;
        Collections.swap(SETS, i, j);
    }

    public static void toggleModule(ModuleSet s, String module) {
        if (!s.modules.remove(module)) s.modules.add(module);
    }

    public static void toggleMaterial(ModuleSet s, Material m) {
        if (!s.materials.remove(m)) s.materials.add(m);
    }

    /** {@code base}, or {@code base 2}, {@code base 3}... whichever no set other than {@code except} has. */
    public static String uniqueName(String base, ModuleSet except) {
        String b = clean(base);
        if (b.isEmpty()) b = "Set";
        String n = b;
        for (int i = 2; ; i++) {
            ModuleSet o = byName(n);
            if (o == null || o == except) return n;
            String tail = " " + i;
            n = (b.length() + tail.length() > ModuleSet.NAME_MAX ? b.substring(0, ModuleSet.NAME_MAX - tail.length()) : b) + tail;
        }
    }

    private static String clean(String name) {
        if (name == null) return "";
        String n = name.replaceAll("\\p{Cntrl}", "").trim();
        return n.length() > ModuleSet.NAME_MAX ? n.substring(0, ModuleSet.NAME_MAX).trim() : n;
    }

    // =====================================================================================================
    // config/erebus/sets.json
    // =====================================================================================================

    public static JsonObject save() {
        JsonObject o = new JsonObject();
        o.addProperty("version", 2);
        for (Setting<?> s : settings()) o.add(s.id, s.toJson());
        if (active != null) o.addProperty("active", active);
        JsonArray arr = new JsonArray();
        for (ModuleSet s : SETS) {
            JsonObject j = new JsonObject();
            j.addProperty("name", s.name);
            JsonArray mods = new JsonArray();
            for (String m : s.modules) mods.add(m);
            j.add("modules", mods);
            JsonArray mats = new JsonArray();
            for (Material m : s.materials) mats.add(m.id);
            j.add("materials", mats);
            if (s.key != KeybindSetting.NONE) j.addProperty("key", s.key);
            if (s.preset != null) j.addProperty("preset", s.preset);
            arr.add(j);
        }
        o.add("sets", arr);
        return o;
    }

    /** Reads sets.json. Without a list in it the default sets stay. A module that isn't there any more is dropped. */
    public static void load(JsonObject o) {
        // version 2 is the first with SDL key codes; before it keys were GLFW key codes and are converted on load
        boolean old = num(o, "version", 1) < 2;
        for (Setting<?> s : settings()) if (o.has(s.id)) s.fromSaved(o.get(s.id), old ? 0 : KeybindSetting.SDL_KEYS_SINCE);
        if (o.has("sets") && o.get("sets").isJsonArray()) {
            SETS.clear();
            for (JsonElement e : o.getAsJsonArray("sets")) {
                if (!e.isJsonObject() || SETS.size() >= COUNT_MAX) continue;
                JsonObject j = e.getAsJsonObject();
                String name = clean(str(j, "name"));
                if (name.isEmpty() || byName(name) != null) name = uniqueName(name.isEmpty() ? "Set" : name, null);
                ModuleSet s = new ModuleSet(name);
                if (j.has("modules") && j.get("modules").isJsonArray()) {
                    for (JsonElement m : j.getAsJsonArray("modules")) {
                        if (!m.isJsonPrimitive()) continue;
                        Module mod = Erebus.modules().byName(m.getAsString()); // follows a module's rename
                        if (mod != null && selectable(mod)) s.modules.add(mod.name);
                        else LoggerFactory.getLogger("Erebus").info("Module set {}: no module {}, dropped", name, m.getAsString());
                    }
                }
                if (j.has("materials") && j.get("materials").isJsonArray()) {
                    for (JsonElement m : j.getAsJsonArray("materials")) {
                        Material mat = m.isJsonPrimitive() ? Material.byId(m.getAsString()) : null;
                        if (mat != null) s.materials.add(mat);
                    }
                }
                if (j.has("key") && j.get("key").isJsonPrimitive() && j.get("key").getAsJsonPrimitive().isNumber()) {
                    int key = j.get("key").getAsInt();
                    if (old) key = KeybindSetting.fromGlfw(key);
                    s.key = KeybindSetting.isBindable(key) ? key : KeybindSetting.NONE;
                }
                String preset = str(j, "preset");
                s.preset = SetPresets.byId(preset) != null ? preset : null;
                SETS.add(s);
            }
        }
        String a = str(o, "active");
        active = byName(a) != null ? byName(a).name : null;
    }

    private static int num(JsonObject o, String k, int def) {
        return o.has(k) && o.get(k).isJsonPrimitive() && o.get(k).getAsJsonPrimitive().isNumber() ? o.get(k).getAsInt() : def;
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : null;
    }
}
