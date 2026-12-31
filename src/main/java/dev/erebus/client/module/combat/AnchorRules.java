package dev.erebus.client.module.combat;

/** Pure: what Anchor Aura makes of a spot, and when it sets a charged anchor off. Damage is in half hearts. */
final class AnchorRules {
    /** Most ticks a blast that already hurts enough waits for someone still walking into it. */
    static final int WALK_IN = 3;
    /** Ticks a charged anchor waits for someone who has left it, in case they turn round. */
    static final int COME_BACK = 5;
    /** The least damage worth setting off an anchor for that is already paid for. */
    private static final float WORTH_IT = 1f;
    /** How much more damage soon makes a wait worth it. */
    private static final float WALK_IN_GAIN = 2f;

    private AnchorRules() {
    }

    /** What is already at a spot. */
    enum Standing { NONE, EMPTY, CHARGED }

    enum Fire { NOW, HOLD, LEAVE }

    /** A held spam's anchor is down and the player's crosshair is off it: turn to it, wait for them, or leave it. */
    enum Off { TURN, WAIT, LEAVE }

    /** Ticks the spam waits for a crosshair to come back, or for a covered anchor to come into view again. */
    static final int OFF_LIMIT = 3;
    /** Ticks an anchor may take to reach with a hidden turn, all its clicks together. */
    static final int TURN_LIMIT = 20;

    /**
     * What a held spam does about an anchor the crosshair is off.
     *
     * @param inView whether it may turn to the anchor, and there is a view that hits it
     * @param off    ticks in a row there was none, this one included
     * @param turned ticks spent on hidden turns for this anchor so far
     */
    static Off off(boolean inView, int off, int turned) {
        if (inView && turned < TURN_LIMIT) return Off.TURN;
        return off > OFF_LIMIT || inView ? Off.LEAVE : Off.WAIT;
    }

    /**
     * Ticks from now to the click that sets the anchor off: the turn to the spot with its settle, then one for each
     * click before it. A shield takes two, as most are placed crouched.
     *
     * @param turnPerTick the fastest the camera turns, in degrees a tick
     */
    static int clicksIn(double turnDegrees, double turnPerTick, Standing at, boolean shield) {
        // the turn slows down as it lines up, which costs about two ticks however short it is
        int turn = turnDegrees < 1 ? 1 : 2 + (int) Math.ceil(turnDegrees / Math.max(1, turnPerTick));
        int before = switch (at) {
            case NONE -> 2;
            case EMPTY -> 1;
            case CHARGED -> 0;
        };
        return turn + before + (shield ? 2 : 0);
    }

    /**
     * How good a spot is: what it does to them less what it does to us, for the time it takes. The blast after it can't
     * hurt them for half a second anyway, so time counts for less than it would alone. A kill comes before everything.
     */
    static double score(double dealt, double taken, double selfWeight, boolean lethal, int ticks) {
        double worth = dealt - taken * selfWeight;
        double pace = 14.0 / (ticks + 8);
        return (worth > 0 ? worth * pace : worth) + (lethal ? 1000 : 0);
    }

    /**
     * How hard an anchor's blast hits, 0 to 1, read back from its damage before armor. It is also the speed, in blocks a
     * tick, that the blast throws a body with (MC ServerExplosion.java:186-205).
     */
    static double impact(float raw) {
        return raw <= 1 ? 0 : (Math.sqrt(1 + 8 * (raw - 1) / 70.0) - 1) / 2;
    }

    /** Ticks until someone thrown {@code apart} blocks away from us is back within {@code range}. */
    static int walkBack(double apart, double range) {
        return (int) Math.min(20, Math.ceil(Math.max(0, apart - range) / 0.28));
    }

    /** How far a guess at where they'll be in {@code ticks} is to be believed: people turn round. */
    static double trust(int ticks) {
        return Math.max(0.5, Math.min(1, 1 - (ticks - 2) * 0.07));
    }

    /**
     * A charged anchor, right before the click.
     *
     * @param now       damage of a click now, as if nothing had hit them lately
     * @param soon      the same two ticks from now
     * @param freshIn   ticks until a hit counts in full again (0: it does now)
     * @param excess    what a click now adds on top of the last hit; {@code now} when freshIn is 0
     * @param whenFresh damage of a click then
     * @param min       the least that is worth an anchor
     * @param health    their health and absorption
     * @param selfOk    whether we can take the blast as things stand
     * @param held      ticks it has waited so far
     * @param maxHold   the most it may
     */
    record Moment(float now, float soon, int freshIn, float excess, float whenFresh, float min, float health,
                  boolean selfOk, int held, int maxHold) {
    }

    static Fire fire(Moment m) {
        boolean wait = m.held < m.maxHold;
        if (!m.selfOk) return wait ? Fire.HOLD : Fire.LEAVE;
        if (m.maxHold == 0) return Fire.NOW;
        float counts = m.freshIn > 0 ? m.excess : m.now;
        if (counts >= m.health) return Fire.NOW;
        if (m.freshIn > 0) {
            boolean lastGoodMoment = counts >= m.min && m.whenFresh < m.min;
            if (wait && !lastGoodMoment && m.whenFresh > counts) return Fire.HOLD;
        } else if (m.soon - m.now >= WALK_IN_GAIN && (m.now < m.min ? wait : m.held < WALK_IN)) {
            return Fire.HOLD;
        }
        if (counts >= WORTH_IT) return Fire.NOW;
        return m.held < Math.min(COME_BACK, m.maxHold) ? Fire.HOLD : Fire.LEAVE;
    }
}
