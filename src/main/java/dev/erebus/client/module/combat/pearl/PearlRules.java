package dev.erebus.client.module.combat.pearl;

import dev.erebus.client.module.combat.MaceMath;

/**
 * What an Auto Pearl throw is worth, with no game state so it can be tested. Everything is counted in ticks, less being
 * better: a chase by when you would be next to your opponent, and a mace drop by when the smash lands, with its damage
 * taken off and a landing that brings no smash far behind.
 */
public final class PearlRules {
    private PearlRules() {
    }

    /** What the pearl is for. */
    public enum Kit {
        /** Get next to them as soon as possible. */
        CHASE,
        /** Land on them, high enough to smash them on the way down. */
        MACE
    }

    /** Near enough to them that being nearer is worth nothing: their body is in reach with a block to spare. */
    static final double NEAR = 2;
    /** Ticks a block further away costs: a sprint covers it in 3.6, against someone who may be running too. */
    static final double PER_BLOCK = 5;
    /** What a landing that brings no smash costs over one that does. */
    private static final double NO_SMASH = 45;
    /** The damage of a smash counts up to this much, so no fall is worth a throw that takes seconds. */
    private static final double MOST_DAMAGE = 30;
    /** Falls this close to the game's own minimum are left alone: the server may have rounded them under it. */
    private static final double EDGE = 0.04;

    /**
     * The throws a landing is judged on: the aimed one and four around it, as {sideways, up, weight} in units of
     * {@link PearlPhysics#SPREAD}. They have the mean and the scatter of the game's own spread.
     */
    static final double[][] SPREAD = {{0, 0, 1 / 3.0}, {Math.sqrt(0.5), 0, 1 / 6.0}, {-Math.sqrt(0.5), 0, 1 / 6.0},
            {0, Math.sqrt(0.5), 1 / 6.0}, {0, -Math.sqrt(0.5), 1 / 6.0}};

    /**
     * The kit you are playing. A mace in hand is one, whatever else you carry; with crystals in reach a mace in the
     * hotbar is a spare.
     */
    public static Kit kit(boolean maceHeld, boolean maceCarried, boolean crystals) {
        return maceHeld || maceCarried && !crystals ? Kit.MACE : Kit.CHASE;
    }

    /** Where they are while you fall. */
    public interface Them {
        /** From this eye to the nearest point of their hitbox, {@code tick} ticks after you landed. */
        double from(double eyeX, double eyeY, double eyeZ, int tick);
    }

    /** The smash a landing brings: how many ticks after it, with how much of a fall, and whether it is critical. */
    public record Drop(int ticks, double fall, boolean crit) {
    }

    /**
     * Plays the fall after a landing at {@code (x, y, z)}. A pearl resets your fall and keeps your speed, which is a
     * standing player's as a rule. Its damage sends that speed once more a tick later, so the fall starts twice. The
     * smash waits for {@code wanted} blocks of fall, or for the last tick that is as good when they don't come. Null
     * when no tick has a smash in it.
     *
     * <p>No smash is critical on the last tick before the floor: the server moves a player on by itself between two of
     * their packets, so it has them on the ground before they are. Its own speed for you never had that second start,
     * and is a tick ahead of yours.
     */
    public static Drop drop(double x, double y, double z, double vx, double vz, double floor, double eyeHeight,
                            double wanted, double reach, Them them) {
        double vy = -0.0784, fall = 0;
        Drop best = null;
        for (int tick = 1; tick <= 40 && y + vy > floor; tick++) {
            x += vx;
            y += vy;
            z += vz;
            fall -= vy;
            vy = tick == 1 ? vy : next(vy);
            vx *= 0.91;
            vz *= 0.91;
            if (fall <= MaceMath.MIN_FALL + EDGE) continue;
            if (them.from(x, y + eyeHeight, z, tick) > reach) continue;
            boolean crit = crits(y - floor, vy);
            if (best != null && best.crit() && !crit) break;
            best = new Drop(tick, fall, crit);
            if (fall >= wanted) break;
        }
        return best;
    }

    /** The next tick's vertical speed of someone falling. */
    static double next(double vy) {
        return (vy - 0.08) * 0.98;
    }

    /**
     * Whether a smash is still critical {@code height} blocks over the floor, for someone whose next move falls at
     * {@code vy} ({@link #drop}).
     */
    public static boolean crits(double height, double vy) {
        return height + next(vy) > 0;
    }

    /**
     * Whether to smash now, with {@code fall} blocks behind you: the fall asked for is there, or no later tick is as
     * good ({@code laterIsBetter}: the next one is in reach too, and critical).
     */
    public static boolean hitNow(double fall, double wanted, boolean laterIsBetter) {
        return fall > MaceMath.MIN_FALL && (fall >= wanted || !laterIsBetter);
    }

    /**
     * What a chase costs that lands after {@code ticks}, {@code away} blocks from them with {@code detour} more to walk
     * around what is in between.
     */
    public static double chaseCost(int ticks, double away, double detour) {
        return ticks + PER_BLOCK * (Math.max(0, away - NEAR) + detour);
    }

    /** What a mace throw costs; {@code drop} is null when it brings no smash, and then the nearest landing is best. */
    public static double smashCost(int ticks, Drop drop, int density, double away, double detour) {
        if (drop == null) return NO_SMASH + chaseCost(ticks, away, detour);
        return ticks + drop.ticks() - damage(drop.fall(), density, drop.crit());
    }

    /** With a charged weapon in hand up to the hit: the mace's own damage or the sword's, both a little over this. */
    private static double damage(double fall, int density, boolean crit) {
        return Math.min(MOST_DAMAGE, MaceMath.hit(fall, density, crit));
    }

    /**
     * The least a chase can cost whose pearl is {@code away} blocks from them after {@code ticks} and covers at most
     * {@code speed} a tick: a throw that can't beat the best one any more needn't be flown to its end.
     */
    public static double chaseBound(int ticks, double away, double speed) {
        return ticks + Math.max(0, away - NEAR) / Math.max(speed, 1 / PER_BLOCK);
    }

    /** The least ticks a pearl that starts out covering {@code across} blocks a tick needs for {@code far} of them. */
    static double flight(double far, double across) {
        double left = 1 - far * (1 - PearlPhysics.AIR_DRAG) / Math.max(across, 1e-6);
        return left <= 0 ? Double.POSITIVE_INFINITY : Math.log(left) / Math.log(PearlPhysics.AIR_DRAG);
    }

    /** The same for a mace throw that comes down on them at {@code sink} blocks a tick at the most. */
    static double smashBound(int ticks, double away, double speed, double sink, int density) {
        // the pearl's place a tick before it hits them, at the top of their head and its margin, is where you land
        return chaseBound(ticks, away, speed) - damage(2.2 + sink, density, true);
    }
}
