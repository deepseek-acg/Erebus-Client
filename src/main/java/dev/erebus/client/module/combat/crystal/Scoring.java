package dev.erebus.client.module.combat.crystal;

/**
 * The spot score of design §3.4, in health points. One formula rates every spot, for choosing it and for keeping it:
 * the time weight replaces the old "least turn" and hit-window special cases. In a knock-up every tick costs 1 HP, so
 * the quickest good spot wins; on the ground damage dominates.
 */
public final class Scoring {
    /** Bonus for a blast that kills. */
    public static final double KILL_BONUS = 20;
    /** Bonus for a blast that pops a totem. */
    public static final double POP_BONUS = 6;
    /** Weight of our own damage. */
    public static final double SELF_WEIGHT = 0.5;
    /** HP per tick of delay in a knock-up, and on the ground. */
    public static final double TIME_WEIGHT_LIFT = 1.0, TIME_WEIGHT_GROUND = 0.2;
    /** Cost of placing a fresh obsidian block, and the bonus for a crystal that already stands. */
    public static final double OBSIDIAN_COST = 1.5, STANDING_BONUS = 1;
    /** HP per degree of turn: a tie-breaker. */
    public static final double TURN_WEIGHT = 0.01;
    /**
     * HP per tick spent waiting for the opponent's own body to leave the cell or column, on top of the time weight: the
     * wait rests on a prediction of their flight, and a W-tap or a strafe back keeps them in it.
     */
    public static final double CLEAR_WAIT_WEIGHT = 0.5;

    /**
     * Cost of a new crystal right beside a moving opponent: now and then they step into its space before the click
     * arrives, the server refuses it, and the round trip is lost. The strongest bases are the ones beside them, so this
     * is a price and not a ban.
     */
    public static final double CROWDED_COST = 1.5;

    private Scoring() {
    }

    /**
     * {@code min(dealt, hp + 2) + (kills ? 20 : pops ? 6 : 0) − 0.5·taken − timeW·eta − (OBSIDIAN ? 1.5 : 0)
     * + (STANDING ? 1 : 0) − 0.01·turn}, with {@code timeW = liftLive ? 1.0 : 0.2}. Overkill is worth nothing.
     *
     * @param etaTicks ticks until the blast happens on the server
     */
    public static double score(float dealt, float hpTotal, boolean kills, boolean pops, float taken, double etaTicks,
                               boolean liftLive, Kind kind, double turnDeg) {
        double value = Math.min(dealt, hpTotal + 2);
        double bonus = kills ? KILL_BONUS : pops ? POP_BONUS : 0;
        double timeW = liftLive ? TIME_WEIGHT_LIFT : TIME_WEIGHT_GROUND;
        return value + bonus - SELF_WEIGHT * taken - timeW * Math.max(0, etaTicks)
                - (kind == Kind.OBSIDIAN ? OBSIDIAN_COST : 0) + (kind == Kind.STANDING ? STANDING_BONUS : 0)
                - TURN_WEIGHT * turnDeg;
    }

    /**
     * How much better another spot has to score before the one being worked is left for it: {@code setting} (Switch if
     * better by), but never more than {@link #SWITCH_SHARE} of what the spot in use does. Armor makes every blast
     * small, and a fixed 5 would keep a spot that does 6 while one that does 10 stands right beside the opponent.
     */
    public static double switchGain(double setting, double dealt) {
        return Math.min(setting, Math.max(1, SWITCH_SHARE * dealt));
    }

    static final double SWITCH_SHARE = 0.3;

    /**
     * What it costs that this blast comes {@code lateTicks} after the opponent could be hurt again. They take a full
     * hit every {@link #HURT_TICKS} ticks at best, so on the ground each tick after that is that share of a blast lost,
     * on a long turn as much as on waiting for a new block's answer. Half of it is counted: the other half of a fight's
     * time goes on things no spot can help. Nothing in a knock-up, where {@link #TIME_WEIGHT_LIFT} already prices every
     * tick.
     */
    public static double lateCost(double dealt, double hpTotal, double lateTicks, boolean liftLive) {
        if (liftLive) return 0;
        double share = Math.min(1, Math.max(0, lateTicks) / HURT_TICKS);
        return LATE_WEIGHT * share * Math.max(0, Math.min(dealt, hpTotal + 2));
    }

    static final double LATE_WEIGHT = 0.5, HURT_TICKS = 10;

    /** Cost of a first crystal spent on their cover: the opening is a forecast, and it takes a crystal more. */
    public static final double BREACH_COST = 2;
}
