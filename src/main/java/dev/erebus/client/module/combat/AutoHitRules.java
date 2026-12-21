package dev.erebus.client.module.combat;

/**
 * Pure decisions for Auto Hit Crystal: whether to follow a new pearl and whether a landed pearl may start its hit while
 * another module holds the hands. Crystal Aura holds the hands for the hit crystal after an Auto Hit Crystal hit; the
 * next pearl is still the player's own and must be followed, while pearls another module threw or owns are left alone.
 */
public final class AutoHitRules {
    private AutoHitRules() {
    }

    /**
     * Whether a new pearl is followed. {@code catchOwned}: Auto Pearl Catch threw it for a catch. {@code heldByOther}:
     * another module has the hands. {@code auraHands}: Crystal Aura is chaining a hit or holds the hands, which is this
     * module's own hit crystal and must not hide the player's next pearl.
     */
    public static boolean followNewPearl(boolean catchOwned, boolean heldByOther, boolean auraHands) {
        return !catchOwned && (!heldByOther || auraHands);
    }

    /**
     * Whether a landed pearl can start now: the hands are free, or Crystal Aura holds them for the hit crystal of the
     * previous hit, in which case the next hit takes them back from the aura.
     */
    public static boolean canStart(boolean heldByOther, boolean auraHands) {
        return !heldByOther || auraHands;
    }
}
