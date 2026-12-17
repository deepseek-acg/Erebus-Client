package dev.erebus.client.module.combat.cpvptweaks;

import java.util.Locale;

/**
 * The decisions behind CPvP Tweaks, free of game state so they can be tested: when Auto Regear should act, which
 * shulker to drop, which hotbar slot Turtle Master should borrow, and when Turtle Master should act.
 */
public final class CPvPMath {
    private CPvPMath() {
    }

    /**
     * Whether supplies are low: totems or splash healing potions below their thresholds. A threshold of 0 turns that
     * check off.
     */
    public static boolean lowSupplies(int totems, int healing, int minTotems, int minHealing) {
        return (minTotems > 0 && totems < minTotems) || (minHealing > 0 && healing < minHealing);
    }

    /** Whether Auto Regear has every condition it needs to start: a fight, fire at the feet, a shulker and low supplies. */
    public static boolean regearTriggered(boolean inFight, boolean onFire, boolean hasShulker,
                                          int totems, int healing, int minTotems, int minHealing) {
        return inFight && onFire && hasShulker && lowSupplies(totems, healing, minTotems, minHealing);
    }

    /** Whether Turtle Master should act: below the totem threshold, not already active, and a potion is held. */
    public static boolean turtleTriggered(boolean hasPotion, int totems, int below, boolean effectActive) {
        return hasPotion && below > 0 && totems < below && !effectActive;
    }

    /**
     * The least used hotbar slot (0-8) in {@code uses}. Ties go to the highest slot number, since the last slots are
     * usually the spare ones. Returns -1 for no slots.
     */
    public static int leastUsedSlot(int[] uses) {
        if (uses == null) return -1;
        int n = Math.min(9, uses.length);
        if (n <= 0) return -1;
        int best = 0;
        for (int i = 1; i < n; i++) {
            if (uses[i] <= uses[best]) best = i;
        }
        return best;
    }

    /** Whether a non-empty shulker counts as a regear shulker: named regear/gear, or holding gear when names are not required. */
    public static boolean regearShulker(boolean named, boolean hasGear) {
        return named || hasGear;
    }

    /** Whether a shulker's custom name marks it as a regear shulker. */
    public static boolean regearName(String name) {
        if (name == null) return false;
        String s = name.toLowerCase(Locale.ROOT);
        return s.contains("regear") || s.contains("gear");
    }

    /**
     * Picks the shulker to drop from per-slot scores (non-empty contents; 0 means not a shulker or empty). A named
     * regear shulker wins over an unnamed one; otherwise the fullest shulker wins, earlier slots on a tie. Returns -1
     * when there is none.
     */
    public static int chooseShulker(int[] contents, boolean[] named) {
        if (contents == null || named == null || contents.length != named.length) return -1;
        int best = -1;
        for (int i = 0; i < contents.length; i++) {
            if (contents[i] <= 0) continue;
            if (best < 0) {
                best = i;
                continue;
            }
            if (named[i] != named[best]) {
                if (named[i]) best = i;
            } else if (contents[i] > contents[best]) {
                best = i;
            }
        }
        return best;
    }
}
