package dev.erebus.client.macro;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import dev.erebus.client.Erebus;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.module.Module;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.Setting;
import dev.erebus.client.util.Pops;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The player's own macros (see {@link Macro}): a key, or something that happens in the game, runs a list of steps, which
 * only press the keys and clicks a player would (see {@link InputSim}), so the game does the rest with its own crosshair,
 * hands and packets.
 *
 * <p>A step list runs one step at a time: an input presses its key, a wait runs out its ticks (plus a random extra, even
 * or Gaussian), an If or a Repeat runs its own list, and a Set writes a variable. Values are expressions ({@link Expr}):
 * numbers, variables, the game values a macro can read, arithmetic and random functions. Macros can also turn modules on
 * and off, change their settings and run each other, which is how they compose. They pause while a screen is open (their
 * keys would type into it), stop when the world changes, and repeat after their last step only while their key is held
 * and Repeat is on. The dashboard's Run now button closes the menu and asks for a macro to start once no screen is open.
 */
public final class Macros {
    private static final Minecraft mc = Minecraft.getInstance();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    /** The file version written by this build: 3 since keys are SDL scancodes (1.21.11 and before wrote 2). */
    private static final int VERSION = 3;
    private static final int SDL_KEY_VERSION = 3;
    private static final Gson COMPACT = new Gson();

