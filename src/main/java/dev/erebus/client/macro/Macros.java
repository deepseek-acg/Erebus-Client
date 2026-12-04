package dev.erebus.client.macro;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The player's own macros (see {@link Macro}): a key runs a list of steps, which only press the keys and clicks a player
 * would (see {@link InputSim}), so the game does the rest with its own crosshair, hands and packets.
 *
 * <p>A step list runs one step at a time: an input presses its key, a wait runs out its ticks (plus a random extra),
 * and an if runs its own list when its conditions hold. Macros pause while a screen is open (their keys would type into
 * it), stop when the world changes, and repeat after their last step only while their key is still held and Repeat is on.
 * The dashboard's Run now button closes the menu and asks for a macro to start once no screen is open.
 */
public final class Macros {
    private static final Minecraft mc = Minecraft.getInstance();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final List<Macro> MACROS = new ArrayList<>();
    private static final List<Run> RUNNING = new ArrayList<>();
    /** Keys a macro changed, with what they were before, put back when its runs stop (sneak, jump). */
    private static final Map<KeyMapping, Boolean> CHANGED = new LinkedHashMap<>();
    /** Keys a step pressed for one tick (jump), put back on the next tick. */
    private static final List<KeyMapping> ONE_TICK = new ArrayList<>();
    /** Macros as the player's own input: they step aside while a module holds the hands (InputLock). */
    private static final Object HANDS = new Object();
    /** A macro the dashboard asked to run, started on the next tick once no screen is open. */
    private static Macro pending;
    /** The world and the player the runs belong to, so a respawn or another world doesn't carry them over. */
    private static ClientLevel level;
    private static LocalPlayer player;

    private Macros() {
    }

    public static List<Macro> all() {
        return Collections.unmodifiableList(MACROS);
    }

    public static Macro byName(String name) {
        if (name == null) return null;
        for (Macro m : MACROS) if (m.name.equals(name)) return m;
        return null;
    }

