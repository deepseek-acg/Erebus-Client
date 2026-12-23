package dev.erebus.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.erebus.client.Erebus;
import dev.erebus.client.hud.HudElement;
import dev.erebus.client.hud.elements.NotificationsElement;
import dev.erebus.client.macro.Macros;
import dev.erebus.client.module.Module;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.setting.Setting;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Settings to hand to someone else: any of the modules, the HUD, the theme, the Client page and the macros, as one line
 * of text for the clipboard or a file in config/erebus/shared. Reading one back shows what it would change before it
 * changes anything, and applying it saves a backup of everything first, which imports back to undo it.
 *
 * <p>What is the player's own rather than how things work stays out unless asked for: the modules' key binds (and any
 * other key settings), which modules are on, and friend and ignore lists. Imported macros come in turned off, next to
 * the ones already there. Every value goes through its setting's own checks, as when the config files are read.
 */
public final class SettingsShare {
    private SettingsShare() {
    }

    private static final Gson COMPACT = new GsonBuilder().create();
    private static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().create();
    static final String KIND = "settings";
    static final int VERSION = 1;
    /** The biggest share text or file read: a full export is around 40 KB. */
    static final int MAX_CHARS = 1 << 20;

    /** The parts a share can hold. */
    public enum Part {
        MODULES("modules", "Modules"),
        HUD("hud", "HUD"),
        THEME("theme", "Theme"),
        CLIENT("client", "Client settings"),
        MACROS("macros", "Macros");

        public final String id;
        public final String label;

        Part(String id, String label) {
            this.id = id;
            this.label = label;
        }
    }

    /**
     * What to share or apply: the parts, and whether key binds, which modules are on, and friend and ignore lists come
     * along.
     */
    public record Options(Set<Part> parts, boolean keys, boolean onOff, boolean personal) {
        public static Options everything() {
            return new Options(EnumSet.allOf(Part.class), true, true, true);
        }
    }

    // =====================================================================================================
    // Export
    // =====================================================================================================

    /** The share as JSON: a header and one object per part. */
    static JsonObject build(Options opt, boolean backup) {
        ConfigManager cfg = Erebus.config();
        JsonObject o = new JsonObject();
        o.addProperty("erebus", KIND);
        o.addProperty("version", VERSION);
        o.addProperty("from", Erebus.VERSION);
        if (backup) o.addProperty("backup", true);
        o.addProperty("keys", opt.keys());
        o.addProperty("onOff", opt.onOff());
        JsonObject parts = new JsonObject();
        if (opt.parts().contains(Part.MODULES)) {
            JsonObject modules = filterModules(cfg.saveModules(), opt, null);
            // what isn't shared isn't written at all (an import keeps the player's own for what a share lacks)
            for (String name : modules.keySet()) {
                JsonObject j = modules.getAsJsonObject(name);
                if (!opt.keys()) j.remove("keybind");
                if (!opt.onOff()) j.remove("enabled");
            }
            parts.add(Part.MODULES.id, modules);
        }
        if (opt.parts().contains(Part.HUD)) parts.add(Part.HUD.id, filterHud(cfg.saveHud(), opt));
        if (opt.parts().contains(Part.THEME)) parts.add(Part.THEME.id, cfg.saveTheme());
        if (opt.parts().contains(Part.CLIENT)) parts.add(Part.CLIENT.id, filterClient(ConfigManager.saveSettings(Erebus.client().all()), opt));
        if (opt.parts().contains(Part.MACROS)) {
            JsonObject macros = Macros.save();
            if (!opt.keys()) unbindMacros(macros);
            parts.add(Part.MACROS.id, macros);
        }
        o.add("parts", parts);
        return o;
    }

    /** The share as one line of text, for the clipboard. */
    public static String exportText(Options opt) {
        return COMPACT.toJson(build(opt, false));
    }

    /** config/erebus/shared: where shares are saved to and read from, backups included. */
    public static Path folder() {
        return Erebus.config().dir.resolve("shared");
    }

    /** Saves the share to a new file in {@link #folder()}; returns its name. */
    public static String exportFile(Options opt) throws IOException {
        return write("Erebus settings " + stamp(), build(opt, false));
    }

    private static String write(String base, JsonObject json) throws IOException {
        Path dir = folder();
        Files.createDirectories(dir);
        Path p = dir.resolve(base + ".json");
        for (int i = 2; Files.exists(p); i++) p = dir.resolve(base + " (" + i + ").json");
        Files.writeString(p, PRETTY.toJson(json), StandardCharsets.UTF_8);
        return p.getFileName().toString();
    }

