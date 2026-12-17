package dev.erebus.client.macro;

import java.util.ArrayList;
import java.util.List;

/**
 * One macro: a key, and the steps it runs in order. A macro only presses the keys and clicks a player would (see
 * dev.erebus.client.input), so the game handles its own crosshair, hands and packets: nothing here builds an
 * interaction or a packet itself.
 */
public final class Macro {
    /** Longest name kept (the lists it is shown in are narrow). */
    public static final int NAME_MAX = 24;
    /** Most steps one macro may hold (nested If bodies included), so a hand-edited file can't make a tick unbounded work. */
    public static final int STEPS_MAX = 64;
    /** Deepest an If may nest inside other Ifs. */
    public static final int DEPTH_MAX = 3;
    /** Most macros the editor keeps. */
    public static final int COUNT_MAX = 32;

    public String name = "Macro";
    /** The GLFW key that runs this macro, or {@link dev.erebus.client.setting.KeybindSetting#NONE}. */
    public int key = dev.erebus.client.setting.KeybindSetting.NONE;
    /** Whether its key runs it at all (the editor's on/off dot). */
    public boolean enabled = true;
    /** Whether it runs again after its last step while its key is still held. */
    public boolean repeat = false;
    /** What it does, in order. */
    public List<Step> steps = new ArrayList<>();
    /** What starts it: its key, or something that happens in the game. */
    public Trigger trigger = Trigger.KEY;
    /** The module a module trigger watches. */
    public String triggerText = "";
    /** The interval (ticks) or health a trigger uses. */
    public double triggerValue = 20;
    /** When its trigger fires again while it runs: start over (true) or let the run finish (false). */
    public boolean restart = false;

    /** What starts a macro. */
    public enum Trigger {
        KEY("Its key", "Press its key."),
        ATTACK("You hit something", "Runs when you hit an entity (any attack the game sends)."),
        HURT("You take damage", "Runs each time you're hurt."),
        POP("You pop a totem", "Runs when your totem pops."),
        ENEMY_POP("Someone else pops", "Runs when another player near you pops a totem."),
        JOIN("You join a world", "Runs when you join a server or world, or change dimension."),
        MODULE_ON("A module turns on", "Runs when the named module turns on."),
        MODULE_OFF("A module turns off", "Runs when the named module turns off."),
        INTERVAL("Every few ticks", "Runs every so many ticks while you're in a world."),
        HEALTH_BELOW("Health drops below", "Runs when your health drops below the value (once per drop).");

        public final String label;
        public final String hint;

        Trigger(String label, String hint) {
            this.label = label;
            this.hint = hint;
        }
    }

    public Macro() {
    }

    public Macro(String name) {
        this.name = name;
    }

    /** A copy of another macro under a new name: its own key, flags, steps and conditions. */
    public Macro(Macro other, String name) {
        this.name = name;
        if (other == null) return;
        this.key = other.key;
        this.enabled = other.enabled;
        this.repeat = other.repeat;
        this.trigger = other.trigger;
        this.triggerText = other.triggerText;
        this.triggerValue = other.triggerValue;
        this.restart = other.restart;
        if (other.steps != null) for (Step s : other.steps) if (s != null) steps.add(s.copy());
    }

    /** The name trimmed to {@link #NAME_MAX}, or "Macro" when it's blank. */
    /**
     * What starts it, in a few words for lists ("every 20 ticks", "when Fullbright turns on"), or null for a key
     * trigger with no key set; a key trigger is its key's name, which the caller formats.
     */
    public String triggerSummary() {
        Trigger t = trigger == null ? Trigger.KEY : trigger;
        String mod = triggerText == null || triggerText.isBlank() ? "a module" : triggerText;
        return switch (t) {
            case KEY -> null;
            case ATTACK -> "on hit";
            case HURT -> "when hurt";
            case POP -> "on your pop";
            case ENEMY_POP -> "on enemy pop";
            case JOIN -> "on join";
            case MODULE_ON -> "when " + mod + " turns on";
            case MODULE_OFF -> "when " + mod + " turns off";
            case INTERVAL -> "every " + Math.max(1, Math.round(triggerValue)) + " ticks";
            case HEALTH_BELOW -> "health below " + Math.round(triggerValue);
        };
    }

    public String displayName() {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) return "Macro";
        return n.length() > NAME_MAX ? n.substring(0, NAME_MAX) : n;
    }

    /** Every step, nested If bodies included. */
    public int count() {
        return count(steps);
    }

    private static int count(List<Step> list) {
        int n = 0;
        if (list == null) return 0;
        for (Step s : list) {
            n++;
            if (s != null && s.hasBody()) n += count(s.steps);
        }
        return n;
    }

    /** "1 step", "4 steps". */
    public String stepCount() {
        int n = count();
        return n + (n == 1 ? " step" : " steps");
    }
}
