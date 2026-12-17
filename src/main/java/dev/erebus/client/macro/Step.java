package dev.erebus.client.macro;

import java.util.ArrayList;
import java.util.List;

/**
 * One step of a macro: an input to press (attack, use, jump, sneak, release or a hotbar slot), a wait, or an If that
 * runs its own steps when its conditions hold. A macro runs its steps one at a time; every input is a real key press the
 * game handles, exactly as if it came from the keyboard.
 */
public final class Step {
    public enum Kind {
        ATTACK("Attack", "Presses attack once, like a normal left-click."),
        USE("Use item", "Clicks use once, like a normal right-click."),
        JUMP("Jump", "Presses jump for one tick."),
        SNEAK("Sneak", "Toggles crouch. Release lets go at the end."),
        RELEASE("Release", "Lets go of sneak and jump held by the macro."),
        SLOT("Hotbar slot", "Selects a hotbar slot with its number key."),
        WAIT("Wait", "Pauses for a few ticks, with an optional random extra."),
        IF("If", "Runs its steps when the conditions are true."),
        LOOP("Repeat", "Runs its steps a set number of times or while the conditions are true."),
        WAIT_UNTIL("Wait until", "Waits for the conditions, with an optional timeout."),
        SET("Set variable", "Stores a number or expression in a variable."),
        MODULE("Module", "Turns a module on, off, or toggles it."),
        SETTING("Module setting", "Sets a module's number or on/off setting."),
        CALL("Run macro", "Runs another macro's steps here, then continues."),
        NOTIFY("Show message", "Shows a notification. {name} inserts a variable's value."),
        STOP("Stop", "Ends the macro.");

        /** Shown in the step list and its picker. */
        public final String label;
        /** One line under the kind, in the editor. */
        public final String hint;

        Kind(String label, String hint) {
            this.label = label;
            this.hint = hint;
        }
    }

    /** In picker order. */
    public static final Kind[] KINDS = Kind.values();

    public Kind kind = Kind.ATTACK;
    /** The hotbar slot (1-9) for {@link Kind#SLOT}. */
    public int slot = 1;
    /** Ticks to wait for {@link Kind#WAIT}. */
    public int ticks = 2;
    /** Up to this many random extra ticks are added to the wait (0 = exact). */
    public int extra = 0;
    /** Whether the random extra of a wait scatters like a Gaussian (sd = extra / 2) instead of evenly. */
    public boolean gaussian = false;
    /** What must hold for {@link Kind#IF}, a while-{@link Kind#LOOP} and {@link Kind#WAIT_UNTIL}: always an AND/OR group. */
    public Condition when = new Condition(Condition.Kind.AND);
    /** The steps run by {@link Kind#IF} and {@link Kind#LOOP}. */
    public List<Step> steps = new ArrayList<>();
    /** The variable {@link Kind#SET} writes. */
    public String var = "x";
    /**
     * An expression (see {@link Expr}): the value {@link Kind#SET} and {@link Kind#SETTING} write, the count of a
     * {@link Kind#LOOP}, and for a {@link Kind#WAIT} the ticks (when not blank, instead of the slider).
     */
    public String expr = "";
    /** The module of {@link Kind#MODULE} and {@link Kind#SETTING}, or the macro {@link Kind#CALL} runs. */
    public String module = "";
    /** The setting {@link Kind#SETTING} changes. */
    public String setting = "";
    /** {@link Kind#MODULE}: 0 turns it on, 1 off, 2 the other way round. */
    public int action = 2;
    /** {@link Kind#LOOP}: repeat while {@link #when} holds instead of a count. */
    public boolean loopWhile = false;
    /** {@link Kind#NOTIFY}'s text. */
    public String text = "";

    /** Whether this step runs its own steps (an If, a Repeat). */
    public boolean hasBody() {
        return kind == Kind.IF || kind == Kind.LOOP;
    }

    /** Whether this step tests conditions (an If, a while-Repeat, a Wait until). */
    public boolean hasConditions() {
        return kind == Kind.IF || kind == Kind.WAIT_UNTIL || (kind == Kind.LOOP && loopWhile);
    }

    /** A short trailing summary for the step lists, or null. */
    public String summary() {
        return switch (kind) {
            case SLOT -> "slot " + slot;
            case WAIT -> expr != null && !expr.isBlank() ? clip(expr) + "t"
                    : ticks + (extra > 0 ? (gaussian ? "±" : "+0–") + extra : "") + "t";
            case IF, WAIT_UNTIL -> (when == null || when.kind == Condition.Kind.AND ? "all " : "any ")
                    + (when == null || when.children == null ? 0 : when.children.size());
            case LOOP -> loopWhile ? "while" : "×" + clip(expr == null || expr.isBlank() ? "1" : expr);
            case SET -> clip(var + " = " + (expr == null || expr.isBlank() ? "0" : expr));
            case MODULE -> (action == 0 ? "on " : action == 1 ? "off " : "flip ") + clip(module);
            case SETTING -> clip(setting + " = " + expr);
            case CALL -> clip(module);
            case NOTIFY -> clip(text);
            default -> null;
        };
    }

    private static String clip(String s) {
        if (s == null) return "";
        return s.length() > 14 ? s.substring(0, 13) + "…" : s;
    }

    /** A copy of this step, its conditions and its body, so editing one never changes the other. */
    public Step copy() {
        Step s = new Step();
        s.kind = kind;
        s.slot = slot;
        s.ticks = ticks;
        s.extra = extra;
        s.gaussian = gaussian;
        s.var = var;
        s.expr = expr;
        s.module = module;
        s.setting = setting;
        s.action = action;
        s.loopWhile = loopWhile;
        s.text = text;
        if (when != null) s.when = when.copy();
        if (steps != null) for (Step child : steps) if (child != null) s.steps.add(child.copy());
        return s;
    }
}
