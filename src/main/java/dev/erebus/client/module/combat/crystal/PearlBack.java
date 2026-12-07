package dev.erebus.client.module.combat.crystal;

import net.minecraft.world.phys.Vec3;

/**
 * Where the "Switch back to pearl" measure starts, and when the pearl is the answer, as plain state so it can be
 * tested: on the spot the opponent stands when the hit lands, or, for a hit that knocks them up, the first spot they
 * touch down on afterwards.
 *
 * <p>A knock-up's own flight is not the opponent getting away: a crystal's blast throws them several blocks through the
 * air, and counting that made nearly every hit a pearl even though they came down in reach. The count only starts where
 * they next hit the ground, and nothing is counted until they are down. A hit that never lifts them (a shielded hit,
 * netherite's knockback resistance), one that lifts them again before they are down (a second hit, counted from the
 * landing after it), and one whose lift is still up {@link #FALL_MAX} ticks later (they fell off something) keep the
 * spot the hit found them at.
 */
public final class PearlBack {
    /** Ticks a hit's lift has to show as air: a slow round trip for the victim's own move to carry the knock up. */
    public static final int LIFT_WAIT = 15;
    /** Ticks a lift may stay up before the spot they were hit at is the measure's start after all. */
    public static final int FALL_MAX = 40;

    private Vec3 origin;
    private int hitTick;
    /** Seen off the ground since the hit: their next landing is where the measure starts. */
    private boolean airborne;
    private int airSince;
    /** The start is fixed: landed, or given up on. True until there is a hit. */
    private boolean settled = true;

    /**
     * The hit landed on {@code at}, with the body on the ground or not: the measure starts there unless the hit lifts
     * them, in which case it starts where they next land. A new hit starts over.
     */
    public void hit(Vec3 at, boolean onGround, int now) {
        origin = at;
        hitTick = now;
        airborne = !onGround;
        airSince = now;
        settled = false;
    }

    /** One tick of the opponent: the first landing after the hit becomes the measure's start. */
    public void tick(Vec3 at, boolean onGround, int now) {
        if (settled) return;
        if (onGround) {
            if (airborne) {
                origin = at; // down: the count starts here, not where the hit found them
                settled = true;
            } else if (now - hitTick > LIFT_WAIT) {
                settled = true; // never left the ground: they were hit where they stand
            }
            return;
        }
        if (!airborne) {
            airborne = true;
            airSince = now;
        } else if (now - airSince > FALL_MAX) {
            settled = true; // still up long after any knock-up: a fall, not the hit
        }
    }

    /** Whether the start is still to come: nothing has been covered until the lift is back down. */
    boolean waiting(int now) {
        if (settled) return false;
        return airborne || now - hitTick <= LIFT_WAIT;
    }

    /** The spot the measure starts from: the landing, once they have landed. */
    Vec3 origin() {
        return origin;
    }

    /** Whether the measure was recorded within {@code window} ticks of {@code now}: a fight picked up again keeps it. */
    public boolean recent(int now, int window) {
        return origin != null && now - hitTick <= window;
    }

    /**
     * Whether the pearl is the slot to be on: the opponent has got further than {@code beyond} blocks across the ground
     * from where the measure starts, and is that far from {@code me} too (running at you covers ground without getting
     * further away). False while their lift is still up: nothing has been covered until they land. {@code beyond <= 0}
     * is always the pearl, and with nothing recorded to measure the pearl is used as well.
     */
    public boolean moved(Vec3 at, Vec3 me, double beyond, int now) {
        if (beyond <= 0) return true; // 0: always the pearl
        if (origin == null) return true; // nothing recorded: the pearl is used
        if (waiting(now)) return false; // on the way down: the count starts where they land
        double dx = at.x - origin.x;
        double dz = at.z - origin.z;
        if (Math.sqrt(dx * dx + dz * dz) <= beyond) return false;
        double px = at.x - me.x;
        double pz = at.z - me.z;
        return Math.sqrt(px * px + pz * pz) > beyond;
    }

    /** Forgets the fight. */
    public void clear() {
        origin = null;
        hitTick = 0;
        airborne = false;
        airSince = 0;
        settled = true;
    }
}
