package dev.erebus.client.module.combat;

/**
 * The rules of a stun slam, kept apart from the module so they can be tested without a game.
 *
 * <p>Why it works, from the game's own code (1.21.11):
 * <ul>
 *   <li>An axe hit on a raised shield is blocked, and the shield is put on a 5 second cooldown and lowered
 *       ({@code Player.blockUsingItem}, {@code BlocksAttacks.disable}).</li>
 *   <li>The blocked hit still starts the target's damage cooldown, with the damage it took remembered as 0
 *       ({@code LivingEntity.hurtServer}: {@code lastHurt} is set to what got through). A hit inside that cooldown only
 *       deals what it beats {@code lastHurt} by, so a mace smash right after deals all of its damage.</li>
 *   <li>The smash's fall bonus is added after the attack charge has scaled the base damage, so it isn't cut by the
 *       charge the axe hit just spent ({@code Player.attack}, {@code MaceItem.getAttackDamageBonus}).</li>
 * </ul>
 * The two hits can share a tick: in one input step the game reads every hotbar key before any attack click, but the
 * scroll wheel changes the held item the moment it turns, and the game sends the held item before each attack. So the
 * axe is picked by its key, attack is clicked twice, and the wheel turns to the mace once the first (axe) hit is out.
 * With a gap of 0 a slam needs one tick with the target in reach while you are in the air, which every fall that reaches
 * them has; a gap of 1 or more needs two, which a fast dive doesn't have.
 */
public final class StunSlamMath {
    private StunSlamMath() {
    }

    /** What to do on this tick. */
    public enum Call { FIRE, WAIT, NO }

    /** A smash needs more fall than this ({@code MaceItem.canSmashAttack}). */
    public static final double SMASH_FALL = 1.5;

    /**
     * Whether the axe goes out now, waits, or can't make a slam at all.
     *
     * @param ok      for each tick from now ({@code ok[0]} is this tick), whether you will still be in the air with the
     *                target in reach then
     * @param fall    the fall distance you will have on each of those ticks
     * @param gap     ticks from the axe hit to the mace hit (0: the same tick)
     * @param late    wait for the last tick that still leaves room for the mace, for the biggest fall
     * @param minFall the fall the mace hit should have at least
     */
    public static Call decide(boolean[] ok, double[] fall, int gap, boolean late, double minFall) {
        if (gap < 0 || ok.length <= gap + 1 || fall.length <= gap + 1) return Call.NO;
        if (!macePossible(ok, fall, 0, gap, minFall)) {
            // not yet: the fall may still be too short, and it grows. Wait while the mace could still land later on
            for (int k = 1; k + gap < ok.length; k++) {
                if (macePossible(ok, fall, k, gap, minFall)) return Call.WAIT;
            }
            return Call.NO;
        }
        if (!late) return Call.FIRE;
        // late: as long as the next tick still leaves room for both hits, the fall (and the smash) only grows
        return macePossible(ok, fall, 1, gap, minFall) ? Call.WAIT : Call.FIRE;
    }

    /** What to do on this tick, and the gap to the mace it goes with. */
    public record Fit(Call call, int gap) {
    }

    /**
     * The gap rolled for this fall when it leaves room for the mace, else the largest smaller one that does, down to
     * {@code low}: a gap is there to vary the slams, not to lose the ones a fast fall has no time for.
     *
     * @param gap the gap rolled for this fall
     * @param low the shortest gap allowed: 0 where both hits may go out in one tick
     */
    public static Fit fit(boolean[] ok, double[] fall, int gap, int low, boolean late, double minFall) {
        for (int g = gap; g >= Math.min(low, gap); g--) {
            Call call = decide(ok, fall, g, late, minFall);
            if (call != Call.NO) return new Fit(call, g);
        }
        return new Fit(Call.NO, gap);
    }

    /**
     * {@link #fit(boolean[], double[], int, int, boolean, double)}, with both hits in one tick only when
     * {@code sameTick} says a hit without a spear reaches them now. A spear's reach counts for the first hit after it
     * leaves your hand; the mace hit behind the axe in the same tick has the axe before it, so it is a plain 3 block
     * hit. From further out Grim flags it as Reach and drops it, and the slam is lost.
     */
    public static Fit fit(boolean[] ok, double[] fall, int gap, int low, boolean late, double minFall,
                          boolean sameTick) {
        Fit fit = fit(ok, fall, gap, low, late, minFall);
        if (sameTick || fit.call() != Call.FIRE || fit.gap() > 0) return fit;
        return fit(ok, fall, Math.max(1, gap), Math.max(1, low), late, minFall);
    }

    /** A gap for one fall: any whole number of ticks from {@code low} to {@code high}, all as likely. */
    public static int rollGap(int low, int high, double roll) {
        int lo = Math.max(0, Math.min(low, high)), hi = Math.max(lo, high);
        return Math.min(hi, lo + (int) (Math.max(0, roll) * (hi - lo + 1)));
    }

    /** Whether an axe hit on tick {@code k} leaves a mace hit {@code gap} ticks later with enough fall. */
    private static boolean macePossible(boolean[] ok, double[] fall, int k, int gap, double minFall) {
        return ok[k] && ok[k + gap] && fall[k + gap] > Math.max(SMASH_FALL, minFall);
    }

    /**
     * Whether a shield faces you: the game blocks a hit whose source lies within the shield's blocking angle of the
     * holder's head direction, measured flat ({@code LivingEntity.applyItemBlocking}).
     *
     * @param headYaw  the holder's head yaw, in degrees
     * @param dx       you minus them, x
     * @param dz       you minus them, z
     * @param angleDeg the shield's horizontal blocking angle (90 for a shield)
     */
    public static boolean facing(float headYaw, double dx, double dz, double angleDeg) {
        double len = Math.hypot(dx, dz);
        // straight above them the game's flat direction normalizes to zero, an angle of exactly 90°: the shield's edge,
        // which still blocks
        if (len < 1e-9) return true;
        double rad = Math.toRadians(headYaw);
        double lx = -Math.sin(rad), lz = Math.cos(rad);
        double dot = Math.max(-1, Math.min(1, (lx * dx + lz * dz) / len));
        return Math.acos(dot) <= Math.toRadians(angleDeg);
    }
}
