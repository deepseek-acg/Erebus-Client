package dev.erebus.client.module.combat;

import dev.erebus.client.module.combat.AnchorRules.Fire;
import dev.erebus.client.module.combat.AnchorRules.Moment;
import dev.erebus.client.module.combat.AnchorRules.Standing;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnchorRulesTest {
    /** Min damage 4, up to 10 ticks of waiting, health 20, nothing waited yet, and a blast that is fine for us. */
    private static Moment moment(float now, float soon, int freshIn, float excess, float whenFresh, int held) {
        return new Moment(now, soon, freshIn, excess, whenFresh, 4, 20, true, held, 10);
    }

    @Test
    void goesOffAtOnceWhenItHurts() {
        assertEquals(Fire.NOW, AnchorRules.fire(moment(8, 8, 0, 8, 8, 0)));
        assertEquals(Fire.NOW, AnchorRules.fire(moment(8, 3, 0, 8, 8, 0)));
    }

    @Test
    void waitsOutTheHurtTime() {
        assertEquals(Fire.HOLD, AnchorRules.fire(moment(8, 8, 5, 0, 8, 0)));
        // leaving by then, but the hit now would still count for enough on top of the last one
        assertEquals(Fire.NOW, AnchorRules.fire(moment(8, 6, 5, 5, 1, 0)));
        // leaving, and a hit now does nothing: they may still turn round
        assertEquals(Fire.HOLD, AnchorRules.fire(moment(8, 6, 5, 0, 1, 0)));
    }

    @Test
    void waitsForSomeoneWalkingIntoIt() {
        assertEquals(Fire.HOLD, AnchorRules.fire(moment(5, 9, 0, 5, 5, 0)));
        assertEquals(Fire.NOW, AnchorRules.fire(moment(5, 9, 0, 5, 5, AnchorRules.WALK_IN)));
        assertEquals(Fire.HOLD, AnchorRules.fire(moment(2, 5, 0, 2, 2, AnchorRules.WALK_IN)));
    }

    @Test
    void aWeakBlastBeatsAWastedAnchor() {
        // the anchor and the glowstone are spent by now: with nothing better coming, take what there is
        assertEquals(Fire.NOW, AnchorRules.fire(moment(2, 1, 0, 2, 2, 0)));
        assertEquals(Fire.NOW, AnchorRules.fire(moment(3, 0, 4, 2, 0, 0)));
    }

    @Test
    void givesUpOnSomeoneWhoLeft() {
        assertEquals(Fire.HOLD, AnchorRules.fire(moment(0, 0, 0, 0, 0, 0)));
        assertEquals(Fire.LEAVE, AnchorRules.fire(moment(0, 0, 0, 0, 0, AnchorRules.COME_BACK)));
        assertEquals(Fire.NOW, AnchorRules.fire(moment(3, 3, 0, 3, 3, 10)));
    }

    @Test
    void neverWaitsWithAKill() {
        assertEquals(Fire.NOW, AnchorRules.fire(moment(20, 30, 0, 20, 20, 0)));
        assertEquals(Fire.NOW, AnchorRules.fire(moment(30, 30, 5, 21, 30, 0)));
    }

    @Test
    void holdsABlastThatIsTooMuchForUs() {
        assertEquals(Fire.HOLD, AnchorRules.fire(new Moment(8, 8, 0, 8, 8, 4, 20, false, 0, 10)));
        assertEquals(Fire.LEAVE, AnchorRules.fire(new Moment(8, 8, 0, 8, 8, 4, 20, false, 10, 10)));
    }

    @Test
    void withNoHoldItGoesOffStraightAway() {
        assertEquals(Fire.NOW, AnchorRules.fire(new Moment(1, 9, 5, 0, 9, 4, 20, true, 0, 0)));
        assertEquals(Fire.LEAVE, AnchorRules.fire(new Moment(8, 8, 0, 8, 8, 4, 20, false, 0, 0)));
    }

    @Test
    void anAnchorAlreadyThereIsQuicker() {
        int fresh = AnchorRules.clicksIn(20, 45, Standing.NONE, true);
        int empty = AnchorRules.clicksIn(20, 45, Standing.EMPTY, true);
        int charged = AnchorRules.clicksIn(20, 45, Standing.CHARGED, true);
        assertTrue(fresh > empty && empty > charged);
        assertTrue(AnchorRules.clicksIn(120, 45, Standing.NONE, false)
                > AnchorRules.clicksIn(10, 45, Standing.NONE, false));
    }

    @Test
    void aSlowSpotIsWorthLess() {
        assertTrue(AnchorRules.score(8, 0, 0.5, false, 4) > AnchorRules.score(8, 0, 0.5, false, 9));
        assertTrue(AnchorRules.score(8, 0, 0.5, false, 4) > AnchorRules.score(9, 6, 0.5, false, 4));
        // the same blast is worth less when they have to walk back into range after it
        assertTrue(AnchorRules.score(8, 0, 0.5, false, 4)
                > AnchorRules.score(8, 0, 0.5, false, 4 + AnchorRules.walkBack(9, 6)));
        // a kill beats anything else, however slow
        assertTrue(AnchorRules.score(8, 6, 1, true, 15) > AnchorRules.score(30, 0, 1, false, 2));
    }

    @Test
    void readsThePushOffTheDamage() {
        for (double impact : new double[]{0.1, 0.45, 0.8, 1}) {
            float raw = (float) ((impact * impact + impact) / 2 * 7 * 10 + 1);
            assertEquals(impact, AnchorRules.impact(raw), 1e-4);
        }
        assertEquals(0, AnchorRules.impact(0), 1e-9);
    }

    @Test
    void walkingBackTakesTime() {
        assertEquals(0, AnchorRules.walkBack(5, 6));
        assertTrue(AnchorRules.walkBack(8, 6) > AnchorRules.walkBack(7, 6));
        assertTrue(AnchorRules.walkBack(40, 6) <= 20);
    }

    @Test
    void aFarPredictionIsTrustedLess() {
        assertEquals(1, AnchorRules.trust(1), 1e-9);
        assertTrue(AnchorRules.trust(8) < AnchorRules.trust(3));
        assertTrue(AnchorRules.trust(60) >= 0.5);
    }

    /** A held spam's anchor that slipped out from under the crosshair. */
    @Test
    void turnsToAnAnchorItCanSee() {
        assertEquals(AnchorRules.Off.TURN, AnchorRules.off(true, 0, 0));
        assertEquals(AnchorRules.Off.TURN, AnchorRules.off(true, AnchorRules.OFF_LIMIT + 1, 5));
        assertEquals(AnchorRules.Off.LEAVE, AnchorRules.off(true, 0, AnchorRules.TURN_LIMIT));
    }

    @Test
    void waitsAMomentForOneItCannot() {
        assertEquals(AnchorRules.Off.WAIT, AnchorRules.off(false, 1, 0));
        assertEquals(AnchorRules.Off.WAIT, AnchorRules.off(false, AnchorRules.OFF_LIMIT, 0));
        assertEquals(AnchorRules.Off.LEAVE, AnchorRules.off(false, AnchorRules.OFF_LIMIT + 1, 0));
    }
}
