package dev.erebus.client.module.movement.antivoid;

/** Small pure rules Anti Void goes by: which height kills, and whose fall it is. */
public final class VoidRules {
    /** How far below the lowest block the game itself starts to hurt you ({@code Entity.checkBelowWorld}). */
    public static final int BELOW_WORLD = 64;
    /** The game slows a jump by gravity and this drag on the tick it leaves the ground. */
    private static final double DRAG = 0.98;
    /** Rounding room when a take-off speed is compared with a jump's. */
    private static final double JUMP_SLACK = 0.005;
    /** Rounding room for feet at the height they left the ground at. */
    private static final double LEVEL = 1.0E-3;

    private VoidRules() {
    }

    /**
     * The height that kills you. The setting's default is a BedWars map's kill height, so outside a BedWars game it
     * says nothing and the world's own bottom counts: a cave below zero in a normal world is no void. A height you set
     * yourself counts everywhere. The default also says nothing on a map you have stood below it on, alive.
     *
     * @param stoodAt the height you last stood at, or infinity when you haven't yet
     */
    public static double killHeight(double setting, double byDefault, boolean bedwars, double stoodAt, int minY) {
        return setting == byDefault && (!bedwars || stoodAt < setting) ? minY - BELOW_WORLD : setting;
    }

    /** Whether a first tick in the air at this speed is a jump of {@code power}, rather than a step off or a knock. */
    public static boolean jumped(double vy, double power, double gravity) {
        return Math.abs(vy - (power - gravity) * DRAG) < JUMP_SLACK;
    }

    /**
     * Whether a jump of your own is still in its arc: down to the height you took off from it is no fall yet, as you
     * may place the block you come down on, or steer in a way no forecast knows.
     */
    public static boolean inOwnJump(boolean ownJump, double y, double takeOffY) {
        return ownJump && y >= takeOffY - LEVEL;
    }
}
