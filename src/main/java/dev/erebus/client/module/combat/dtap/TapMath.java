package dev.erebus.client.module.combat.dtap;

/**
 * The pure decisions behind Anti D-Tap, free of game state so they can be tested: when a blast is worth a totem,
 * when a slot this module picked may be put back, and the hotbar index of the Totem slot setting.
 *
 * <p>The rest of the module is timing and real input (the Gaussian reaction and hold times come from
 * {@link dev.erebus.client.module.combat.pot.PotMath#gaussianIn}); these three rules are the ones a mistake would hurt
 * with, so they live here and are covered by tests.
 */
public final class TapMath {
    private TapMath() {
    }

    /**
     * Whether a blast that would do {@code damage} is worth switching to a totem: it reaches the danger threshold, or
     * it could take the health you have left (absorption included). A blast that does nothing is never worth it, even
     * when there is no health left to save.
     */
    public static boolean dangerous(float damage, float health, float threshold) {
        return damage > 0 && (damage >= threshold || damage >= health);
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
