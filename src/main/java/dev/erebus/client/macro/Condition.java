package dev.erebus.client.macro;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A test for an If step, or an AND/OR group of them. A leaf is one of the situations a macro can tell: a player within
 * reach, a player under the crosshair, a mob within reach, your health below a value, or a random chance. Groups nest, so
 * "a player within reach and (under the crosshair or a 40% chance)" is a simple tree.
 */
public final class Condition {
    public enum Kind {
        AND("Match all (AND)", 0, 1, 1, false),
        OR("Match any (OR)", 0, 1, 1, false),
        PLAYER_IN_REACH("Player within reach", 3, 0.5, 8, false),
        PLAYER_UNDER_CROSSHAIR("Player under crosshair", 0, 0, 0, false),
        MOB_IN_REACH("Mob within reach", 4, 0.5, 8, false),
        HEALTH_BELOW("Your health below", 10, 1, 20, true),
        RANDOM("Random chance", 50, 1, 100, true),
        COMPARE("Compare values", 0, 0, 0, false),
        MODULE_ON("Module is on", 0, 0, 0, false);

        /** Shown in the picker. */
        public final String label;
        /** A fresh value when this kind is picked. */
        public final double standard;
        public final double min;
        public final double max;
        /** Step between values (sliders snap to it). */
        public final double step;

        Kind(String label, double standard, double min, double max, boolean whole) {
            this.label = label;
            this.standard = standard;
            this.min = min;
            this.max = max;
            this.step = whole ? 1 : 0.5;
        }

        /** Whether this kind groups others. */
        public boolean group() {
            return this == AND || this == OR;
        }
    }

    public static final Kind[] KINDS = Kind.values();

    public Kind kind = Kind.PLAYER_IN_REACH;
    /** The reach in blocks, the health, or the chance in percent, for the tests that use one. */
    public double value = 3;
    /** What a group tests. */
    public List<Condition> children = new ArrayList<>();
    /** {@link Kind#COMPARE}: two expressions (see {@link Expr}) and how they compare: &lt;, &lt;=, &gt;, &gt;=, =, ≠. */
    public String left = "x";
    public String op = ">";
    public String right = "0";
    /** {@link Kind#MODULE_ON}: the module's name. */
    public String module = "";

    /** The comparisons, in the order the editor cycles them. */
    public static final String[] OPS = {"<", "<=", ">", ">=", "=", "!="};

    public Condition() {
    }

    public Condition(Kind kind) {
        this.kind = kind;
        this.value = kind.standard;
    }

    public boolean group() {
        return kind != null && kind.group();
    }

    /** Whether this test has the one slider value (reach, health, chance). */
    public boolean usesValue() {
        return kind != null && !kind.group() && kind != Kind.COMPARE && kind != Kind.MODULE_ON
                && kind != Kind.PLAYER_UNDER_CROSSHAIR;
    }

    /** The value snapped to the kind's step and kept inside its range. */
    public double snapped() {
        if (kind == null) return value;
        double v = Math.max(kind.min, Math.min(kind.max, value));
        if (kind.step <= 0) return v;
        return Math.rint(v / kind.step) * kind.step;
    }

    /** "3.0 blocks", "10 HP", "40%". */
    public String valueText() {
        double v = snapped();
        return switch (kind) {
            case PLAYER_IN_REACH, MOB_IN_REACH -> String.format(Locale.ROOT, "%.1f blocks", v);
            case HEALTH_BELOW -> String.format(Locale.ROOT, "%.0f HP", v);
            case RANDOM -> String.format(Locale.ROOT, "%.0f%%", v);
            default -> "";
        };
    }

    /** A copy of this condition and its children, so editing one never changes the other. */
    public Condition copy() {
        Condition c = new Condition();
        c.kind = kind;
        c.value = value;
        c.left = left;
        c.op = op;
        c.right = right;
        c.module = module;
        if (children != null) for (Condition child : children) if (child != null) c.children.add(child.copy());
        return c;
    }
}
