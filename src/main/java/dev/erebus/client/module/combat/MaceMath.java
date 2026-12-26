package dev.erebus.client.module.combat;

/**
 * The 1.21 mace's smash arithmetic, with no game state so it can be tested. The game's gate is a fall of more than
 * 1.5 blocks while not gliding ({@code MaceItem.canSmashAttack}); this helper also takes you off the ground, out of
 * creative flight and out of Slow Falling (which resets the fall, so it could never build). The bonus is +4 per block
 * for the first 3, +2 per block for blocks 4-8 and +1 beyond 8, plus Density's +0.5 per level per block. A critical
 * hit multiplies the base and the bonus by 1.5. An attack that isn't fully charged scales only the base damage
 * (by {@code 0.2 + 0.8 * charge^2}) and leaves the whole fall bonus alone.
 *
 * <p>The base is the attack damage of the item the server reads at the hit: the mace's 6 when it is in hand, and the
 * previous item's when the mace is picked in the same input step as the attack (the server only re-reads the held
 * item's attributes, and resets its charge, in the player's next tick). The charge and the crit are that item's too.
 */
public final class MaceMath {
    private MaceMath() {
    }

    /** The game's own minimum: a fall must be strictly more than this for a smash. */
    public static final double MIN_FALL = 1.5;

    /** A player's attack damage with a mace in hand: 1 of their own and 5 from the mace. */
    public static final double MACE_DAMAGE = 6;

    /** Whether a smash could land at all right now: off the ground, not gliding, no Slow Falling and not flying. */
    public static boolean possible(boolean onGround, boolean gliding, boolean slowFalling, boolean flying) {
        return !onGround && !gliding && !slowFalling && !flying;
    }

    /** Whether the game would count a smash: possible at all, with a fall long enough. */
    public static boolean smash(boolean onGround, boolean gliding, boolean slowFalling, boolean flying, double fallDistance) {
        return possible(onGround, gliding, slowFalling, flying) && fallDistance > MIN_FALL;
    }

    /**
     * The fall the server has after a tick that moved you by {@code dy}, from the fall it had before it. The server
     * resets the fall on any upward move ({@code ServerGamePacketListenerImpl.handleMovePlayer}), and on the ground;
     * otherwise it grows by the descent. Gliding, the game clamps it to one block while the descent is slower than half
     * a block a tick ({@code Entity.checkFallDistanceAccumulation}). The client's own {@code fallDistance} is not reset
     * by a rise, so after a Wind Burst bounce or a wind charge the client reads a whole fall too high. A smash clicked
     * on that value is a plain hit on the server, with no fall bonus and no reset.
     */
    public static double serverFall(double fall, double dy, boolean onGround, boolean gliding) {
        if (onGround || dy > 0) return 0;
        double next = Math.max(0, fall - Math.min(0, dy));
        return gliding && dy > -0.5 && next > 1.0 ? 1.0 : next;
    }

    /** The fall bonus, including Density: +4 a block for 1-3, +2 for 4-8, +1 beyond 8, plus 0.5 a level a block. */
    public static double bonus(double fallDistance, int densityLevel) {
        double d = Math.max(0, fallDistance);
        return 4 * Math.min(d, 3)
                + 2 * Math.min(Math.max(d - 3, 0), 5)
                + Math.max(d - 8, 0)
                + 0.5 * Math.max(0, densityLevel) * d;
    }

    /**
     * Whether a hit of {@code damage} does anything to someone whose hurt animation still has {@code hurtTime} ticks to
     * run: for those first ten ticks of the game's hurt cooldown ({@code LivingEntity.hurtServer}) only the part of a
     * hit above the last one ({@code lastDamage}) goes through. A click then that isn't bigger is spent for nothing,
     * the bar with it, while the fall it waits through only makes the next one bigger. {@code lastDamage} is 0 when
     * the last hit wasn't ours, as its size isn't known.
     */
    public static boolean landsThroughCooldown(int hurtTime, double damage, double lastDamage) {
        return hurtTime <= 0 || damage > lastDamage;
    }

    /** One smash hit at a full bar: the mace's 6 base damage plus the fall bonus, times 1.5 on a crit. */
    public static double hit(double fallDistance, int densityLevel, boolean critical) {
        return hit(fallDistance, densityLevel, critical, 1);
    }

    /**
     * One smash hit at a given attack charge, with the mace in hand. The game scales only the 6 base damage by
     * {@code 0.2 + 0.8 * charge^2} ({@code Player.baseDamageScaleFactor}) and adds the fall bonus unscaled
     * ({@code MaceItem.getAttackDamageBonus}), so a smash straight off a slot swap still lands nearly all of its fall
     * bonus; a crit then multiplies it all.
     */
    public static double hit(double fallDistance, int densityLevel, boolean critical, double charge) {
        return hit(fallDistance, densityLevel, critical, charge, MACE_DAMAGE);
    }

    /**
     * One smash hit with {@code attackDamage} as the base: the attack damage attribute the server reads at the hit
     * ({@code Player.attack}), scaled by the charge, then the fall bonus, then 1.5 on a crit for the lot.
     */
    public static double hit(double fallDistance, int densityLevel, boolean critical, double charge, double attackDamage) {
        double bar = Double.isFinite(charge) ? Math.max(0, Math.min(1, charge)) : 0;
        double base = Double.isFinite(attackDamage) ? Math.max(0, attackDamage) : MACE_DAMAGE;
        return (base * (0.2 + 0.8 * bar * bar) + bonus(fallDistance, densityLevel)) * (critical ? 1.5 : 1);
    }
}
