package dev.erebus.client.module.combat;

/**
 * The rules behind an attribute swap, kept apart from the module so they can be tested without a game.
 *
 * <p>Two of them are not obvious, and both come from the game's own code:
 *
 * <ul>
 *   <li>A spear never makes a melee attack. {@code Minecraft.startAttack} looks at the main-hand item's
 *       {@code piercing_weapon} component <em>before</em> it looks at what the crosshair is on, and sends a stab
 *       instead. That is what lets a spear lunge at nothing: the jab does not need a target, and the Lunge on it is
 *       the movement.
 *   <li>An item with a minimum attack charge is refused by the <em>client</em> below that charge: the click is
 *       dropped before any packet is sent. A spear's minimum is a full bar, and the client's check has no tolerance,
 *       so a bar a thousandth short silently does nothing. That is why the swap waits for a full bar.
 * </ul>
 */
public final class SwapRules {
    private SwapRules() {
    }

    /**
     * Whether the bar is enough for an item with this minimum attack charge (a whole bar for a spear, 0 for an item
     * without one), exactly as the game's check sees it: the integer attack ticker over the item's delay, with no
     * partial tick. The module has to ask with {@code getAttackStrengthScale(0)}, not the half-tick value the HUD shows,
     * or a bar a fraction short is counted as full and the click is dropped.
     */
    public static boolean charged(double bar, double minimum) {
        return bar >= minimum;
    }

    /** The slot with the highest level, the first of equal ones, or -1 when none has any. */
    public static int best(int[] levels) {
        int best = -1;
        for (int i = 0; i < levels.length; i++) {
            if (levels[i] > 0 && (best < 0 || levels[i] > levels[best])) best = i;
        }
        return best;
    }

    /**
     * Whether at least one of the attack clicks waiting for the game is the player's own. Clicks a macro or another
     * module queued this tick are simulated input, and only the player's left click should swap.
     */
    public static boolean playerClicked(int queued, int simulated) {
        return queued > simulated;
    }

    /** Whether the lunge's own conditions hold: not riding, not gliding, not in water. */
    public static boolean lungeReady(boolean passenger, boolean fallFlying, boolean inWater) {
        return !passenger && !fallFlying && !inWater;
    }

    /** Why the lunge can't go out, or null when it can. */
    public static String lungeBlock(boolean passenger, boolean fallFlying, boolean inWater) {
        if (passenger) return "riding";
        if (fallFlying) return "gliding";
        return inWater ? "in water" : null;
    }
}