    private static final String BACKUP = "Backup before import ";
    /** How many backups are kept: an import past that removes the oldest. */
    static final int BACKUPS_KEPT = 10;

    /** Removes all but the newest {@link #BACKUPS_KEPT} backups (only files this page named as backups). */
    private static void pruneBackups() {
        try (var s = Files.list(folder())) {
            List<Path> backups = s.filter(p -> {
                String n = p.getFileName().toString();
                return n.startsWith(BACKUP) && n.endsWith(".json") && Files.isRegularFile(p);
            }).sorted((a, b) -> Long.compare(modified(b), modified(a))).toList();
            for (Path old : backups.subList(Math.min(BACKUPS_KEPT, backups.size()), backups.size())) Files.deleteIfExists(old);
        } catch (IOException ignored) {
            // an old backup left behind does no harm
        }
    }

    private static String stamp() {
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss"));
    }

    /** The newest share files first (at most 10), for the import menu. */
    public static List<Path> files() {
        Path dir = folder();
        if (!Files.isDirectory(dir)) return List.of();
        try (var s = Files.list(dir)) {
            return s.filter(p -> p.getFileName().toString().endsWith(".json") && Files.isRegularFile(p))
                    .sorted((a, b) -> Long.compare(modified(b), modified(a)))
                    .limit(10).toList(); // a menu of 20 rows is taller than the dashboard
        } catch (IOException e) {
            return List.of();
        }
    }