    private static final List<Macro> MACROS = new ArrayList<>();
    private static final List<Run> RUNNING = new ArrayList<>();
    /** Keys a macro changed, with what they were before, put back when the run that changed them stops (sneak, jump). */
    private static final Map<KeyMapping, Boolean> CHANGED = new LinkedHashMap<>();
    /** The run that changed each key in {@link #CHANGED}, so stopping one run lets go of its own keys only. */
    private static final Map<KeyMapping, Run> OWNER = new LinkedHashMap<>();
    /** Keys a step pressed for one tick (jump), put back on the next tick. */
    private static final List<KeyMapping> ONE_TICK = new ArrayList<>();
    /** Macros as the player's own input: they step aside while a module holds the hands (InputLock). */
    private static final Object HANDS = new Object();
    /** The user variables every macro shares (lower-case names), so one macro can hand a value to another. */
    private static final Map<String, Double> VARS = new LinkedHashMap<>();
    /** Most variables kept: a Set in a loop can't grow the map without end. */
    public static final int VARS_MAX = 64;
    /** Game events from hooks (some on packet handling), handled at the start of the next tick. */
    private static final Queue<Event> EVENTS = new ConcurrentLinkedQueue<>();
    /** Deepest a Run macro may call others (and never itself, directly or around a loop). */
    public static final int CALL_DEPTH_MAX = 4;
    /** Ticks an input step waits for a module to let go of the hands before it is skipped. */
    private static final int LOCK_WAIT_MAX = 10;
    /** Iterations a Repeat may run (a while that never ends still yields, one step a tick, but stops here). */
    private static final int LOOP_MAX = 10_000;
    private static final Pattern VAR_NAME = Pattern.compile("[a-z_][a-z0-9_]{0,15}");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z_][A-Za-z0-9_]{0,15})}");

    /** A macro the dashboard asked to run, started on the next tick once no screen is open. */
    private static Macro pending;
    /** The world and the player the runs belong to, so a respawn or another world doesn't carry them over. */
    private static ClientLevel level;
    private static LocalPlayer player;
    /** Ticks in this world, for interval triggers and the {@code tick} value. */
    private static long worldTicks;
    private static int lastHurtTime;
    private static float lastHealth = -1;

    private Macros() {
    }

    public static List<Macro> all() {
        return Collections.unmodifiableList(MACROS);
    }

    public static Macro byName(String name) {
        if (name == null) return null;
        for (Macro m : MACROS) if (m.name.equals(name)) return m;
        for (Macro m : MACROS) if (m.name.equalsIgnoreCase(name.trim())) return m;
        return null;
    }

    /**
     * A new macro, saved with the next config write, or null when there are already {@link Macro#COUNT_MAX}: the cap
     * lives here so no page can make one a save would truncate away.
     */
    public static Macro create() {
        if (MACROS.size() >= Macro.COUNT_MAX) return null;
        Macro m = new Macro(uniqueName("Macro " + (MACROS.size() + 1), "", null));
        MACROS.add(m);
        return m;
    }

    /**
     * A copy of a macro's steps and conditions under a new unique name, or null when there are already
     * {@link Macro#COUNT_MAX}. The copy starts off with no key, so it can't press the same key twice: its own
     * key and On switch are left for the player to set.
     */
    public static Macro duplicate(Macro m) {
        if (m == null || MACROS.size() >= Macro.COUNT_MAX) return null;
        // a copy of a copy is "X copy 2", not "X copy copy": a name already ending in a copy tail drops it
        String base = m.displayName().replaceAll("(?i) copy( \\d+)?$", "");
        Macro copy = new Macro(m, uniqueName(base, " copy", null));
        copy.key = dev.erebus.client.setting.KeybindSetting.NONE; // one key can't run both, pressing it all twice
        copy.enabled = false;
        // an event trigger isn't copied either: a copy that fires on every hit beside the original is the same double
        // run the no-key rule exists to prevent
        copy.trigger = Macro.Trigger.KEY;
        copy.triggerText = "";
        copy.triggerValue = 20;
        copy.restart = false;
        MACROS.add(copy);
        return copy;
    }

    /**
     * A name no other macro (except {@code except}) has: {@code base} then {@code tail}, kept inside
     * {@link Macro#NAME_MAX}. A number a taken name needs goes after the tail, so copies read "X copy 2"
     * rather than "X copy copy", and a long name loses only the room the number needs.
     */
    public static String uniqueName(String base, String tail, Macro except) {
        String stem = base == null ? "" : base.trim();
        if (stem.isEmpty()) stem = "Macro";
        String add = tail == null ? "" : tail;
        for (int i = 1; ; i++) {
            String suffix = i == 1 ? add : add + " " + i;
            String name = stem;
            if (name.length() + suffix.length() > Macro.NAME_MAX) {
                name = name.substring(0, Math.max(1, Macro.NAME_MAX - suffix.length())).trim();
            }
            name += suffix;
            if (!taken(name, except)) return name;
        }
    }

    private static boolean taken(String name, Macro except) {
        // names are resolved case-insensitively (byName), so two that differ only in case would be one too many
        for (Macro m : MACROS) if (m != except && m.name.equalsIgnoreCase(name)) return true;
        return false;
    }

    public static void remove(Macro m) {
        stop(m);
        MACROS.remove(m);
    }

    /** Turns a macro on or off; turning it off also stops it, so off always means it isn't pressing keys. */
    public static void toggle(Macro m) {
        m.enabled = !m.enabled;
        if (!m.enabled) stop(m);
    }

    /** Whether a macro has a run going (the editor shows a dot). */
    public static boolean running(Macro m) {
        for (Run r : RUNNING) if (r.macro == m) return true;
        return false;
    }

    // =====================================================================================================
    // Variables
    // =====================================================================================================

    /** The user variables and their values, for the editor (read only). */
    public static Map<String, Double> vars() {
        return Collections.unmodifiableMap(VARS);
    }

    /** Forgets every user variable (they start at 0 again). */
    public static void resetVars() {
        VARS.clear();
    }

    /** A cleaned variable name ({@code hits}, {@code combo_2}), or null when it can't be one. */
    public static String varName(String raw) {
        if (raw == null) return null;
        String n = raw.trim().replace("$", "").toLowerCase(Locale.ROOT);
        return VAR_NAME.matcher(n).matches() ? n : null;
    }

    private static void setVar(String name, double v) {
        String n = varName(name);
        if (n == null) return;
        if (!VARS.containsKey(n) && VARS.size() >= VARS_MAX) return;
        VARS.put(n, v);
    }

    /** The values an expression reads: user variables first, then the game's. */
    public static final Expr.Scope SCOPE = new Expr.Scope() {
        @Override
        public Double var(String name) {
            return VARS.get(name);
        }

        @Override
        public Double builtin(String name) {
            return Macros.builtin(name);
        }

        @Override
        public Double textFunction(String name, List<String> args) {
            if (name.equals("on") && args.size() == 1) {
                Module m = module(args.get(0));
                return m == null ? 0.0 : m.isEnabled() ? 1.0 : 0.0;
            }
            if (name.equals("setting") && args.size() == 2) {
                Setting<?> s = setting(module(args.get(0)), args.get(1));
                if (s instanceof NumberSetting n) return n.get();
                if (s instanceof BoolSetting b) return b.get() ? 1.0 : 0.0;
                return 0.0;
            }
            return null;
        }
    };

    /** The game values a macro can read by name, for the editor's help line. */
    public static final String BUILTINS = "health, hp, absorption, hunger, saturation, x, y, z, yaw, pitch, ping, tick, slot, "
            + "charge, onground, sprinting, sneaking, hurttime, armor, distance, mobdistance, players, targethealth, "
            + "targetpops, pops, crystals, totems, obsidian, gapples, fps";

    private static Double builtin(String name) {
        LocalPlayer p = mc.player;
        if (p == null) return name.equals("tick") ? (double) worldTicks : null;
        return switch (name) {
            case "health" -> (double) p.getHealth();
            case "absorption" -> (double) p.getAbsorptionAmount();
            case "hp" -> (double) (p.getHealth() + p.getAbsorptionAmount());
            case "hunger" -> (double) p.getFoodData().getFoodLevel();
            case "saturation" -> (double) p.getFoodData().getSaturationLevel();
            case "x" -> p.getX();
            case "y" -> p.getY();
            case "z" -> p.getZ();
            case "yaw" -> (double) p.getYRot();
            case "pitch" -> (double) p.getXRot();
            case "ping" -> {
                PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(p.getUUID());
                yield info == null ? 0.0 : info.getLatency();
            }
            case "tick" -> (double) worldTicks;
            case "slot" -> (double) (p.getInventory().getSelectedSlot() + 1);
            case "charge" -> (double) p.getAttackStrengthScale(0.5f);
            case "onground" -> p.onGround() ? 1.0 : 0.0;
            case "sprinting" -> p.isSprinting() ? 1.0 : 0.0;
            case "sneaking" -> p.isShiftKeyDown() ? 1.0 : 0.0;
            case "hurttime" -> (double) p.hurtTime;
            case "armor" -> (double) p.getArmorValue();
            case "distance" -> nearest(true);
            case "mobdistance" -> nearest(false);
            case "players" -> {
                int n = 0;
                for (Player o : mc.level.players()) if (o != p && o.isAlive() && !o.isSpectator() && o.distanceTo(p) <= 8) n++;
                yield (double) n;
            }
            case "targethealth" -> mc.hitResult instanceof EntityHitResult e && e.getEntity() instanceof LivingEntity le
                    ? (double) (le.getHealth() + le.getAbsorptionAmount()) : 0.0;
            case "targetpops" -> mc.hitResult instanceof EntityHitResult e && e.getEntity() instanceof Player o
                    ? (double) Pops.count(o) : 0.0;
            case "pops" -> (double) Pops.count(p);
            case "crystals" -> (double) count(Items.END_CRYSTAL);
            case "totems" -> (double) count(Items.TOTEM_OF_UNDYING);
            case "obsidian" -> (double) count(Items.OBSIDIAN);
            case "gapples" -> (double) (count(Items.GOLDEN_APPLE) + count(Items.ENCHANTED_GOLDEN_APPLE));
            case "fps" -> (double) mc.getFps();
            default -> null;
        };
    }

    /** From your eyes to the nearest player's (or mob's) hitbox, or 99 with nobody about. */
    private static double nearest(boolean players) {
        double best = 99;
        if (players) {
            for (Player o : mc.level.players()) {
                if (o == mc.player || !o.isAlive() || o.isSpectator()) continue;
                best = Math.min(best, reachTo(o));
            }
        } else {
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e instanceof Mob mob && mob.isAlive()) best = Math.min(best, reachTo(mob));
            }
        }
        return best;
    }

    private static int count(Item item) {
        int n = 0;
        var inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            var s = inv.getItem(i);
            if (s.is(item)) n += s.getCount();
        }
        return n;
    }

    private static double eval(String expr) {
        return Expr.of(expr).eval(SCOPE);
    }

    // =====================================================================================================
    // Modules (composition)
    // =====================================================================================================

    /** The module with this name (any case), or null. */
    public static Module module(String name) {
        if (name == null || name.isBlank()) return null;
        String n = name.trim();
        return Erebus.modules().byName(n);
    }

    /** The setting with this name (any case) on a module, or null. */
    public static Setting<?> setting(Module m, String name) {
        if (m == null || name == null || name.isBlank()) return null;
        String n = name.trim();
        for (Setting<?> s : m.settings()) if (s.name.equalsIgnoreCase(n) || s.id.equalsIgnoreCase(n)) return s;
        return null;
    }

    /** Called when a module turns on or off (every toggle, any source): module triggers fire on the next tick. */
    public static void moduleToggled(Module m, boolean on) {
        if (m != null) EVENTS.add(new Event(on ? Macro.Trigger.MODULE_ON : Macro.Trigger.MODULE_OFF, m.name));
    }

    /** Called as your attack on an entity goes out. */
    public static void attacked(Entity target) {
        EVENTS.add(new Event(Macro.Trigger.ATTACK, null));
    }

    /** Called when a player pops a totem. */
    public static void popped(LivingEntity e) {
        if (mc.player == null || !(e instanceof Player)) return;
        if (e == mc.player) EVENTS.add(new Event(Macro.Trigger.POP, null));
        else if (e.distanceTo(mc.player) <= 16) EVENTS.add(new Event(Macro.Trigger.ENEMY_POP, null));
    }

    private record Event(Macro.Trigger trigger, String text) {
    }

    // =====================================================================================================
    // Running
    // =====================================================================================================

    /** Called for a key press while playing (no screen open): runs every macro bound to that key. */
    public static void onKey(int key) {
        if (mc.player == null || mc.level == null || !KeybindSetting.isBindable(key)) return;
        for (Macro m : new ArrayList<>(MACROS)) {
            if (m.enabled && m.key == key && (m.trigger == null || m.trigger == Macro.Trigger.KEY)) start(m);
        }
    }

    /** Asks for a macro to run as soon as no screen is open (the dashboard's Run now button). */
    public static void request(Macro m) {
        pending = m;
    }

    public static void stop(Macro m) {
        if (pending == m) pending = null; // a requested run that hasn't started yet is stopped too
        for (Run r : new ArrayList<>(RUNNING)) if (r.macro == m) end(r);
    }

    /** Stops every run and lets go of the keys a macro may be holding. */
    public static void stopAll() {
        RUNNING.clear();
        pending = null;
        releaseAll();
    }

    private static void start(Macro m) {
        if (m == null || m.steps.isEmpty()) return;
        for (Run r : new ArrayList<>(RUNNING)) if (r.macro == m) end(r);
        RUNNING.add(new Run(m));
    }

    /** A trigger fired for a macro: start it, or start it over, or leave a run going, as the macro says. */
    private static void fire(Macro m) {
        if (!m.enabled || m.steps.isEmpty()) return;
        if (running(m) && !m.restart) return;
        start(m);
    }

    /** Ends a run and lets go of the keys it changed. */
    private static void end(Run r) {
        RUNNING.remove(r);
        for (KeyMapping k : new ArrayList<>(OWNER.keySet())) {
            if (OWNER.get(k) != r) continue;
            OWNER.remove(k);
            Boolean before = CHANGED.remove(k);
            if (before != null) InputSim.handBack(k);
            ONE_TICK.remove(k);
        }
    }

    /** Called once per tick, before the modules' pre-tick, so a module may still override a key a macro pressed. */
    public static void tick() {
        releaseOneTick();
        if (mc.player == null || mc.level == null) {
            stopAll();
            EVENTS.clear();
            player = null;
            level = null;
            return;
        }
        boolean joined = false;
        if (mc.player != player || mc.level != level) {
            // a respawn (a new player) or another world: nothing a macro was doing carries over to the new body
            joined = mc.level != level;
            player = mc.player;
            level = mc.level;
            stopAll();
            worldTicks = 0;
            lastHurtTime = mc.player.hurtTime;
            lastHealth = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        }
        worldTicks++;
        if (joined) EVENTS.add(new Event(Macro.Trigger.JOIN, null));
        pollEvents();
        dispatchEvents();
        if (pending != null && mc.gui.screen() == null) {
            Macro m = pending;
            pending = null;
            start(m);
        }
        if (RUNNING.isEmpty() || mc.gui.screen() != null || mc.player.isDeadOrDying()) return;
        for (Run r : new ArrayList<>(RUNNING)) {
            if (!RUNNING.contains(r)) continue;
            try {
                advance(r);
            } catch (RuntimeException e) {
                // a step must never take the client tick down (macros can be imported from strangers): end this run,
                // let go of the keys it pressed, and turn it off so it doesn't throw again every tick
                org.slf4j.LoggerFactory.getLogger("Erebus").warn("Macro '{}' stopped after an error", r.macro.name, e);
                r.macro.enabled = false;
                end(r);
            }
        }
    }

    /** The events no hook reports: being hurt, health crossing a line, intervals. */
    private static void pollEvents() {
        LocalPlayer p = mc.player;
        if (p.hurtTime > lastHurtTime) EVENTS.add(new Event(Macro.Trigger.HURT, null)); // a fresh hurt restarts the count up
        lastHurtTime = p.hurtTime;
        float hp = p.getHealth() + p.getAbsorptionAmount();
        for (Macro m : MACROS) {
            if (!m.enabled || m.trigger == null) continue;
            if (m.trigger == Macro.Trigger.HEALTH_BELOW && lastHealth >= m.triggerValue && hp < m.triggerValue) fire(m);
            if (m.trigger == Macro.Trigger.INTERVAL && worldTicks % Math.max(1, Math.round(m.triggerValue)) == 0) fire(m);
        }
        lastHealth = hp;
    }

    private static void dispatchEvents() {
        Event e;
        int guard = 0;
        while ((e = EVENTS.poll()) != null && guard++ < 64) {
            for (Macro m : new ArrayList<>(MACROS)) {
                if (m.trigger != e.trigger()) continue;
                if (e.trigger() == Macro.Trigger.MODULE_ON || e.trigger() == Macro.Trigger.MODULE_OFF) {
                    // a saved trigger can name a module by its old name (Pearl Crystal): resolve it like steps do
                    Module watched = module(m.triggerText == null ? "" : m.triggerText);
                    if (watched == null || !watched.name.equalsIgnoreCase(e.text())) continue;
                }
                fire(m);
            }
        }
        EVENTS.clear(); // a burst over the guard (a module flipping every tick) is dropped, not carried
    }

    /** Puts back the keys a step pressed for one tick (jump), with the state they had before the macro. */
    private static void releaseOneTick() {
        for (KeyMapping m : ONE_TICK) {
            Boolean before = CHANGED.remove(m);
            OWNER.remove(m);
            if (before != null) InputSim.handBack(m);
        }
        ONE_TICK.clear();
    }

    /** Puts back every key a macro changed, so a stopped macro never leaves sneak or jump pressed. */
    private static void releaseAll() {
        for (KeyMapping k : CHANGED.keySet()) InputSim.handBack(k);
        CHANGED.clear();
        OWNER.clear();
        ONE_TICK.clear();
    }

    /** Remembers a key's state before a macro changes it, once, and which run changed it. */
    private static void change(KeyMapping m, Run r) {
        if (!CHANGED.containsKey(m)) CHANGED.put(m, m.isDown());
        OWNER.put(m, r);
    }

    private static void hold(KeyMapping m, Run r) {
        change(m, r);
        InputSim.setKey(m, true);
        if (!ONE_TICK.contains(m)) ONE_TICK.add(m);
    }

    /**
     * Runs one step this tick: an input is one press, a wait runs out its ticks (plus a random extra), and an If or a
     * Repeat decides and its body carries on from the next tick. One step a tick is what makes a macro feel like the game
     * itself, and it means a macro without any wait can never queue more than one click a tick.
     */
    private static void advance(Run r) {
        if (r.wait > 0) {
            r.wait--;
            return;
        }
        if (r.until != null) { // Wait until: one test a tick, until it holds or the timeout runs out
            if (holds(r.until.when) || (r.untilLeft > 0 && --r.untilLeft == 0)) r.until = null;
            else return;
        }
        Frame f = r.stack.peek();
        if (f == null) {
            finish(r);
            return;
        }
        if (f.at >= f.steps.size()) {
            if (f.loop != null && again(f)) return; // the next pass starts on the next tick
            r.stack.pop();
            if (r.stack.isEmpty()) finish(r);
            return;
        }
        Step s = f.steps.get(f.at++);
        if (s == null || s.kind == null) return;
        switch (s.kind) {
            case WAIT -> r.wait = Jitter.ticks(waitTicks(s)); // plus the client-wide sub-tick jitter
            case IF -> {
                if (holds(s.when)) r.stack.push(new Frame(s.steps, null, null));
            }
            case LOOP -> {
                if (s.steps.isEmpty()) return;
                Frame body = new Frame(s.steps, s, null);
                if (s.loopWhile) {
                    if (!holds(s.when)) return;
                } else {
                    body.left = (int) Math.max(0, Math.min(LOOP_MAX, Math.round(eval(s.expr.isBlank() ? "1" : s.expr)))) - 1;
                    if (body.left < 0) return;
                }
                r.stack.push(body);
            }
            case WAIT_UNTIL -> {
                if (holds(s.when)) return;
                r.until = s;
                r.untilLeft = s.ticks; // 0 waits for as long as it takes
            }
            case SET -> setVar(s.var, eval(s.expr));
            case MODULE -> {
                Module m = module(s.module);
                if (m != null) m.setEnabled(s.action == 0 || (s.action == 2 && !m.isEnabled()));
            }
            case SETTING -> {
                Setting<?> set = setting(module(s.module), s.setting);
                if (set instanceof NumberSetting n) n.set(eval(s.expr));
                else if (set instanceof BoolSetting b) b.set(eval(s.expr) != 0);
            }
            case CALL -> call(r, s);
            case NOTIFY -> {
                // a looping message can't flood the toasts: a second one within 10 ticks waits its turn rather than
                // being lost, so two messages in a row both show
                if (r.lastNotify >= 0 && worldTicks - r.lastNotify < NOTIFY_GAP) {
                    f.at--; // the same step again next tick
                    return;
                }
                r.lastNotify = worldTicks;
                Notifications.info(owner(r).displayName(), interpolate(s.text));
            }
            case STOP -> {
                end(r);
                return;
            }
            // a module that has the hands (Crystal Aura placing, Trigger Bot clicking) keeps them: a macro is the
            // player's own input, so it waits for them a few ticks rather than spending what that module is doing,
            // and gives the click up only when the wait runs out
            case ATTACK, USE, SLOT -> {
                if (InputLock.heldByOther(HANDS) && r.lockWait < LOCK_WAIT_MAX) {
                    r.lockWait++;
                    f.at--; // the same step again next tick
                    return;
                }
                r.lockWait = 0;
                if (InputLock.heldByOther(HANDS)) return;
                if (s.kind == Step.Kind.ATTACK) InputSim.click(mc.options.keyAttack);
                else if (s.kind == Step.Kind.USE) InputSim.click(mc.options.keyUse);
                else if (mc.player != null) InputSim.selectSlot(Math.max(1, Math.min(9, s.slot)) - 1);
            }
            case JUMP -> hold(mc.options.keyJump, r);
            case SNEAK -> {
                change(mc.options.keyShift, r);
                InputSim.sneak(!mc.options.keyShift.isDown());
            }
            case RELEASE -> {
                // the keys this run changed, back as they were (another macro's held keys are its own)
                for (KeyMapping k : new ArrayList<>(OWNER.keySet())) {
                    if (OWNER.get(k) != r) continue;
                    OWNER.remove(k);
                    Boolean before = CHANGED.remove(k);
                    if (before != null) InputSim.handBack(k);
                    ONE_TICK.remove(k);
                }
            }
        }
    }

    /** Starts another pass of a Repeat's body, if it has one left. */
    private static boolean again(Frame f) {
        if (++f.passes >= LOOP_MAX) return false;
        boolean more = f.loop.loopWhile ? holds(f.loop.when) : f.left-- > 0;
        if (!more) return false;
        f.at = 0;
        return true;
    }

    /** A Run macro step: the other macro's steps, run here, unless that would call round in a circle or too deep. */
    private static void call(Run r, Step s) {
        Macro target = byName(s.module);
        if (target == null || target.steps.isEmpty()) return;
        int depth = 0;
        for (Frame f : r.stack) {
            if (f.call == null) continue;
            depth++;
            if (f.call == target) return; // already inside it: calling it again would never end
        }
        if (target == r.macro || depth >= CALL_DEPTH_MAX) return;
        r.stack.push(new Frame(target.steps, null, target));
    }

    /** A wait's ticks: its expression when it has one, otherwise its slider plus the random extra (even or Gaussian). */
    static int waitTicks(Step s) {
        if (s.expr != null && !s.expr.isBlank()) return (int) Math.max(0, Math.min(1200, Math.round(eval(s.expr))));
        int base = Math.max(0, Math.min(40, s.ticks));
        int extra = Math.max(0, Math.min(40, s.extra));
        if (extra == 0) return base;
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        if (s.gaussian) {
            // a Gaussian around the slider with sd = extra / 2: most waits near it, a few longer or shorter
            double v = base + rnd.nextGaussian() * extra / 2.0;
            return (int) Math.max(0, Math.min(base + extra * 2L, Math.round(v)));
        }
        return base + rnd.nextInt(extra + 1);
    }

    /** {@code {name}} in a message replaced by that variable's (or game value's) number. */
    public static String interpolate(String text) {
        if (text == null) return "";
        Matcher m = PLACEHOLDER.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String n = m.group(1).toLowerCase(Locale.ROOT);
            Double v = VARS.get(n);
            if (v == null) v = builtin(n);
            m.appendReplacement(out, Matcher.quoteReplacement(v == null ? "?" : Expr.format(v)));
        }
        m.appendTail(out);
        String s = out.toString();
        return s.length() > 120 ? s.substring(0, 120) : s;
    }

    private static void finish(Run r) {
        end(r);
        Macro m = r.macro;
        if (m.repeat && m.enabled && (m.trigger == null || m.trigger == Macro.Trigger.KEY) && m.key >= 0
                && InputConstants.isKeyDown(m.key)) {
            // again from the top, the next tick (never twice on one tick, so a step list without a wait is bounded too)
            RUNNING.add(new Run(m));
        }
    }

    /** The macro whose steps run now: a macro called by a Run macro step, or the run's own. */
    private static Macro owner(Run r) {
        for (Frame f : r.stack) if (f.call != null) return f.call; // the stack is innermost first
        return r.macro;
    }

    private static final int NOTIFY_GAP = 10;

    private static final class Run {
        final Macro macro;
        final Deque<Frame> stack = new ArrayDeque<>();
        int wait;
        int lockWait;
        Step until;
        int untilLeft;
        long lastNotify = -1;

        Run(Macro macro) {
            this.macro = macro;
            stack.push(new Frame(macro.steps, null, null));
        }
    }

    private static final class Frame {
        final List<Step> steps;
        /** The Repeat this frame is the body of, or null. */
        final Step loop;
        /** The macro a Run macro step called into, or null. */
        final Macro call;
        int at;
        /** Passes left after this one (a counted Repeat). */
        int left;
        int passes;

        Frame(List<Step> steps, Step loop, Macro call) {
            this.steps = steps == null ? List.of() : steps;
            this.loop = loop;
            this.call = call;
        }
    }

    // =====================================================================================================
    // Conditions
    // =====================================================================================================

    /** Whether conditions hold right now. */
    public static boolean holds(Condition c) {
        if (c == null || c.kind == null) return true;
        switch (c.kind) {
            case AND -> {
                if (c.children != null) for (Condition child : c.children) if (!holds(child)) return false;
                return true;
            }
            case OR -> {
                if (c.children != null) for (Condition child : c.children) if (holds(child)) return true;
                return false;
            }
            case PLAYER_UNDER_CROSSHAIR -> {
                HitResult hit = Crosshair.current();
                return hit instanceof EntityHitResult e && e.getEntity() instanceof Player p && p != mc.player
                        && p.isAlive() && !p.isDeadOrDying() && !p.isSpectator();
            }
            case PLAYER_IN_REACH -> {
                double r = c.snapped();
                for (Player p : mc.level.players()) {
                    if (p == mc.player || !p.isAlive() || p.isDeadOrDying() || p.isSpectator()) continue;
                    if (reachTo(p) <= r) return true;
                }
                return false;
            }
            case MOB_IN_REACH -> {
                double r = c.snapped();
                for (Entity e : mc.level.entitiesForRendering()) {
                    if (!(e instanceof Mob mob) || !mob.isAlive() || mob.isDeadOrDying()) continue;
                    if (reachTo(mob) <= r) return true;
                }
                return false;
            }
            case HEALTH_BELOW -> {
                return mc.player.getHealth() + mc.player.getAbsorptionAmount() < c.snapped();
            }
            case RANDOM -> {
                return ThreadLocalRandom.current().nextDouble() * 100 < c.snapped();
            }
            case COMPARE -> {
                double a = eval(c.left), b = eval(c.right);
                return switch (c.op == null ? ">" : c.op) {
                    case "<" -> a < b;
                    case "<=" -> a <= b;
                    case ">=" -> a >= b;
                    case "=" -> Math.abs(a - b) < 1e-9;
                    case "!=" -> Math.abs(a - b) >= 1e-9;
                    default -> a > b;
                };
            }
            case MODULE_ON -> {
                Module m = module(c.module);
                return m != null && m.isEnabled();
            }
        }
        return false;
    }

    /** From your eyes to the nearest point of their hitbox: how the game measures reach. */
    private static double reachTo(LivingEntity le) {
        return Math.sqrt(le.getBoundingBox().distanceToSqr(mc.player.getEyePosition()));
    }

    // =====================================================================================================
    // Saving
    // =====================================================================================================

    /** macros.json: every macro, its key, its flags and its steps. */
    public static JsonObject save() {
        JsonObject o = new JsonObject();
        o.addProperty("version", VERSION);
        JsonArray arr = new JsonArray();
        for (Macro m : MACROS) arr.add(GSON.toJsonTree(m));
        o.add("macros", arr);
        return o;
    }

    /** Reads macros.json, dropping what a hand-edited file could make unbounded or impossible. */
    public static void load(JsonObject o) {
        releaseAll(); // a load can happen mid-run (terminal `config load`): put back the keys a macro was holding
        MACROS.clear();
        RUNNING.clear();
        pending = null;
        if (o == null || !o.has("macros") || !o.get("macros").isJsonArray()) return;
        int version = jsonVersion(o);
        for (JsonElement e : o.getAsJsonArray("macros")) {
            if (MACROS.size() >= Macro.COUNT_MAX) break;
            Macro m = parse(e);
            if (m == null) continue;
            if (version < SDL_KEY_VERSION) m.key = KeybindSetting.fromGlfw(m.key);
            m.name = uniqueName(m.name, "", null); // a hand-edited file can't give two macros one name
            MACROS.add(m);
        }
    }

    /** The version written in a macros file or export, or 0 for one from before any was written. */
    private static int jsonVersion(JsonObject o) {
        return o.has("version") && o.get("version").isJsonPrimitive() && o.get("version").getAsJsonPrimitive().isNumber()
                ? o.get("version").getAsInt() : 0;
    }

    /** One macro from JSON, cleaned up, or null when it isn't one. */
    private static Macro parse(JsonElement e) {
        try {
            Macro m = GSON.fromJson(e, Macro.class);
            if (m == null) return null;
            sanitize(m);
            return m;
        } catch (RuntimeException ignored) {
            return null; // a broken entry is skipped rather than losing the rest
        }
    }

    // =====================================================================================================
    // Import and export
    // =====================================================================================================

    /** One macro as a single line of text, to paste anywhere (Import reads it back). */
    public static String exportText(Macro m) {
        JsonObject o = new JsonObject();
        o.addProperty("erebus", "macro");
        o.addProperty("version", VERSION);
        o.add("macro", COMPACT.toJsonTree(m));
        return COMPACT.toJson(o);
    }

    /** Every macro as one line of text. */
    public static String exportAllText() {
        JsonObject o = new JsonObject();
        o.addProperty("erebus", "macros");
        o.addProperty("version", VERSION);
        JsonArray arr = new JsonArray();
        for (Macro m : MACROS) arr.add(COMPACT.toJsonTree(m));
        o.add("macros", arr);
        return COMPACT.toJson(o);
    }

    /** The result of an import: how many came in, and why the rest didn't. */
    public record ImportResult(List<Macro> added, String problem) {
    }

    /**
     * Adds the macros in an exported text (one macro, a bundle, or a macros.json). Each comes in turned off, under a name
     * no other macro has, so an imported key can't fire before you've looked at it.
     */
    public static ImportResult importText(String text) {
        List<Macro> added = new ArrayList<>();
        if (text == null || text.isBlank()) return new ImportResult(added, "nothing to import");
        if (text.length() > 262_144) return new ImportResult(added, "that text is too long to be a macro export");
        JsonElement root;
        try {
            root = JsonParser.parseString(text.trim());
        } catch (RuntimeException e) {
            return new ImportResult(added, "that is not a macro export");
        }
        List<JsonElement> found = new ArrayList<>();
        if (root.isJsonObject()) {
            JsonObject o = root.getAsJsonObject();
            if (o.has("macro")) found.add(o.get("macro"));
            else if (o.has("macros") && o.get("macros").isJsonArray()) o.getAsJsonArray("macros").forEach(found::add);
            else if (o.has("steps")) found.add(o); // a bare macro
        } else if (root.isJsonArray()) {
            root.getAsJsonArray().forEach(found::add);
        }
        if (found.isEmpty()) return new ImportResult(added, "that is not a macro export");
        int version = root.isJsonObject() ? jsonVersion(root.getAsJsonObject()) : 0;
        int skipped = 0;
        for (JsonElement e : found) {
            if (MACROS.size() >= Macro.COUNT_MAX) {
                skipped++;
                continue;
            }
            Macro m = parse(e);
            if (m == null) {
                skipped++;
                continue;
            }
            if (version < SDL_KEY_VERSION) m.key = KeybindSetting.fromGlfw(m.key);
            m.name = uniqueName(m.name, "", null);
            m.enabled = false;
            MACROS.add(m);
            added.add(m);
        }
        String problem = skipped == 0 ? null : skipped + (skipped == 1 ? " wasn't" : " weren't")
                + (MACROS.size() >= Macro.COUNT_MAX ? " added (the editor holds " + Macro.COUNT_MAX + ")" : " readable");
        return new ImportResult(added, problem);
    }

    /** config/erebus/macros/: where Export to file writes and Import from folder reads. */
    public static Path folder() {
        return FabricLoader.getInstance().getConfigDir().resolve("erebus").resolve("macros");
    }

    /** Writes one macro to its own file in {@link #folder()}; returns the file name. */
    public static String exportFile(Macro m) throws IOException {
        Path dir = folder();
        Files.createDirectories(dir);
        String safe = m.displayName().replaceAll("[^A-Za-z0-9 _-]", "").trim().replace(' ', '_');
        if (safe.isEmpty()) safe = "macro";
        Path p = dir.resolve(safe + ".json");
        JsonObject o = new JsonObject();
        o.addProperty("erebus", "macro");
        o.addProperty("version", VERSION);
        o.add("macro", GSON.toJsonTree(m));
        Files.writeString(p, GSON.toJson(o), StandardCharsets.UTF_8);
        return p.getFileName().toString();
    }

    /** Imports every .json file in {@link #folder()} (at most 64 files, 256 KB each). */
    public static ImportResult importFolder() {
        Path dir = folder();
        List<Macro> added = new ArrayList<>();
        if (!Files.isDirectory(dir)) return new ImportResult(added, "no files in config/erebus/macros");
        String problem = null;
        try (var files = Files.list(dir)) {
            List<Path> list = files.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().limit(64).toList();
            if (list.isEmpty()) return new ImportResult(added, "no files in config/erebus/macros");
            int bad = 0;
            for (Path p : list) {
                if (Files.size(p) > 256 * 1024) {
                    bad++;
                    continue;
                }
                ImportResult r = importText(Files.readString(p, StandardCharsets.UTF_8));
                added.addAll(r.added());
                if (r.added().isEmpty()) bad++;
            }
            if (bad > 0) problem = bad + (bad == 1 ? " file" : " files") + " had nothing to import";
        } catch (IOException e) {
            problem = "couldn't read config/erebus/macros";
        }
        return new ImportResult(added, problem);
    }

    // =====================================================================================================
    // Cleaning up what a file holds
    // =====================================================================================================

    private static void sanitize(Macro m) {
        if (m.steps == null) m.steps = new ArrayList<>();
        if (m.name == null) m.name = "Macro";
        m.name = text(m.name.trim(), Macro.NAME_MAX); // control characters would break the list rows and toasts
        if (m.name.isEmpty()) m.name = "Macro";
        if (!KeybindSetting.isBindable(m.key)) m.key = KeybindSetting.NONE;
        if (m.trigger == null) m.trigger = Macro.Trigger.KEY;
        m.triggerText = text(m.triggerText, 32);
        double tv = Double.isFinite(m.triggerValue) ? m.triggerValue : 20;
        m.triggerValue = m.trigger == Macro.Trigger.HEALTH_BELOW ? Math.max(1, Math.min(40, tv)) : Math.max(1, Math.min(200, Math.round(tv)));
        sanitize(m.steps, 0);
        cap(m.steps, new int[]{Macro.STEPS_MAX});
    }

    private static String text(String s, int max) {
        if (s == null) return "";
        s = s.replaceAll("\\p{Cntrl}", "");
        return s.length() > max ? s.substring(0, max) : s;
    }

    /** Drops null steps and unexpected kinds, clamps what's out of range and bounds the nesting. */
    private static void sanitize(List<Step> list, int depth) {
        if (list == null) return;
        for (int i = 0; i < list.size(); i++) {
            Step s = list.get(i);
            if (s == null || s.kind == null) {
                list.remove(i--);
                continue;
            }
            s.slot = Math.max(1, Math.min(9, s.slot));
            s.ticks = Math.max(0, Math.min(s.kind == Step.Kind.WAIT_UNTIL ? 400 : 40, s.ticks));
            s.extra = Math.max(0, Math.min(40, s.extra));
            s.action = Math.max(0, Math.min(2, s.action));
            s.expr = text(s.expr, Expr.MAX_LENGTH);
            s.module = text(s.module, 32);
            s.setting = text(s.setting, 32);
            s.text = text(s.text, 120);
            String v = varName(s.var);
            s.var = v == null ? "x" : v;
            if (s.hasBody()) {
                if (s.steps == null) s.steps = new ArrayList<>();
                if (depth >= Macro.DEPTH_MAX) s.steps.clear();
                else sanitize(s.steps, depth + 1);
            } else if (s.steps != null) {
                s.steps.clear();
            } else {
                s.steps = new ArrayList<>();
            }
            if (s.when == null) s.when = new Condition(Condition.Kind.AND);
            sanitize(s.when, 0);
            if (s.when.kind != Condition.Kind.AND && s.when.kind != Condition.Kind.OR) {
                s.when = new Condition(Condition.Kind.AND); // a step's conditions are always a group: a leaf is a broken file
            }
        }
    }

    private static void sanitize(Condition c, int depth) {
        if (c == null) return;
        if (c.children == null) c.children = new ArrayList<>();
        if (c.kind == null) c.kind = Condition.Kind.PLAYER_IN_REACH;
        c.left = text(c.left, Expr.MAX_LENGTH);
        c.right = text(c.right, Expr.MAX_LENGTH);
        c.module = text(c.module, 32);
        if (c.op == null || !List.of(Condition.OPS).contains(c.op)) c.op = ">";
        if (c.group() && depth >= Macro.DEPTH_MAX) {
            c.kind = Condition.Kind.PLAYER_IN_REACH;
            c.value = c.kind.standard;
            c.children.clear();
            return;
        }
        if (!c.group()) {
            if (c.usesValue()) c.value = c.snapped();
            c.children.clear();
            return;
        }
        while (c.children.size() > 8) c.children.remove(c.children.size() - 1);
        for (Condition child : c.children) sanitize(child, depth + 1);
    }

    /** Truncates the tree so its total never exceeds the budget (a nested body it drops can't come back). */
    private static void cap(List<Step> list, int[] left) {
        for (int i = 0; i < list.size(); i++) {
            if (left[0] <= 0) {
                while (list.size() > i) list.remove(list.size() - 1);
                return;
            }
            left[0]--;
            Step s = list.get(i);
            if (s.hasBody()) cap(s.steps, left);
        }
    }

    /** Names of every macro but {@code self}, for the Run macro picker. */
    public static List<String> namesExcept(Macro self) {
        List<String> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Macro m : MACROS) if (m != self && seen.add(m.name)) out.add(m.name);
        return out;
    }
}