    /**
     * A new macro, saved with the next config write, or null when there are already {@link Macro#COUNT_MAX}: the cap
     * lives here so no page can make one a save would truncate away.
     */
    public static Macro create() {
        if (MACROS.size() >= Macro.COUNT_MAX) return null;
        String name = "Macro " + (MACROS.size() + 1);
        Macro existing = byName(name);
        int n = MACROS.size() + 1;
        while (existing != null) {
            name = "Macro " + (++n);
            existing = byName(name);
        }
        Macro m = new Macro(name);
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
        for (Macro m : MACROS) if (m != except && m.name.equals(name)) return true;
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

    // =====================================================================================================
    // Running
    // =====================================================================================================

    /** Called for a key press while playing (no screen open): runs every macro bound to that key. */
    public static void onKey(int key) {
        if (mc.player == null || mc.level == null || key == dev.erebus.client.setting.KeybindSetting.NONE) return;
        for (Macro m : new ArrayList<>(MACROS)) if (m.enabled && m.key == key) start(m);
    }

    /** Asks for a macro to run as soon as no screen is open (the dashboard's Run now button). */
    public static void request(Macro m) {
        pending = m;
    }

    public static void stop(Macro m) {
        boolean stopped = false;
        for (Run r : new ArrayList<>(RUNNING)) {
            if (r.macro == m) {
                RUNNING.remove(r);
                stopped = true;
            }
        }
        if (stopped && RUNNING.isEmpty()) releaseAll(); // nothing else wants the keys it changed
    }

    /** Stops every run and lets go of the keys a macro may be holding. */
    public static void stopAll() {
        RUNNING.clear();
        pending = null;
        releaseAll();
    }

    private static void start(Macro m) {
        if (m == null || m.steps.isEmpty()) return;
        RUNNING.removeIf(r -> r.macro == m);
        RUNNING.add(new Run(m));
    }

    /** Called once per tick, after the modules have had their pre-tick (clicks queued here land this tick). */
    public static void tick() {
        releaseOneTick();
        if (mc.player == null || mc.level == null) {
            stopAll();
            player = null;
            level = null;
            return;
        }
        if (mc.player != player || mc.level != level) {
            // a respawn (a new player) or another world: nothing a macro was doing carries over to the new body
            player = mc.player;
            level = mc.level;
            stopAll();
        }
        if (pending != null && mc.screen == null) {
            Macro m = pending;
            pending = null;
            start(m);
        }
        if (RUNNING.isEmpty() || mc.screen != null || mc.player.isDeadOrDying()) return;
        for (Run r : new ArrayList<>(RUNNING)) if (RUNNING.contains(r)) advance(r);
    }

    /** Puts back the keys a step pressed for one tick (jump), with the state they had before the macro. */
    private static void releaseOneTick() {
        for (KeyMapping m : ONE_TICK) {
            Boolean before = CHANGED.remove(m);
            if (before != null) m.setDown(before);
        }
        ONE_TICK.clear();
    }

    /** Puts back every key a macro changed, so a stopped macro never leaves sneak or jump pressed. */
    private static void releaseAll() {
        for (Map.Entry<KeyMapping, Boolean> e : CHANGED.entrySet()) e.getKey().setDown(e.getValue());
        CHANGED.clear();
        ONE_TICK.clear();
    }

    /** Remembers a key's state before a macro changes it, once. */
    private static void change(KeyMapping m) {
        if (!CHANGED.containsKey(m)) CHANGED.put(m, m.isDown());
    }

    private static void hold(KeyMapping m) {
        change(m);
        m.setDown(true);
        if (!ONE_TICK.contains(m)) ONE_TICK.add(m);
    }

    /**
     * Runs one step this tick: an input is one press, a wait runs out its ticks (plus a random extra), and an if
     * decides and its body carries on from the next tick. One step a tick is what makes a macro feel like the game
     * itself, and it means a macro without any wait can never queue more than one click a tick.
     */
    private static void advance(Run r) {
        if (r.wait > 0) {
            r.wait--;
            return;
        }
        Frame f = r.stack.peek();
        if (f == null) {
            finish(r);
            return;
        }
        if (f.at >= f.steps.size()) {
            r.stack.pop();
            if (r.stack.isEmpty()) finish(r);
            return;
        }
        Step s = f.steps.get(f.at++);
        if (s == null || s.kind == null) return;
        switch (s.kind) {
            case WAIT -> {
                int extra = s.extra > 0 ? ThreadLocalRandom.current().nextInt(Math.min(40, s.extra) + 1) : 0;
                r.wait = Math.max(0, Math.min(40, s.ticks)) + extra;
            }
            case IF -> {
                if (holds(s.when)) r.stack.push(new Frame(s.steps));
            }
            // a module that has the hands (Crystal Aura placing, Trigger Bot clicking) keeps the click: a macro
            // is the player's own input, so it steps aside rather than spending what that module is doing
            case ATTACK -> {
                if (!InputLock.heldByOther(HANDS)) InputSim.click(mc.options.keyAttack);
            }
            case USE -> {
                if (!InputLock.heldByOther(HANDS)) InputSim.click(mc.options.keyUse);
            }
            case JUMP -> hold(mc.options.keyJump);
            case SNEAK -> {
                change(mc.options.keyShift);
                mc.options.keyShift.setDown(!mc.options.keyShift.isDown());
            }
            case RELEASE -> releaseAll();
            case SLOT -> {
                if (mc.player != null && !InputLock.heldByOther(HANDS)) {
                    InputSim.selectSlot(Math.max(1, Math.min(9, s.slot)) - 1);
                }
            }
        }
    }

    private static void finish(Run r) {
        RUNNING.remove(r);
        Macro m = r.macro;
        if (m.repeat && m.enabled && m.key >= 0 && InputConstants.isKeyDown(mc.getWindow(), m.key)) {
            // again from the top, the next tick (never twice on one tick, so a step list without a wait is bounded too)
            r.stack.clear();
            r.stack.push(new Frame(m.steps));
            r.wait = 0;
            RUNNING.add(r);
        }
    }

    private static final class Run {
        final Macro macro;
        final Deque<Frame> stack = new ArrayDeque<>();
        int wait;

        Run(Macro macro) {
            this.macro = macro;
            stack.push(new Frame(macro.steps));
        }
    }

    private static final class Frame {
        final List<Step> steps;
        int at;

        Frame(List<Step> steps) {
            this.steps = steps == null ? List.of() : steps;
        }
    }

    // =====================================================================================================
    // Conditions
    // =====================================================================================================

    /** Whether an If's conditions hold right now. */
    private static boolean holds(Condition c) {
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
        o.addProperty("version", 1);
        JsonArray arr = new JsonArray();
        for (Macro m : MACROS) arr.add(GSON.toJsonTree(m));
        o.add("macros", arr);
        return o;
    }

    /** Reads macros.json, dropping what a hand-edited file could make unbounded or impossible. */
    public static void load(JsonObject o) {
        MACROS.clear();
        RUNNING.clear();
        CHANGED.clear();
        ONE_TICK.clear();
        pending = null;
        if (o == null || !o.has("macros") || !o.get("macros").isJsonArray()) return;
        for (JsonElement e : o.getAsJsonArray("macros")) {
            if (MACROS.size() >= Macro.COUNT_MAX) break;
            try {
                Macro m = GSON.fromJson(e, Macro.class);
                if (m == null) continue;
                sanitize(m);
                m.name = uniqueName(m.name, "", null); // a hand-edited file can't give two macros one name
                MACROS.add(m);
            } catch (RuntimeException ignored) {
                // a broken entry is skipped rather than losing the rest
            }
        }
    }

    private static void sanitize(Macro m) {
        if (m.steps == null) m.steps = new ArrayList<>();
        if (m.name == null) m.name = "Macro";
        m.name = m.name.trim();
        if (m.name.length() > Macro.NAME_MAX) m.name = m.name.substring(0, Macro.NAME_MAX);
        if (m.name.isEmpty()) m.name = "Macro";
        if (m.key < dev.erebus.client.setting.KeybindSetting.NONE) m.key = dev.erebus.client.setting.KeybindSetting.NONE;
        sanitize(m.steps, 0);
        cap(m.steps, new int[]{Macro.STEPS_MAX});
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
            s.ticks = Math.max(0, Math.min(40, s.ticks));
            s.extra = Math.max(0, Math.min(40, s.extra));
            if (s.kind == Step.Kind.IF) {
                if (s.steps == null) s.steps = new ArrayList<>();
                if (depth >= Macro.DEPTH_MAX) s.steps.clear();
                else sanitize(s.steps, depth + 1);
                if (s.when == null) s.when = new Condition(Condition.Kind.AND);
                sanitize(s.when, 0);
                if (s.when.kind != Condition.Kind.AND && s.when.kind != Condition.Kind.OR) {
                    s.when = new Condition(Condition.Kind.AND); // an If is always a group: a leaf is a broken file
                }
            } else if (s.steps != null) {
                s.steps.clear();
            }
        }
    }

    private static void sanitize(Condition c, int depth) {
        if (c == null) return;
        if (c.children == null) c.children = new ArrayList<>();
        if (c.kind == null) c.kind = Condition.Kind.PLAYER_IN_REACH;
        if (c.group() && depth >= Macro.DEPTH_MAX) {
            c.kind = Condition.Kind.PLAYER_IN_REACH;
            c.value = c.kind.standard;
            c.children.clear();
            return;
        }
        if (c.usesValue()) {
            c.value = c.snapped();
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
            if (s.kind == Step.Kind.IF) cap(s.steps, left);
        }
    }
}
