package dev.erebus.client.module.movement;

/**
 * Whether the player is going for a hit, which {@link AutoClutch} stands aside for. A mace or a spear dive is aimed
 * with the camera, and turning it down to a bucket throws the hit away, so a fall that is still being fought is left
 * to the player. A swing that hits nothing is a miss: the dive is over and the fall is the clutch's again.
 *
 * <p>Kept apart from the module, and without a game, so it is tested.
 */
public final class DiveHold {
    /**
     * Ticks a click with someone under the crosshair keeps the clutch off: the hit goes out on the server a ping later,
     * and the smash that lands resets the fall only after that.
     */
    public static final int HIT_MEMORY = 15;
    /**
     * How long a mace or a spear held on someone keeps it off with no click at all. A dive clicks well within it; past
     * it the player is only falling with a weapon in hand, and the fall is worth saving.
     */
    public static final int ATTEMPT_MEMORY = 20;

    private DiveHold() {
    }

    /**
     * What the player did about hitting, carried from tick to tick.
     *
     * @param hit     ticks left of a click that had someone under the crosshair
     * @param attempt ticks left of a mace or spear being held on someone, -1 when there is no such aim
     * @param missed  the last click had nothing under the crosshair: the attempt is over for this fall
     */
    public record Hold(int hit, int attempt, boolean missed) {
        /** Nothing done yet, on the ground. */
        public static final Hold NONE = new Hold(0, -1, false);
    }

    /**
     * One tick of the hold.
     *
     * @param airborne whether the player is off the ground
     * @param inView   whether an opponent is in front of the crosshair, in a dive's aim
     * @param clicked  whether an attack click went out this tick, the player's own or one a module made for them
     * @param hit      whether that click had someone to hit: under the crosshair, or in the aim cone. A click is only a
     *                 miss when there was neither, since a click is read a tick after the press and an aim that moved a
     *                 little must not hand a dive that is still going to the clutch
     * @param weapon   whether the player is armed for a fight: a melee weapon in hand, or a mace or spear in the hotbar
     */
    public static Hold next(Hold prev, boolean airborne, boolean inView, boolean clicked, boolean hit, boolean weapon) {
        if (!airborne) return Hold.NONE;
        boolean missed = prev.missed();
        int hold = Math.max(0, prev.hit() - 1);
        if (clicked) {
            missed = !hit;
            hold = hit ? HIT_MEMORY : 0;
        }
        int attempt;
        if (weapon && inView) {
            // started (or still going): counted down to 0 and left there, so one aim can't hold the clutch off forever
            attempt = prev.attempt() > 0 ? prev.attempt() - 1 : prev.attempt() == 0 ? 0 : ATTEMPT_MEMORY;
            // a click is the player still at it: the fall stays theirs for another stretch of the dive
            if (clicked && hit) attempt = ATTEMPT_MEMORY;
        } else {
            attempt = -1;
        }
        return new Hold(hold, attempt, missed);
    }

    /**
     * Whether the player is going for a hit right now, so the clutch must not take the hands or the camera. The attack
     * key held with someone in the aim counts whatever the last swing did: that is a new attempt.
     */
    public static boolean attacking(Hold h, boolean keyDown, boolean inView) {
        if (keyDown && inView) return true;
        if (h.missed()) return false;
        return h.hit() > 0 || h.attempt() > 0;
    }

    /** What a tick of steering in the air adds to the sideways speed (Player.getFlyingSpeed, sprinting). */
    private static final double AIR_PUSH = 0.026;
    /** How much of the sideways speed a tick in the air keeps. */
    private static final double AIR_KEEP = 0.91;
    /** How far to the side a hit still reaches: an attack's 3 blocks. */
    private static final double STRIKE = 3;

    /** How far to the side steering can take a fall in this many ticks, on top of where it is going. */
    public static double steer(int ticks) {
        double speed = 0, way = 0;
        for (int i = 0; i < ticks; i++) {
            speed += AIR_PUSH;
            way += speed;
            speed *= AIR_KEEP;
        }
        return way;
    }

    /**
     * Whether a fall can still be brought down on someone: {@code side} is how far they are to the side of where it
     * comes level with them, {@code ticks} from now. Where the player looks says nothing about it: high over someone
     * after a smash or a caught pearl they have not turned to them yet.
     */
    public static boolean within(double side, int ticks) {
        return ticks > 0 && side <= steer(ticks) + STRIKE;
    }

    /** How far ahead an opponent can be and still be what a dive is going for. */
    private static final double LOOK = 10;
    /** The same in ticks of the fall, with the mace or the spear out: past what the quickest catch needs. */
    private static final double LOOK_TICKS = 16;

    /**
     * How far ahead someone in the crosshair's cone counts as a dive, for a fall this fast (blocks a tick, down is
     * positive). A long fall covers the ten blocks in three or four ticks, so the catch took the camera while the dive
     * was still on its way down to them. Only with the weapon out: one in the hotbar may not be meant for them.
     */
    public static double look(double falling, boolean weaponOut) {
        return weaponOut ? Math.max(LOOK, falling * LOOK_TICKS) : LOOK;
    }

    /** Ticks a catch needs besides its turn: for the slot key, a late frame, and a crouch the server has to hear of. */
    public static final int CLICK_SPARE = 3;

    /**
     * How many more ticks a catch can wait when the player may still dive on someone: until the turn to it, taking
     * {@code turn} ticks, and {@link #CLICK_SPARE} are all that is left before its click. 0 is now. Never later than
     * that, so waiting does not cost the save.
     */
    public static int spare(int clickIn, int turn) {
        return Math.max(0, clickIn - turn - CLICK_SPARE);
    }
}