    private static long modified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }

    // =====================================================================================================
    // Reading a share
    // =====================================================================================================

    /** A share that was read: its parts, or why it couldn't be read. */
    public static final class Share {
        public final JsonObject parts;
        public final String from;
        /** A backup saved before an import: applying it puts everything back, macros included. */
        public final boolean backup;
        public final String problem;
        public final String source;

        private Share(JsonObject parts, String from, boolean backup, String problem, String source) {
            this.parts = parts;
            this.from = from;
            this.backup = backup;
            this.problem = problem;
            this.source = source;
        }

        static Share failed(String problem, String source) {
            return new Share(new JsonObject(), "?", false, problem, source);
        }

        public boolean has(Part p) {
            return readable(p, parts.get(p.id));
        }

        /**
         * Whether a part is there and shaped like that part. An object of the wrong shape must not count: a macros part
         * of {} would load as "no macros", wiping the player's own, and an empty theme part resets the theme.
         */
        static boolean readable(Part p, JsonElement e) {
            if (e == null || !e.isJsonObject()) return false;
            JsonObject o = e.getAsJsonObject();
            return switch (p) {
                case MODULES, CLIENT -> true; // their keys are checked one by one as they load
                case HUD -> o.has("elements") && o.get("elements").isJsonObject();
                case THEME -> o.has("base") || o.has("colors");
                case MACROS -> o.has("macros") && o.get("macros").isJsonArray();
            };
        }

        JsonObject part(Part p) {
            return has(p) ? parts.getAsJsonObject(p.id) : new JsonObject();
        }

        /** The parts it holds. */
        public Set<Part> present() {
            Set<Part> s = EnumSet.noneOf(Part.class);
            for (Part p : Part.values()) if (has(p)) s.add(p);
            return s;
        }
    }

    /** Reads a share from text: the clipboard, or a file's contents. */
    public static Share read(String text, String source) {
        if (text == null || text.isBlank()) return Share.failed("There is nothing to import.", source);
        if (text.length() > MAX_CHARS) return Share.failed("That is too large to be an Erebus settings share.", source);
        JsonElement root;
        try {
            root = JsonParser.parseString(text.trim());
        } catch (RuntimeException e) {
            return Share.failed("This is not an Erebus settings share.", source);
        }
        if (!root.isJsonObject()) return Share.failed("This is not an Erebus settings share.", source);
        JsonObject o = root.getAsJsonObject();
        if (o.has("erebus") && o.get("erebus").isJsonPrimitive() && !KIND.equals(o.get("erebus").getAsString())) {
            String kind = o.get("erebus").getAsString();
            return Share.failed(kind.startsWith("macro") ? "This is a macro. Import it in the Macro Editor." : "This is not an Erebus settings share.", source);
        }
        if (!o.has("parts") || !o.get("parts").isJsonObject()) return Share.failed("This is not an Erebus settings share.", source);
        // a file from a newer Erebus can hold parts this version would half-apply: refuse it rather than guess
        if (o.has("version") && o.get("version").isJsonPrimitive() && o.get("version").getAsJsonPrimitive().isNumber()
                && o.get("version").getAsInt() > VERSION) {
            return Share.failed("It was made with a newer Erebus (version " + o.get("version").getAsInt() + "). Update Erebus first.", source);
        }
        JsonObject parts = o.getAsJsonObject("parts");
        String from = o.has("from") && o.get("from").isJsonPrimitive() ? o.get("from").getAsString() : "?";
        from = from.replaceAll("\\p{Cntrl}", ""); // it's only shown, but a newline would break the line it's drawn on
        if (from.length() > 24) from = from.substring(0, 24) + "…";
        boolean backup = o.has("backup") && o.get("backup").isJsonPrimitive() && o.get("backup").getAsJsonPrimitive().isBoolean()
                && o.get("backup").getAsBoolean();
        Share s = new Share(parts, from, backup, null, source);
        if (s.present().isEmpty()) return Share.failed("It contains no settings.", source);
        return s;
    }

    /** Reads a share file (up to 1 MB). */
    public static Share read(Path file) {
        String name = file.getFileName().toString();
        try {
            if (Files.size(file) > MAX_CHARS) return Share.failed("The file is too large.", name);
            return read(Files.readString(file, StandardCharsets.UTF_8), name);
        } catch (IOException e) {
            return Share.failed("Could not read the file.", name);
        }
    }

    // =====================================================================================================
    // What applying it would change
    // =====================================================================================================

    /** One line per part it would change, for the preview. */
    public static List<String> preview(Share s, Options opt) {
        List<String> out = new ArrayList<>();
        ConfigManager cfg = Erebus.config();
        if (s.backup) opt = Options.everything(); // a backup is applied whole: show what that changes
        for (Part p : parts(s, opt)) {
            switch (p) {
                case MODULES -> {
                    Set<String> unknown = new HashSet<>();
                    JsonObject in = filterModules(s.part(p), opt, unknown);
                    JsonObject mine = filterModules(cfg.saveModules(), opt, null);
                    int changed = 0;
                    for (String name : in.keySet()) if (differs(in.get(name), mine.get(name))) changed++;
                    String line = "Modules: " + changed + (changed == 1 ? " module" : " modules") + " changed";
                    if (!unknown.isEmpty()) line += ", " + unknown.size() + " not in this version, skipped";
                    out.add(line);
                }
                case HUD -> {
                    JsonObject in = filterHud(s.part(p), opt);
                    JsonObject mine = filterHud(cfg.saveHud(), opt);
                    JsonObject ie = in.has("elements") && in.get("elements").isJsonObject() ? in.getAsJsonObject("elements") : new JsonObject();
                    JsonObject me = mine.getAsJsonObject("elements");
                    int changed = 0;
                    for (String id : ie.keySet()) if (me.has(id) && differs(ie.get(id), me.get(id))) changed++;
                    out.add("HUD: " + changed + (changed == 1 ? " element" : " elements") + " changed");
                }
                case THEME -> {
                    JsonObject in = s.part(p);
                    String base = in.has("base") && in.get("base").isJsonPrimitive()
                            ? dev.erebus.client.theme.ThemePreset.byId(in.get("base").getAsString()).label : "?";
                    boolean edited = in.has("modified") && in.get("modified").isJsonPrimitive() && in.get("modified").getAsBoolean();
                    out.add("Theme: " + base + (edited ? " (edited)" : "") + (differs(in, cfg.saveTheme()) ? "" : ", the same as yours"));
                }
                case CLIENT -> {
                    JsonObject in = filterClient(s.part(p), opt);
                    JsonObject mine = filterClient(ConfigManager.saveSettings(Erebus.client().all()), opt);
                    int changed = changedSettings(in, mine);
                    out.add("Client settings: " + changed + (changed == 1 ? " setting" : " settings") + " changed");
                }
                case MACROS -> {
                    JsonObject in = s.part(p);
                    int n = in.has("macros") && in.get("macros").isJsonArray() ? in.getAsJsonArray("macros").size() : 0;
                    if (s.backup) {
                        out.add("Macros: replaced by " + n + " from the backup");
                    } else {
                        int room = Math.max(0, dev.erebus.client.macro.Macro.COUNT_MAX - Macros.all().size());
                        int take = Math.min(n, room);
                        out.add("Macros: " + take + (take == n ? "" : " of " + n) + " added next to yours, turned off"
                                + (take < n ? " (the editor holds " + dev.erebus.client.macro.Macro.COUNT_MAX + ")" : ""));
                    }
                }
            }
        }
        // a part that is there but unreadable is skipped, not counted as "nothing changed"
        for (Part p : Part.values()) {
            if (!s.parts.has(p.id) || s.has(p)) continue;
            out.add(p.label + ": unreadable in this file, skipped");
        }
        if (out.isEmpty()) out.add("Nothing to change: none of its parts are selected.");
        return out;
    }

    /**
     * How many settings of one group applying {@code in} over {@code mine} would change. The version written along with
     * the group is no setting.
     */
    static int changedSettings(JsonObject in, JsonObject mine) {
        int changed = 0;
        for (String id : in.keySet()) {
            if (id.equals(ConfigManager.SETTINGS_VERSION_KEY)) continue;
            if (mine.has(id) && differs(in.get(id), mine.get(id))) changed++;
        }
        return changed;
    }

    /**
     * Whether applying {@code in} over {@code mine} would change anything: only what {@code in} has counts, so a share
     * from an older version, without the newer settings, isn't "different" for lacking them, nor for the version of the
     * settings it was written with.
     */
    static boolean differs(JsonElement in, JsonElement mine) {
        if (mine == null) return true;
        if (in.isJsonObject() && mine.isJsonObject()) {
            JsonObject a = in.getAsJsonObject(), b = mine.getAsJsonObject();
            for (String k : a.keySet()) {
                if (!k.equals(ConfigManager.SETTINGS_VERSION_KEY) && differs(a.get(k), b.get(k))) return true;
            }
            return false;
        }
        if (in.isJsonPrimitive() && mine.isJsonPrimitive() && in.getAsJsonPrimitive().isNumber() && mine.getAsJsonPrimitive().isNumber()) {
            return in.getAsDouble() != mine.getAsDouble(); // 4 and 4.0 are the same value
        }
        return !in.equals(mine);
    }

    /** The parts that applying would touch: what the share holds and the options pick (a backup: all it holds). */
    private static List<Part> parts(Share s, Options opt) {
        List<Part> l = new ArrayList<>();
        for (Part p : Part.values()) if (s.has(p) && (s.backup || opt.parts().contains(p))) l.add(p);
        return l;
    }

    // =====================================================================================================
    // Applying it
    // =====================================================================================================

    /** What an import did; {@code note} says when a part only partly applied (macros the editor had no room for). */
    public record Result(List<Part> applied, String backup, String problem, String note) {
    }

    /**
     * Applies the picked parts of a share, after saving a backup of everything as it is (a backup itself is applied
     * whole, keys and all), then saves the config.
     */
    public static Result apply(Share s, Options opt) {
        if (s.problem != null) return new Result(List.of(), null, s.problem, null);
        Options use = s.backup ? Options.everything() : opt;
        List<Part> todo = parts(s, use);
        if (todo.isEmpty()) return new Result(List.of(), null, "None of its parts are selected.", null);
        String backup;
        try {
            backup = write(BACKUP + stamp(), build(Options.everything(), true));
            pruneBackups();
        } catch (IOException e) {
            // without a way back, nothing is changed
            return new Result(List.of(), null, "Could not save a backup, so nothing was changed.", null);
        }
        ConfigManager cfg = Erebus.config();
        String note = null;
        for (Part p : todo) {
            JsonObject in = s.part(p);
            switch (p) {
                case MODULES -> {
                    // an old share may carry the Auto Clicker 1.8 switch: take it as the side before the modules load
                    dev.erebus.client.LegacyMode.migrate(in);
                    cfg.loadModules(filterModules(in, use, null), new HashSet<>());
                }
                case HUD -> {
                    cfg.loadHud(filterHud(in, use));
                    if (Erebus.hud().get("notifications") instanceof NotificationsElement n) n.syncDuration();
                }
                case THEME -> cfg.loadTheme(in);
                case CLIENT -> {
                    ConfigManager.loadSettings(Erebus.client().all(), filterClient(in, use));
                    // a share can open the legacy side or close it: fit the combat modules to it now, not on the next switch
                    dev.erebus.client.LegacyMode.apply(false);
                }
                case MACROS -> {
                    if (s.backup) {
                        Macros.stopAll(); // let go of the keys running macros hold before they're replaced
                        Macros.load(in);
                    } else {
                        JsonObject copy = in.deepCopy();
                        if (!use.keys()) unbindMacros(copy);
                        Macros.ImportResult added = Macros.importText(COMPACT.toJson(copy));
                        // the toast has to say what really came in: a full editor or a bad entry can bring none
                        if (added.added().isEmpty()) {
                            note = "no macros were imported" + (added.problem() == null ? "" : ": " + added.problem());
                        } else if (added.problem() != null) {
                            note = added.added().size() + " macros imported. " + added.problem();
                        }
                    }
                }
            }
        }
        cfg.save();
        return new Result(todo, backup, null, note);
    }

    // =====================================================================================================
    // Leaving out what isn't asked for
    // =====================================================================================================

    /**
     * A modules part with only what the options carry: under each module's current name (a share from before a rename
     * still lands), its on/off state and key bind set to the player's own when those aren't asked for, and key or
     * personal settings dropped (the player's own stay). Names this version has no module for go into {@code unknown}.
     */
    static JsonObject filterModules(JsonObject in, Options opt, Set<String> unknown) {
        in = in.deepCopy();
        dev.erebus.client.CombatRules.mergeJumpReset(in);
        JsonObject out = new JsonObject();
        Set<String> used = new HashSet<>();
        for (Module m : Erebus.modules().all()) {
            String key = null;
            if (in.has(m.name) && in.get(m.name).isJsonObject()) key = m.name;
            for (String former : m.formerNames()) {
                if (key == null && in.has(former) && in.get(former).isJsonObject()) key = former;
            }
            if (key == null) continue;
            used.add(key);
            JsonObject j = in.getAsJsonObject(key);
            // as it is now when not asked for, or when the share doesn't say: loading a module without it would reset it
            // to its default
            if (!opt.onOff() || !j.has("enabled")) j.addProperty("enabled", m.isEnabled());
            if (!opt.keys() || !j.has("keybind")) j.add("keybind", m.keybind.toJson());
            if (j.has("settings") && j.get("settings").isJsonObject()) {
                j.add("settings", filterSettings(m.settings(), j.getAsJsonObject("settings"), opt));
            }
            out.add(m.name, j);
        }
        if (unknown != null) for (String k : in.keySet()) if (!used.contains(k)) unknown.add(k);
        return out;
    }

    /** A HUD part without the elements' key settings (the minimap's zoom keys) unless asked for. */
    static JsonObject filterHud(JsonObject in, Options opt) {
        JsonObject out = in.deepCopy();
        if (!out.has("elements") || !out.get("elements").isJsonObject()) return out;
        JsonObject els = out.getAsJsonObject("elements");
        for (HudElement e : Erebus.hud().all()) {
            if (!els.has(e.id) || !els.get(e.id).isJsonObject()) continue;
            JsonObject j = els.getAsJsonObject(e.id);
            if (!j.has("enabled")) j.addProperty("enabled", e.isEnabled()); // missing would mean "back to default"
            if (j.has("settings") && j.get("settings").isJsonObject()) j.add("settings", filterSettings(e.settings(), j.getAsJsonObject("settings"), opt));
        }
        return out;
    }

    /**
     * The Client part, without the share options themselves (what this page is set to stays the player's own) and with
     * personal settings left out unless the options ask for them: a camera style learned from your mouse is not a
     * preference to hand to a friend.
     */
    static JsonObject filterClient(JsonObject in, Options opt) {
        JsonObject out = filterSettings(Erebus.client().all(), in, opt);
        for (Setting<?> s : Erebus.client().shareSettings()) out.remove(s.id);
        return out;
    }

    /** Drops key binds and personal settings the options do not carry; package-private so a share's filter can be tested. */
    static JsonObject filterSettings(List<? extends Setting<?>> settings, JsonObject in, Options opt) {
        JsonObject out = in.deepCopy();
        for (Setting<?> s : settings) {
            if ((!opt.keys() && s instanceof KeybindSetting) || (!opt.personal() && s.personal)) out.remove(s.id);
        }
        return out;
    }

    /** Takes the keys off every macro in a macros part. */
    private static void unbindMacros(JsonObject macros) {
        if (!macros.has("macros") || !macros.get("macros").isJsonArray()) return;
        JsonArray arr = macros.getAsJsonArray("macros");
        for (JsonElement e : arr) if (e.isJsonObject()) e.getAsJsonObject().addProperty("key", -1);
    }
}
