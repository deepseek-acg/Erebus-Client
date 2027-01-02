package dev.erebus.client.module.combat.crystal;

/**
 * What a mace smash changes for the crystals after it. A dive does far more than any crystal, so unlike after a sword
 * hit nothing gets through their hurt time: the first crystal has to wait until it is over, and the one after it for
 * the next hurt time. Smash, crystal, crystal: a triple tap.
 */
public final class Smash {
    /** Ticks the aura stays on someone after a smash: two hurt times, and a few for the clicks to get there. */
    static final int CHAIN_TICKS = 2 * LatePlacing.HURT_TICKS + 8;

    private Smash() {
    }

    /** How long a hit keeps the aura going, from the Hit window setting. */
    public static int window(int hitWindow, boolean smash) {
        return smash ? Math.max(hitWindow, CHAIN_TICKS) : hitWindow;
    }

    /**
     * Ticks past both pings that a hit's lift may take to show before the opponent counts as standing. After a sword
     * hit the crystal goes down at once, so waiting on a lift that isn't coming costs the whole chance. After a smash
     * the crystal waits for their hurt time anyway, and giving up a tick before the lift shows costs the chance.
     */
    static int liftGrace(boolean smash) {
        return smash ? 5 : 2;
    }

    /**
     * The farthest turn to a spot, from the Max turn setting. A dive ends on top of them with the view straight down,
     * where nearly every spot around them is a far turn, and their hurt time leaves the ticks to make it.
     */
    public static double maxTurn(double setting, boolean smash) {
        return smash ? Math.max(setting, 180) : setting;
    }

    /** Whether crystals can follow a hit: Wind Burst throws you out of reach before their hurt time is over. */
    public static boolean chains(boolean smash, int windBurst) {
        return !smash || windBurst <= 0;
    }
}
