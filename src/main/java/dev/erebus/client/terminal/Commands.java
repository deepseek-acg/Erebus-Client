package dev.erebus.client.terminal;

import com.mojang.blaze3d.platform.InputConstants;

import dev.erebus.client.Erebus;
import dev.erebus.client.debug.Debuggable;
import dev.erebus.client.debug.Trace;
import dev.erebus.client.hud.HudElement;
import dev.erebus.client.hud.HudManager;
import dev.erebus.client.input.CursorLock;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.input.SlotGuard;
import dev.erebus.client.macro.Macro;
import dev.erebus.client.macro.Macros;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.Blink;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.setting.LayoutSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.Setting;
import dev.erebus.client.util.Pops;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The terminal's built-in commands. They read the game (player, inventory, nearby players, the crosshair, the server,
 * performance, which module has the hands) and change Erebus's own state (modules, settings, binds, HUD, macros,
 * config). None of them sends a packet or acts in the world.
 */
final class Commands {
    /** Printed by the hidden terminal command that unlocks hidden modules. */
    static final String UNLOCK_MESSAGE = "These could be used to bypass anticheat, which we do not condone. "
            + "Use responsibly. Either that or you're a developer, in which case carry on.";

    private Commands() {
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    private static void add(String name, List<String> aliases, String args, String description, String details,
                            Command.Run run, Command.Complete complete) {
        Terminal.register(new Command(name, aliases, args, description, details, run, complete, false));
    }

    /** A command that runs by name but is left out of help, Tab completion and spelling suggestions. */
    private static void addHidden(String name, String args, Command.Run run, Command.Complete complete) {
        Terminal.register(new Command(name, List.of(), args, "", "", run, complete, true));
    }

    static void registerAll() {
        // ---------------------------------------------------------------- the terminal itself
        add("help", List.of("?"), "[command]", "List the commands, or explain one.", "", Commands::help,
                rest -> rest.contains(" ") ? List.of() : commandNames(rest));
        add("clear", List.of("cls"), "", "Clear the screen (Ctrl+L does too).", "", (a, o) -> Terminal.clear(), null);
        add("history", List.of(), "", "Show commands typed in this session.", "", (a, o) -> {
            List<String> h = Terminal.history();
            if (h.isEmpty()) o.dim("Nothing typed yet.");
            for (int i = 0; i < h.size(); i++) o.row(String.valueOf(i + 1), h.get(i));
        }, null);
        add("echo", List.of(), "<text>", "Print the text.", "", (a, o) -> o.line(a.rest()), null);
        add("copy", List.of(), "", "Copy everything on the screen to the clipboard.", "", (a, o) -> {
            StringBuilder b = new StringBuilder();
            for (Terminal.Line l : Terminal.lines()) b.append(l.text().replace('\t', ' ')).append('\n');
            mc().keyboardHandler.setClipboard(b.toString());
            o.ok("Copied " + Terminal.lines().size() + " lines.");
        }, null);

        // ---------------------------------------------------------------- about
        add("version", List.of("ver", "about"), "", "Erebus, Minecraft, Fabric and Java versions.", "", (a, o) -> {
            String loader = FabricLoader.getInstance().getModContainer("fabricloader")
                    .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
            o.row("Erebus", Erebus.VERSION);
            o.row("Minecraft", SharedConstants.getCurrentVersion().name());
            o.row("Fabric Loader", loader);
            o.row("Java", System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")");
            o.row("Mods loaded", FabricLoader.getInstance().getAllMods().size());
            o.row("Modules", Erebus.modules().all().size());
        }, null);

        // ---------------------------------------------------------------- modules and settings
        add("modules", List.of("mods", "ls"), "[category | on | off | text]", "List the modules, all or some.",
                "Pass a category (combat, render, movement...), on or off, or part of a module name.", Commands::modules,
                rest -> Parse.words(rest, categoryWords()));
        add("toggle", List.of("t"), "<module>", "Turn a module on or off.", "",
                (a, o) -> {
                    Module m = a.module();
                    m.toggle();
                    state(o, m);
                }, Commands::completeModule);
        add("enable", List.of("on"), "<module>", "Turn a module on.", "",
                (a, o) -> {
                    Module m = a.module();
                    m.setEnabled(true);
                    state(o, m);
                }, Commands::completeModule);
        add("disable", List.of("off"), "<module>", "Turn a module off.", "",
                (a, o) -> {
                    Module m = a.module();
                    m.setEnabled(false);
                    state(o, m);
                }, Commands::completeModule);
        add("info", List.of("settings"), "<module>", "A module's description, state, key and every setting.", "",
                Commands::info, Commands::completeModule);
        add("get", List.of(), "<module> <setting>", "One setting's value, and what it takes.", "", (a, o) -> {
            Module m = a.module();
            Setting<?> s = a.setting(m.settings(), m.name);
            o.row(m.name + " › " + s.name, show(s));
            o.dim("Takes " + Parse.kind(s) + ". Default: " + showDefault(s) + ".");
            if (!s.description.isEmpty()) o.dim(s.description);
        }, rest -> completeSetting(rest, false));
        add("set", List.of(), "<module> <setting> <value>", "Change a setting.",
                "Accepts on/off (or toggle), a number, \"low high\" for ranges, a mode name, a color like #7457F5, "
                + "a key name, none, or text.", (a, o) -> {
                    Module m = a.module();
                    Setting<?> s = a.setting(m.settings(), m.name);
                    String problem = Parse.set(s, a.rest(), Commands::keyCode);
                    if (problem != null) throw Args.fail(problem);
                    o.ok(m.name + " › " + s.name + " = " + show(s));
                    String asked = Parse.outside(s, a.rest());
                    if (asked != null) o.warn(asked);
                }, rest -> completeSetting(rest, true));
        add("reset", List.of(), "<module> [setting]", "Reset one setting, or all settings of a module.",
                "The keybind and on/off state are kept.", (a, o) -> {
                    Module m = a.module();
                    if (a.empty()) {
                        for (Setting<?> s : m.settings()) {
                            // a saved inventory is no default gone astray: it only goes when it is named
                            if (!(s instanceof KeybindSetting || s instanceof LayoutSetting)) s.reset();
                        }
                        o.ok(m.name + ": every setting back to default.");
                        return;
                    }
                    Setting<?> s = a.setting(m.settings(), m.name);
                    s.reset();
                    o.ok(m.name + " › " + s.name + " = " + show(s));
                }, rest -> completeSetting(rest, false));
        add("bind", List.of(), "<module> [key | none]", "Set or clear a module's toggle key.",
                "Uses key names like R, F4, Right Shift or Keypad 1. Short forms such as rshift, lalt, esc and "
                + "kp1 also work.", (a, o) -> {
                    Module m = a.module();
                    if (a.empty()) {
                        o.row(m.name, m.keybind.isBound() ? m.keybind.keyName() : "no key");
                        return;
                    }
                    String k = a.rest();
                    Integer code = k.equalsIgnoreCase("none") ? Integer.valueOf(KeybindSetting.NONE) : keyCode(k);
                    if (code == null) throw Args.fail("\"" + k + "\" isn't a key name.");
                    m.keybind.set(code);
                    o.ok(m.name + (m.keybind.isBound() ? " toggles with " + m.keybind.keyName() : " has no key now") + ".");
                }, Commands::completeModule);

        // ---------------------------------------------------------------- HUD, macros, config
        add("hud", List.of(), "[list | on <element> | off <element> | preset [name] | reset]",
                "List the HUD elements, turn one on or off, apply a preset, or reset the layout.", "", Commands::hud,
                Commands::completeHud);
        add("macros", List.of("macro"), "[list | run <name> | stop [name] | vars]",
                "List the macros, run or stop one, or show the macro variables.", "", Commands::macros,
                Commands::completeMacros);
        add("config", List.of("cfg"), "[save | load | folder]", "Save the settings now, load them again from disk, or "
                + "open the config folder.", "Load reads config/erebus again and replaces current settings.", (a, o) -> {
                    Path dir = FabricLoader.getInstance().getConfigDir().resolve("erebus");
                    switch (a.word().toLowerCase(Locale.ROOT)) {
                        case "", "path" -> o.row("Config", dir.toAbsolutePath());
                        case "save" -> {
                            Erebus.config().save();
                            o.ok("Saved to " + dir.toAbsolutePath());
                        }
                        case "load", "reload" -> {
                            Erebus.config().load();
                            o.ok("Loaded from " + dir.toAbsolutePath());
                        }
                        case "folder", "open" -> {
                            com.mojang.blaze3d.Blaze3D.openPath(dir);
                            o.ok("Opened " + dir.toAbsolutePath());
                        }
                        default -> throw Args.usage("save, load or folder?");
                    }
                }, rest -> Parse.words(rest, List.of("save", "load", "folder")));
        add("notify", List.of(), "<text>", "Show a test notification.", "", (a, o) -> {
            if (a.empty()) throw Args.usage("What should it say?");
            Notifications.info("Terminal", a.rest());
            o.ok("Sent.");
        }, null);
        add("log", List.of("logs"), "[lines]", "The latest Erebus lines from the game log (logs/latest.log).",
                "Shows Erebus warnings and errors from the game log. Up to 200 lines, 20 by default.", Commands::log, null);

        // ---------------------------------------------------------------- the game
        add("player", List.of("me", "pos"), "", "Show your position, health, food, speed and held item.", "", Commands::player, null);
        add("inv", List.of("inventory", "hotbar"), "", "Your hotbar, offhand and armor, and how many totems you have.", "",
                Commands::inv, null);
        add("near", List.of("players"), "[radius]", "Players around you: distance, health, what they hold, pops.",
                "Within 64 blocks by default (up to 256), nearest first.", Commands::near, null);
        add("target", List.of("look"), "", "What the crosshair is on.", "", Commands::target, null);
        add("server", List.of(), "", "The server: address, brand, players, your ping.", "", Commands::server, null);
        add("perf", List.of("fps"), "", "Frame rate, memory and what's loaded.", "", Commands::perf, null);
        add("locks", List.of("input"), "", "Show who holds the keys, mouse, cursor and camera right now.",
                "Shows which module holds the shared keys and mouse, who holds the inventory cursor, whether slot keys "
                + "are locked, and whether the camera is being turned.",
                Commands::locks, null);

        // ---------------------------------------------------------------- looking into a module while you play
        lookInto("crystal", List.of("ca"), dev.erebus.client.module.combat.CrystalAura.class,
                "Crystal Aura: current spot, target hurt time and movement, blasts and d-tap timing.");
        lookInto("anchor", List.of("asa"), dev.erebus.client.module.combat.AutoSafeAnchor.class,
                "Safe Anchor: sequence stage and the tick each click was sent.");
        lookInto("anchoraura", List.of("aa"), dev.erebus.client.module.combat.AnchorAura.class,
                "Anchor Aura: sequence stage and the tick each click was sent.");
        lookInto("mace", List.of(), dev.erebus.client.module.combat.AutoMace.class,
                "Auto Mace: target, incoming hit, swings and whether the server answered.");
        add("debug", List.of("dbg"), "<module> [" + LOOK_SUBS + "]", "Inspect any module that supports debugging.",
                "Same as the module's own command (crystal, anchor, anchoraura, mace), by module name. " + LOOK_HELP,
                (a, o) -> {
                    Module m = a.module();
                    if (!(m instanceof Debuggable d)) throw Args.fail(m.name + " has nothing to look into. These do: " + lookable() + ".");
                    lookInto(m, d, a, o, "debug " + m.name.toLowerCase(Locale.ROOT));
                }, Commands::completeModule);

        // ---------------------------------------------------------------- hidden commands
        // the hidden modules open only for the owner's passphrase (UnlockKey); anything else is refused without a word
        // on what the command is for
        addHidden("unlock", "<passphrase>", (a, o) -> {
            if (!UnlockKey.matches(a.rest())) {
                o.line(EasterEggs.unlockFailed());
                return;
            }
            EasterEggs.unlocked();
            Erebus.modules().unlockAll();
            o.line(UNLOCK_MESSAGE);
        }, null);
    }

    // ===================================================================================================== looking into modules

    private static final String LOOK_SUBS = "state | stats | log [lines] | rec [on|off] | clear";
    private static final String LOOK_HELP = "With no argument, shows what the module is doing now. stats: counters since the last clear. "
                + "rec: start or stop recording decisions while you play, kept in memory, newest " + Trace.CAPACITY + " lines. "
                + "log [lines]: newest recorded lines (25 by default), each with its age in ticks. clear: empty the recording and "
                + "counters. Modules pause while a screen is open, so close the terminal to play.";

    /** A command that looks into one module: its state, its counters, and its recording. */
    private static void lookInto(String name, List<String> aliases, Class<? extends Module> type, String description) {
        add(name, aliases, "[" + LOOK_SUBS + "]", description, LOOK_HELP, (a, o) -> {
            Module m = Erebus.modules().get(type);
            if (!(m instanceof Debuggable d)) throw Args.fail("That module is not loaded.");
            lookInto(m, d, a, o, name);
        }, rest -> rest.contains(" ") ? List.of() : Parse.words(rest, List.of("state", "stats", "log", "rec", "clear")));
    }

    private static void lookInto(Module m, Debuggable d, Args a, Terminal.Out o, String cmd) {
        String sub = a.empty() ? "state" : a.word().toLowerCase(Locale.ROOT);
        Trace trace = d.trace();
        switch (sub) {
            case "state", "now" -> {
                o.head(m.name + ": now");
                d.debugState(o::row);
                if (trace.on()) o.dim("Recording: " + trace.size() + " lines so far. Use " + cmd + " log to view them.");
                else o.dim("Use " + cmd + " rec to record what it decides while you play, or " + cmd + " stats for counters.");
            }
            case "stats" -> {
                o.head(m.name + ": counters");
                d.debugStats(o::row);
                o.dim(cmd + " clear starts them over.");
            }
            case "log" -> {
                int n = a.integer(25, 1, Trace.CAPACITY);
                List<Trace.Entry> lines = trace.last(n);
                if (lines.isEmpty()) {
                    o.dim(trace.on() ? "Recording, but nothing has happened yet. Close the terminal and play, then look again."
                            : "Nothing recorded. " + cmd + " rec starts a recording.");
                    return;
                }
                o.head(m.name + ": the last " + lines.size() + " of " + trace.size() + " lines" + (trace.on() ? "" : " (recording stopped)"));
                long now = Trace.now();
                for (Trace.Entry e : lines) o.row((now - e.tick()) + "t ago", e.shown());
            }
            case "rec", "record" -> {
                String w = a.empty() ? (trace.on() ? "off" : "on") : a.word().toLowerCase(Locale.ROOT);
                if (w.equals("on") || w.equals("start")) {
                    trace.start();
                    o.ok("Recording " + m.name + ": " + d.traceWhat() + ".");
                    o.dim("Close the terminal and play, then " + cmd + " log. The newest " + Trace.CAPACITY + " lines are kept, in memory only.");
                } else if (w.equals("off") || w.equals("stop")) {
                    trace.stop();
                    o.ok("Stopped recording " + m.name + ". " + trace.size() + " lines kept (" + cmd + " log).");
                } else {
                    throw Args.usage("Use rec on or rec off.");
                }
            }
            case "clear", "reset" -> {
                trace.clear();
                d.resetStats();
                o.ok("Cleared " + m.name + "'s recording and counters" + (trace.on() ? ". Recording continues." : "."));
            }
            default -> throw Args.usage("Use " + cmd + " with state, stats, log, rec or clear.");
        }
    }

    /** The modules the debug command can look into. */
    private static String lookable() {
        List<String> n = new ArrayList<>();
        for (Module m : Erebus.modules().all()) if (m instanceof Debuggable) n.add(m.name);
        return String.join(", ", n);
    }

    // ===================================================================================================== terminal

    private static List<String> commandNames(String rest) {
        List<String> names = new ArrayList<>();
        for (Command c : Terminal.commands()) if (!c.hidden) names.add(c.name);
        return Parse.words(rest, names);
    }

    private static void help(Args a, Terminal.Out o) {
        if (!a.empty()) {
            String n = a.word();
            Command c = Terminal.command(n);
            if (c == null || c.hidden) throw Args.fail("No command named \"" + n + "\".");
            o.head(c.usage());
            o.line(c.description);
            if (!c.details.isEmpty()) o.dim(c.details);
            if (!c.aliases.isEmpty()) o.dim("Also: " + String.join(", ", c.aliases));
            return;
        }
        o.head("Commands");
        for (Command c : Terminal.commands()) if (!c.hidden) o.row(c.name, c.description);
        o.dim("Run help <command> to see its arguments. Module and setting names work with or without spaces "
                + "(set auto totem mode smart, or set autototem mode smart).");
    }

    // ===================================================================================================== modules

    private static List<String> categoryWords() {
        List<String> w = new ArrayList<>();
        for (Category c : Category.values()) w.add(c.label.toLowerCase(Locale.ROOT));
        w.add("on");
        w.add("off");
        return w;
    }

    private static void modules(Args a, Terminal.Out o) {
        String filter = a.rest().toLowerCase(Locale.ROOT);
        Category cat = null;
        for (Category c : Category.values()) if (c.label.equalsIgnoreCase(filter)) cat = c;
        int shown = 0, on = 0;
        for (Module m : Erebus.modules().all()) {
            boolean keep = filter.isEmpty() || (cat != null ? m.category == cat
                    : filter.equals("on") ? m.isEnabled()
                    : filter.equals("off") ? !m.isEnabled()
                    : Parse.compact(m.name).contains(Parse.compact(filter)));
            if (!keep) continue;
            shown++;
            if (m.isEnabled()) on++;
            String key = m.keybind.isBound() ? " · " + m.keybind.keyName() : "";
            Terminal.print(m.name + "\t" + (m.isEnabled() ? "on" : "off") + " · " + m.category.label + key,
                    m.isEnabled() ? Terminal.Kind.OK : Terminal.Kind.OUT);
        }
        if (shown == 0) throw Args.fail("No modules match \"" + a.rest() + "\".");
        o.dim(shown + " modules, " + on + " on.");
    }

    private static void state(Terminal.Out o, Module m) {
        if (m.isEnabled()) o.ok(m.name + " is on.");
        else o.line(m.name + " is off.");
    }

    private static void info(Args a, Terminal.Out o) {
        Module m = a.module();
        o.head(m.name + " · " + m.category.label + " · " + (m.isEnabled() ? "on" : "off"));
        if (!m.description.isEmpty()) o.dim(m.description);
        o.row("Key", m.keybind.isBound() ? m.keybind.keyName() : "none");
        String suffix = m.suffix();
        if (suffix != null) o.row("Status", suffix);
        String warning = m.shownWarning();
        if (warning != null) o.warn(warning);
        String group = null;
        for (Setting<?> s : m.settings()) {
            if (s.group != null && !s.group.equals(group)) {
                group = s.group;
                o.head(group);
            }
            Terminal.print(s.name + "\t" + show(s) + (s.isVisible() ? "" : "  (hidden now)"),
                    s.isVisible() ? Terminal.Kind.OUT : Terminal.Kind.DIM);
        }
    }

    /** A setting's value, keys by name. */
    static String show(Setting<?> s) {
        if (s instanceof KeybindSetting k) return k.isBound() ? k.keyName() : "none";
        return Parse.format(s);
    }

    private static String showDefault(Setting<?> s) {
        Object d = s.defaultValue();
        if (s instanceof KeybindSetting) return KeybindSetting.keyName((Integer) d);
        if (d instanceof Boolean b) return b ? "on" : "off";
        if (d instanceof dev.erebus.client.setting.RangeSetting.Range r) return trim(r.low()) + " " + trim(r.high());
        if (d instanceof Double v) return trim(v);
        if (d instanceof Integer c && s instanceof dev.erebus.client.setting.ColorSetting) {
            return dev.erebus.client.util.Colors.toHex(c, true);
        }
        return String.valueOf(d);
    }

    private static String trim(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.format(Locale.ROOT, "%.2f", d);
    }

    private static List<String> completeModule(String rest) {
        return Parse.complete(rest, Erebus.modules().all(), Args::names, null);
    }

    /** Module, then setting, then (with {@code values}) the setting's possible values where there's a short list. */
    private static List<String> completeSetting(String rest, boolean values) {
        return Parse.complete(rest, Erebus.modules().all(), Args::names, (m, afterModule) ->
                Parse.complete(afterModule, settingsOf(m), Args::names, values ? (s, afterSetting) -> {
                    if (s instanceof BoolSetting) return Parse.words(afterSetting, List.of("on", "off", "toggle"));
                    if (s instanceof ModeSetting ms) return Parse.words(afterSetting, ms.modes());
                    return List.of();
                } : (s, after) -> List.of()));
    }

    private static List<Setting<?>> settingsOf(Module m) {
        // every setting, keys included: a module's other keys (Crystal Aura's Speed up/down, Hold key) are settings too
        return new ArrayList<>(m.settings());
    }

    // ===================================================================================================== keys

    private static final Map<String, Integer> KEY_ALIASES = Map.ofEntries(
            Map.entry("rshift", InputConstants.KEY_RSHIFT), Map.entry("lshift", InputConstants.KEY_LSHIFT),
            Map.entry("rctrl", InputConstants.KEY_RCONTROL), Map.entry("lctrl", InputConstants.KEY_LCONTROL),
            Map.entry("rcontrol", InputConstants.KEY_RCONTROL), Map.entry("lcontrol", InputConstants.KEY_LCONTROL),
            Map.entry("ralt", InputConstants.KEY_RALT), Map.entry("lalt", InputConstants.KEY_LALT),
            Map.entry("esc", InputConstants.KEY_ESCAPE), Map.entry("del", InputConstants.KEY_DELETE),
            Map.entry("ins", InputConstants.KEY_INSERT), Map.entry("pgup", InputConstants.KEY_PAGEUP),
            Map.entry("pgdn", InputConstants.KEY_PAGEDOWN), Map.entry("caps", InputConstants.KEY_CAPSLOCK),
            Map.entry("return", InputConstants.KEY_RETURN), Map.entry("backtick", InputConstants.KEY_GRAVE),
            Map.entry("grave", InputConstants.KEY_GRAVE));

    /** A key's code from its name (as the game shows it, a short form, or the key number); null if it isn't one. */
    static Integer keyCode(String name) {
        String n = Parse.compact(name);
        if (n.isEmpty()) return null;
        if (KEY_ALIASES.containsKey(n)) return KEY_ALIASES.get(n);
        if (n.matches("kp\\d")) return digit(n.charAt(2), InputConstants.KEY_NUMPAD0, InputConstants.KEY_NUMPAD1);
        if (name.strip().length() == 1) { // a letter, digit or symbol: the key that types it on this layout
            char c = Character.toUpperCase(name.strip().charAt(0));
            if (c >= 'A' && c <= 'Z') return InputConstants.KEY_A + (c - 'A');
            if (c >= '0' && c <= '9') return digit(c, InputConstants.KEY_0, InputConstants.KEY_1);
        }
        for (int code = InputConstants.KEY_A; code <= org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_COUNT - 1; code++) {
            String shown = KeybindSetting.keyName(code);
            if (shown != null && Parse.compact(shown).equals(n)) return code;
        }
        if (n.matches("\\d{2,3}")) { // a raw key number (SDL scancode)
            int code = Integer.parseInt(n);
            if (code >= InputConstants.KEY_A && code <= org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_COUNT - 1) return code;
        }
        return null;
    }

    /** The key of a digit: scancodes run 1 to 9, with 0 after the 9. */
    private static int digit(char c, int zero, int one) {
        return c == '0' ? zero : one + (c - '1');
    }

    // ===================================================================================================== HUD

    private static HudElement element(Args a) {
        if (a.empty()) throw Args.usage("Which element?");
        Parse.Match<HudElement> m = Parse.match(a.rest(), Erebus.hud().all(), e -> List.of(e.name, e.id));
        if (m == null) {
            List<String> names = new ArrayList<>();
            for (HudElement e : Erebus.hud().all()) {
                names.add(e.name);
                names.add(e.id);
            }
            String near = Parse.closest(a.rest(), names);
            throw Args.fail("No HUD element named \"" + a.rest() + "\"." + (near != null ? " Did you mean " + near + "?" : " Type hud for the list."));
        }
        return m.item();
    }

    private static void hud(Args a, Terminal.Out o) {
        HudManager hud = Erebus.hud();
        switch (a.word().toLowerCase(Locale.ROOT)) {
            case "", "list", "ls" -> {
                for (HudElement e : hud.all()) {
                    Terminal.print(e.name + "\t" + (e.isEnabled() ? "on" : "off") + " · " + e.id + " · "
                            + Math.round(e.scale.get() * 100) + "%", e.isEnabled() ? Terminal.Kind.OK : Terminal.Kind.OUT);
                }
                o.dim("Preset: " + (hud.preset() != null ? hud.preset() : "custom"));
            }
            case "on", "show", "enable" -> {
                HudElement e = element(a);
                hud.setEnabled(e, true);
                o.ok(e.name + " is shown.");
            }
            case "off", "hide", "disable" -> {
                HudElement e = element(a);
                hud.setEnabled(e, false);
                o.ok(e.name + " is hidden.");
            }
            case "preset" -> {
                if (a.empty()) {
                    o.row("Presets", String.join(", ", HudManager.PRESETS.keySet()));
                    return;
                }
                String want = null;
                for (String p : HudManager.PRESETS.keySet()) if (p.equalsIgnoreCase(a.rest())) want = p;
                if (want == null) throw Args.fail("No preset \"" + a.rest() + "\": " + String.join(", ", HudManager.PRESETS.keySet()) + ".");
                hud.applyPreset(want);
                o.ok("Applied the " + want + " preset.");
            }
            case "reset" -> {
                hud.resetLayout();
                o.ok("Every element is back in its default place and size.");
            }
            default -> throw Args.usage("Use list, on, off, preset or reset.");
        }
    }

    private static List<String> completeHud(String rest) {
        int sp = rest.indexOf(' ');
        if (sp < 0) return Parse.words(rest, List.of("list", "on", "off", "preset", "reset"));
        String sub = rest.substring(0, sp).toLowerCase(Locale.ROOT);
        String after = rest.substring(sp + 1);
        List<String> out = new ArrayList<>();
        List<String> found = switch (sub) {
            case "on", "off", "show", "hide" -> Parse.complete(after, Erebus.hud().all(), e -> List.of(e.name, e.id), null);
            case "preset" -> Parse.words(after, HudManager.PRESETS.keySet());
            default -> List.of();
        };
        for (String f : found) out.add(rest.substring(0, sp + 1) + f);
        return out;
    }

    // ===================================================================================================== macros

    private static Macro macro(Args a) {
        if (a.empty()) throw Args.usage("Which macro?");
        Parse.Match<Macro> m = Parse.match(a.rest(), Macros.all(), mac -> List.of(mac.name));
        if (m == null) throw Args.fail("No macro named \"" + a.rest() + "\". Type macros for the list.");
        return m.item();
    }

    private static void macros(Args a, Terminal.Out o) {
        switch (a.word().toLowerCase(Locale.ROOT)) {
            case "", "list", "ls" -> {
                if (Macros.all().isEmpty()) o.dim("No macros yet. Make one in Client › Macro Editor.");
                for (Macro m : Macros.all()) {
                    String state = Macros.running(m) ? "running" : m.enabled ? "on" : "off";
                    String key = m.key != KeybindSetting.NONE ? " · " + KeybindSetting.keyName(m.key) : "";
                    Terminal.print(m.name + "\t" + state + " · " + m.trigger.label + key + " · " + m.steps.size() + " steps",
                            Macros.running(m) ? Terminal.Kind.OK : Terminal.Kind.OUT);
                }
            }
            case "run", "start" -> {
                Macro m = macro(a);
                Macros.request(m);
                o.ok("Running " + m.name + ". It starts when the menu closes, since macros pause while a screen is open.");
            }
            case "stop" -> {
                if (a.empty()) {
                    Macros.stopAll();
                    o.ok("Stopped every macro.");
                    return;
                }
                Macro m = macro(a);
                Macros.stop(m);
                o.ok("Stopped " + m.name + ".");
            }
            case "vars", "variables" -> {
                Map<String, Double> vars = Macros.vars();
                if (vars.isEmpty()) o.dim("No variables set.");
                for (Map.Entry<String, Double> e : vars.entrySet()) o.row(e.getKey(), trim(e.getValue()));
            }
            default -> throw Args.usage("Use list, run, stop or vars.");
        }
    }

    private static List<String> completeMacros(String rest) {
        int sp = rest.indexOf(' ');
        if (sp < 0) return Parse.words(rest, List.of("list", "run", "stop", "vars"));
        String sub = rest.substring(0, sp).toLowerCase(Locale.ROOT);
        if (!sub.equals("run") && !sub.equals("stop")) return List.of();
        List<String> out = new ArrayList<>();
        for (String f : Parse.complete(rest.substring(sp + 1), Macros.all(), m -> List.of(m.name), null)) {
            out.add(rest.substring(0, sp + 1) + f);
        }
        return out;
    }

    // ===================================================================================================== log

    private static void log(Args a, Terminal.Out o) {
        int n = a.integer(20, 1, 200);
        // the game writes its log under the folder it was started in, which is the game folder for the launcher
        Path file = Path.of("logs", "latest.log").toAbsolutePath();
        if (!Files.isRegularFile(file)) file = FabricLoader.getInstance().getGameDir().resolve("logs").resolve("latest.log");
        if (!Files.isRegularFile(file)) throw Args.fail("There's no game log at " + file + ".");
        // streamed, keeping only the newest n Erebus entries and the stack lines under them: a long session's log is tens
        // of MB, and reading it whole on this thread would freeze the frame the command ran in
        final long maxBytes = 64L << 20;
        java.util.ArrayDeque<List<String>> groups = new java.util.ArrayDeque<>();
        List<String> group = null;
        long bytes = 0;
        int total = 0; // lines kept, traces included, so `log 200` prints about 200 lines
        try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                bytes += line.length() + 1L;
                if (bytes > maxBytes) {
                    throw Args.fail("The log is over " + (maxBytes >> 20) + " MB. Open it in a text editor instead: " + file);
                }
                boolean head = line.contains("(Erebus)") || line.contains("/Erebus]") || line.contains("[Erebus");
                boolean trace = line.startsWith("\t") || line.startsWith("Caused by");
                if (head) {
                    group = new ArrayList<>();
                    group.add(line);
                    groups.addLast(group);
                    total++;
                    while (groups.size() > 1 && total > n) total -= groups.removeFirst().size(); // older lines can't print
                } else if (trace && group != null && group.size() < 100) {
                    group.add(line);
                    total++;
                } else {
                    group = null;
                }
            }
        } catch (IOException e) {
            throw Args.fail("Couldn't read " + file + ": " + e.getMessage());
        }
        if (groups.isEmpty()) {
            o.dim("Nothing from Erebus in " + file.getFileName() + " this session.");
            return;
        }
        for (List<String> g : groups) {
            for (String l : g) {
                Terminal.print(l, l.contains("ERROR") || l.startsWith("\t") || l.startsWith("Caused by") ? Terminal.Kind.ERROR
                        : l.contains("WARN") ? Terminal.Kind.WARN : Terminal.Kind.OUT);
            }
        }
    }

    // ===================================================================================================== game

    private static Player player() {
        if (mc().player == null || mc().level == null) throw Args.fail("Not in a world.");
        return mc().player;
    }

    private static String f1(double d) {
        return String.format(Locale.ROOT, "%.1f", d);
    }

    private static String item(ItemStack s) {
        if (s.isEmpty()) return "empty";
        String n = s.getHoverName().getString() + (s.getCount() > 1 ? " ×" + s.getCount() : "");
        if (s.isDamageableItem()) n += " (" + (s.getMaxDamage() - s.getDamageValue()) + "/" + s.getMaxDamage() + ")";
        return n;
    }

    private static void player(Args a, Terminal.Out o) {
        Player p = player();
        BlockPos b = p.blockPosition();
        o.row("Position", f1(p.getX()) + ", " + f1(p.getY()) + ", " + f1(p.getZ()) + "  (block " + b.getX() + " " + b.getY() + " " + b.getZ() + ")");
        o.row("Dimension", p.level().dimension().identifier().toString());
        o.row("Facing", f1(net.minecraft.util.Mth.wrapDegrees(p.getYRot())) + "° yaw, " + f1(p.getXRot()) + "° pitch, " + p.getDirection().getName());
        o.row("Health", f1(p.getHealth()) + " / " + f1(p.getMaxHealth()) + (p.getAbsorptionAmount() > 0 ? " + " + f1(p.getAbsorptionAmount()) + " absorption" : ""));
        o.row("Food", p.getFoodData().getFoodLevel() + ", saturation " + f1(p.getFoodData().getSaturationLevel()));
        o.row("Armor", p.getArmorValue() + " points");
        o.row("Experience", "level " + p.experienceLevel);
        o.row("Speed", f1(Erebus.hud().speedKmh()) + " km/h" + (p.onGround() ? ", on the ground" : ", in the air")
                + (p.fallDistance > 0 ? ", falling " + f1(p.fallDistance) : ""));
        o.row("Slot", (p.getInventory().getSelectedSlot() + 1) + ": " + item(p.getMainHandItem()));
        o.row("Pops", Pops.count(p));
        if (mc().gameMode != null) o.row("Game mode", mc().gameMode.getPlayerMode().getName());
        if (!p.getActiveEffects().isEmpty()) {
            List<String> fx = new ArrayList<>();
            p.getActiveEffects().forEach(e -> fx.add(e.getEffect().value().getDisplayName().getString() + " " + (e.getAmplifier() + 1)
                    + (e.isInfiniteDuration() ? "" : " " + e.getDuration() / 20 + "s")));
            o.row("Effects", String.join(", ", fx));
        }
    }

    private static void inv(Args a, Terminal.Out o) {
        Player p = player();
        int selected = p.getInventory().getSelectedSlot();
        for (int i = 0; i < 9; i++) {
            Terminal.print((i + 1) + (i == selected ? " (held)" : "") + "\t" + item(p.getInventory().getItem(i)),
                    i == selected ? Terminal.Kind.OK : Terminal.Kind.OUT);
        }
        o.row("Offhand", item(p.getOffhandItem()));
        for (EquipmentSlot s : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            o.row(s.getName().substring(0, 1).toUpperCase(Locale.ROOT) + s.getName().substring(1), item(p.getItemBySlot(s)));
        }
        int totems = 0, crystals = 0, free = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.isEmpty()) free++;
            if (s.is(Items.TOTEM_OF_UNDYING)) totems += s.getCount();
            if (s.is(Items.END_CRYSTAL)) crystals += s.getCount();
        }
        if (p.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) totems++;
        o.dim(totems + " totems, " + crystals + " crystals, " + free + " free slots.");
    }

    private static void near(Args a, Terminal.Out o) {
        Player me = player();
        int r = a.integer(64, 1, 256);
        List<Player> found = new ArrayList<>();
        for (Player p : mc().level.players()) if (p != me && !Blink.isCopy(p) && p.distanceTo(me) <= r) found.add(p);
        if (found.isEmpty()) {
            o.dim("Nobody within " + r + " blocks.");
            return;
        }
        found.sort(Comparator.comparingDouble(p -> p.distanceTo(me)));
        for (Player p : found) {
            o.row(p.getName().getString(), f1(p.distanceTo(me)) + " m · " + f1(p.getHealth() + p.getAbsorptionAmount()) + " hp · "
                    + item(p.getMainHandItem()) + (p.getOffhandItem().isEmpty() ? "" : " / " + item(p.getOffhandItem()))
                    + (Pops.count(p) > 0 ? " · " + Pops.count(p) + " pops" : ""));
        }
    }

    private static void target(Args a, Terminal.Out o) {
        Player me = player();
        HitResult hit = mc().hitResult;
        if (hit == null || hit.getType() == HitResult.Type.MISS) {
            o.dim("Nothing in reach under the crosshair.");
            return;
        }
        double dist = me.getEyePosition().distanceTo(hit.getLocation());
        if (hit instanceof BlockHitResult b) {
            BlockPos p = b.getBlockPos();
            o.row("Block", BuiltInRegistries.BLOCK.getKey(mc().level.getBlockState(p).getBlock()).toString());
            o.row("At", p.getX() + " " + p.getY() + " " + p.getZ() + ", " + b.getDirection().getName() + " face");
        } else if (hit instanceof EntityHitResult e) {
            Entity en = e.getEntity();
            o.row("Entity", en.getName().getString() + " (" + BuiltInRegistries.ENTITY_TYPE.getKey(en.getType()) + ")");
            if (en instanceof LivingEntity l) o.row("Health", f1(l.getHealth()) + " / " + f1(l.getMaxHealth()));
        }
        o.row("Distance", f1(dist) + " blocks from your eyes");
    }

    private static void server(Args a, Terminal.Out o) {
        player();
        ServerData data = mc().getCurrentServer();
        if (mc().isLocalServer()) o.row("Server", "singleplayer (integrated server)");
        else if (data != null) o.row("Server", data.name + " (" + data.ip + ")");
        var conn = mc().getConnection();
        if (conn == null) return;
        if (conn.serverBrand() != null) o.row("Brand", conn.serverBrand());
        o.row("Players", conn.getOnlinePlayers().size() + " in the tab list");
        PlayerInfo me = conn.getPlayerInfo(mc().player.getUUID());
        if (me != null) o.row("Ping", me.getLatency() + " ms");
    }

    private static void perf(Args a, Terminal.Out o) {
        Runtime rt = Runtime.getRuntime();
        long used = (rt.totalMemory() - rt.freeMemory()) >> 20, max = rt.maxMemory() >> 20;
        o.row("FPS", mc().getFps());
        o.row("Memory", used + " / " + max + " MB (" + (used * 100 / Math.max(1, max)) + "%)");
        o.row("Render distance", mc().options.getEffectiveRenderDistance() + " chunks");
        if (mc().level != null) o.row("Entities", mc().level.getEntityCount());
        o.row("Window", mc().getWindow().getWidth() + "×" + mc().getWindow().getHeight() + ", GUI scale " + mc().getWindow().getGuiScale());
        o.row("CPU threads", rt.availableProcessors());
    }

    private static void locks(Args a, Terminal.Out o) {
        o.row("Hands", nobody(InputLock.holderName()));
        o.row("Cursor", nobody(CursorLock.holderName()));
        o.row("Slot keys", SlotGuard.holderName() == null ? "yours" : "held back by " + SlotGuard.holderName());
        o.row("Camera", MouseSim.active() ? (MouseSim.returning() ? "turning back" : "being turned")
                + (MouseSim.holdingCamera() ? ", your mouse held off" : "") : "yours");
        Object holder = dev.erebus.client.input.HeldView.owner();
        if (holder != null) {
            o.row("View", (dev.erebus.client.input.HeldView.syncing() ? "your player is turning back onto your view"
                    : "held for " + (holder instanceof Module m ? m.name : "a module") + ": your mouse turns only your view"));
        }
        o.row("Screen", mc().gui.screen() == null ? "none" : mc().gui.screen().getClass().getSimpleName());
        o.dim("The terminal itself is a screen: modules that wait for no screen are waiting now.");
    }

    private static String nobody(String name) {
        return name == null ? "free" : name;
    }
}
