package dev.erebus.client.module.combat;

/**
 * The arithmetic behind Shield Nuker, kept apart from the game so it can be tested.
 *
 * <p>Why the bursts work: a raised shield takes the hit before the hurt cooldown is checked
 * ({@code LivingEntity.hurtServer} runs {@code applyItemBlocking} first), so every blocked hit wears it down, one a
 * tick or several, cooldown or not. A shield loses 1 durability plus the hit's damage for any hit of 3 or more
 * ({@code BlocksAttacks.ItemDamageFunction}: threshold 3, base 1, factor 1). And a blocked mace hit is no hit for the
 * mace: it doesn't spend your fall ({@code MaceItem.hurtEnemy} only runs for a hit that lands), so each click of a
 * burst is a whole smash on the shield. A plain shield has 336 durability: a few smashes from a decent fall take it.
 */
final class NukerMath {
    private NukerMath() {
    }

    /** How Shield Nuker picks its falls. */
    enum Mode {
        /** Every fall onto a raised shield. */
        ALWAYS,
        /** A rolled share of them; the rest are Auto Stun Slam's. */
        CHANCE,
        /** Only while you fall slower than a set speed; faster falls are Auto Stun Slam's. */
        FALL_SPEED;

        static Mode of(String name) {
            return switch (name) {
                case "Always" -> ALWAYS;
                case "Fall speed" -> FALL_SPEED;
                default -> CHANCE;
            };
        }
    }

    /** Durability a shield loses to one blocked hit of this damage. */
    static int shieldWear(double damage) {
        return damage >= 3 ? 1 + (int) Math.floor(damage) : 0;
    }

    /** How many blocked hits of this damage take a shield with this much durability left. Huge for no wear at all. */
    static int hitsToBreak(int durabilityLeft, double damage) {
        int wear = shieldWear(damage);
        if (wear <= 0) return Integer.MAX_VALUE;
        return (durabilityLeft + wear - 1) / wear;
    }

    /**
     * Whether Shield Nuker takes this fall onto this player.
     *
     * @param rolledIn     Chance: whether this player's roll for this fall passed
     * @param stunSlamCan  whether Auto Stun Slam could take it instead (on, an axe and a mace in the hotbar); when it
     *                     can't, a missed roll would only leave the smash to go into the shield, so the nuker takes it
     * @param fallSpeed    how fast you fall now, blocks per second
     * @param maxSpeed     Fall speed: the fastest it still nukes at
     * @param latched      it already nuked this player in this fall: a fall that speeds up past the limit keeps going
     */
    static boolean takes(Mode mode, boolean rolledIn, boolean stunSlamCan, double fallSpeed, double maxSpeed,
                         boolean latched) {
        return switch (mode) {
            case ALWAYS -> true;
            case CHANCE -> rolledIn || !stunSlamCan;
            case FALL_SPEED -> latched || fallSpeed <= maxSpeed || !stunSlamCan;
        };
    }

    /**
     * Whether the fall gets far enough to click on them at all: a click waits for more than Min fall, and never comes
     * under a smash. A shorter fall isn't this module's, or it would keep Auto Mace and Auto Stun Slam off a shield it
     * never hits.
     *
     * @param fallen how far you have fallen, as the server counts it
     * @param drop   how much further you fall until their head is in reach; negative when it already is
     */
    static boolean farEnough(double fallen, double drop, double minFall) {
        return fallen + Math.max(0, drop) > Math.max(StunSlamMath.SMASH_FALL, minFall);
    }

    /**
     * How fast you fall, in blocks a tick, once you have dropped {@code drop} more blocks from here, falling at
     * {@code vy} now (negative down): the game moves you by your speed, then gravity and drag take their turn
     * ({@link DiveMath#step}). Fall speed decides by the speed the fall has when it reaches them, not the speed at its
     * start, which is slow in every fall.
     */
    static double speedAt(double vy, double drop) {
        double y = 0, v = vy;
        for (int i = 0; i < 400 && -y < drop; i++) {
            y += v;
            if (-y >= drop) break;
            v = (v - 0.08) * 0.98;
        }
        return Math.max(0, -v);
    }

    /**
     * The bursts: a few ticks of clicks, then a tick or two without, each length rolled afresh. {@link #next} says how
     * many clicks go out this tick.
     */
    static final class Bursts {
        private final int[] burst, pause, perTick;
        private int left, gap;

        /** Each range is {low, high}, in ticks or clicks. */
        Bursts(int[] burst, int[] pause, int[] perTick) {
            this.burst = burst;
            this.pause = pause;
            this.perTick = perTick;
        }

        /** Clicks for this tick, from {@code u} uniform in [0, 1) for the rolls. */
        int next(java.util.function.DoubleSupplier u) {
            if (left == 0 && gap == 0) left = roll(burst, u, 1);
            if (left > 0) {
                left--;
                if (left == 0) gap = roll(pause, u, 0);
                return roll(perTick, u, 1);
            }
            gap--;
            return 0;
        }

        /** Starts over with a fresh burst on the next tick. */
        void reset() {
            left = gap = 0;
        }

        private static int roll(int[] range, java.util.function.DoubleSupplier u, int least) {
            int lo = Math.max(least, Math.min(range[0], range[1])), hi = Math.max(lo, Math.max(range[0], range[1]));
            return lo + (int) Math.floor(u.getAsDouble() * (hi - lo + 1));
        }
    }
}
