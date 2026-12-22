package dev.erebus.client.module.combat.dtap;

/**
 * The pure decisions behind Auto Double Hand, free of game state so they can be tested: when a blast is worth a totem
 * (with or without one already in the offhand), when a slot this module picked may be put back, and the hotbar index
 * of the Totem slot setting.
 *
 * <p>The rest of the module is timing and real input (the Gaussian reaction and hold times come from
 * {@link dev.erebus.client.module.combat.pot.PotMath#gaussianIn}); these three rules are the ones a mistake would hurt
 * with, so they live here and are covered by tests.
 */
public final class TapMath {
    private TapMath() {
    }

    /**
     * Health short of exactly lethal at which a blast already counts as a pop: the damage is worked out from where you
     * stand now, a few ticks before the opponent's break goes off, and half a heart covers a step or a regeneration
     * tick in between.
     */
    public static final float POP_MARGIN = 1;

    /**
     * Whether a blast that would do {@code damage} is worth switching to a totem. A blast that does nothing never is,
     * even when there is no health left to save.
     *
     * <p>With a totem already in the offhand only a blast that could pop it counts (within {@link #POP_MARGIN} of the
     * health you have left, absorption included). The game uses the main hand's totem before the offhand's (MC
     * LivingEntity.java:1373, InteractionHand order), so a totem picked into the main hand takes that pop and the
     * offhand one is still there for the second crystal of a double pop: that is the whole of an anti d-tap. A blast
     * that can't pop you gains nothing from it, and would only cost you your hand.
     *
     * <p>With no totem in the offhand the picked one is the only one: a blast counts at the danger threshold too, or
     * when it could take the health you have left.
     */
    public static boolean dangerous(float damage, float health, float threshold, boolean offhandTotem) {
        if (damage <= 0) return false;
        if (offhandTotem) return damage >= health - POP_MARGIN;
        return damage >= threshold || damage >= health;
    }

    /**
     * The least damage {@link #dangerous} can count, for a cheap bound before the exact rating: a blast whose most
     * possible damage is under this is never dangerous.
     */
    public static float floor(float health, float threshold, boolean offhandTotem) {
        return offhandTotem ? Math.max(0, health - POP_MARGIN) : Math.min(threshold, health);
    }

    /**
     * Ticks after a pop, or a hit that one more like it would pop you, during which the second crystal of a double pop
     * is still to be expected, counted from when the client sees it. That crystal lands the moment your hurt time is
     * over (10 ticks after the hit, MC LivingEntity.java invulnerableTime 20, full damage again at 10): a d-tap places
     * and breaks it within a tick or two, too fast for a switch made when it shows up to reach the server. Six ticks
     * on top cover an opponent whose timing runs late; our own ping is left in (the window starts a one-way trip after
     * the hit, and the slot change takes another to land), which errs on holding a little longer.
     */
    public static final int FOLLOW_UP_TICKS = 16;

    /**
     * Whether a hit that took {@code taken} health (absorption included) and left {@code left} opens the follow-up
     * window: one more hit like it would pop you. A pop always opens it; the module checks that separately.
     */
    public static boolean followUpOpens(float taken, float left) {
        return taken > 0 && left <= taken + POP_MARGIN;
    }

    /**
     * Whether the slot this module switched from may be put back: it picked one, it is not the totem slot, and the
     * totem slot is still the one selected. A slot the player or another module picked since is never undone.
     */
    public static boolean mayRestore(int original, int ours, int selected) {
        return original >= 0 && ours >= 0 && original != ours && selected == ours;
    }

    /** The hotbar index (0-8) of a 1-9 Totem slot setting, clamped: a config edited by hand can hold anything. */
    public static int hotbarIndex(int slot) {
        return Math.max(0, Math.min(8, slot - 1));
    }
}
