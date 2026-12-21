package dev.erebus.client.module.combat.crystal;

import java.util.function.Supplier;

/**
 * When drawing a weapon makes Crystal Aura stand down for the player's own hit, as plain rules so they can be tested
 * without a client. The stop is only for drawing a weapon to hit an opponent the weapon can reach: within
 * {@link #RANGE} blocks and less than {@link #ABOVE} blocks above the player. More than 5 blocks away, a block or
 * more above, or no opponent at all is not a hit the drawn weapon can make, so the aura keeps crystalling instead of
 * waiting for one.
 */
public final class StandDownRules {
    /** Furthest opponent (blocks from the player) a weapon draw is still taken as drawing it for a hit. */
    public static final double RANGE = 5.0;
    /** Height above the player (feet) from which the opponent is out of a weapon's reach. */
    public static final double ABOVE = 1.0;

    private StandDownRules() {
    }

    /**
     * Whether switching to a weapon should stand Crystal Aura down for an opponent at this distance and height.
     *
     * @param distance blocks from the player to the opponent
     * @param above    the opponent's feet minus the player's feet, in blocks (negative when below)
     * @return true when the opponent is within {@link #RANGE} blocks and less than {@link #ABOVE} blocks above;
     *         false for a missing or invalid measurement
     */
    public static boolean standDownFor(double distance, double above) {
        if (Double.isNaN(distance) || Double.isNaN(above)) return false;
        return distance <= RANGE && above < ABOVE;
    }

    /**
     * Who a weapon draw is for: the opponent of the spot being worked, else the one hit last while the hit window is
     * open, else the nearest. After the window the last hit says nothing any more: that opponent may be far off, or
     * behind the one the weapon is being drawn for.
     *
     * @param spot    the worked spot's opponent, or null
     * @param hit     the opponent hit last, or null
     * @param hitOpen whether the hit window is still open
     * @param nearest finds the nearest opponent (null for none); only asked when the others don't answer it
     */
    public static <T> T drawFor(T spot, T hit, boolean hitOpen, Supplier<T> nearest) {
        if (spot != null) return spot;
        if (hit != null && hitOpen) return hit;
        return nearest.get();
    }
}
