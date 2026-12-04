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
        ATTACK("Attack", "Click attack once, as if you left-clicked."),
        USE("Use item", "Click use once, as if you right-clicked."),
        JUMP("Jump", "Press jump for one tick, so the game jumps the way it does for you."),
        SNEAK("Sneak", "Toggle crouch. Release lets go of it at the end."),
        RELEASE("Release", "Let go of sneak and jump (keys the macro held)."),
        SLOT("Hotbar slot", "Pick a hotbar slot by pressing its number key."),
        WAIT("Wait", "Do nothing for a few ticks, plus a random extra to vary the rhythm."),
        IF("If", "Run the steps inside it when its conditions hold; otherwise carry on after it.");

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
    /** What must hold for {@link Kind#IF}: always an AND/OR group. */
    public Condition when = new Condition(Condition.Kind.AND);
    /** The steps run by {@link Kind#IF}. */
    public List<Step> steps = new ArrayList<>();

    /** A short trailing summary for the step lists, or null. */
    public String summary() {
        return switch (kind) {
            case SLOT -> "slot " + slot;
            case WAIT -> ticks + (extra > 0 ? "+0–" + extra : "") + "t";
            case IF -> (when == null || when.kind == Condition.Kind.AND ? "all " : "any ")
                    + (when == null || when.children == null ? 0 : when.children.size());
            default -> null;
        };
    }

    /** A copy of this step, its conditions and its body, so editing one never changes the other. */
    public Step copy() {
        Step s = new Step();
        s.kind = kind;
        s.slot = slot;
        s.ticks = ticks;
        s.extra = extra;
        if (when != null) s.when = when.copy();
        if (steps != null) for (Step child : steps) if (child != null) s.steps.add(child.copy());
        return s;
    }
}
