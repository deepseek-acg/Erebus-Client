package dev.erebus.client.module.combat.knockbackdelay;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure KnockbackDelay chance, ground/air, cooldown, water and target-boundary rules. */
class KnockbackDelayMathTest {
    @Test
    void chanceBoundariesAreStrict() {
        assertFalse(KnockbackDelayMath.chancePasses(0, 0));
        assertFalse(KnockbackDelayMath.chancePasses(0, 0.999999));
        assertTrue(KnockbackDelayMath.chancePasses(100, 0));
        assertTrue(KnockbackDelayMath.chancePasses(100, 0.999999));
        assertTrue(KnockbackDelayMath.chancePasses(50, 0.4999));
        assertFalse(KnockbackDelayMath.chancePasses(50, 0.5));
        assertFalse(KnockbackDelayMath.chancePasses(25, 0.25));
    }

    @Test
    void groundDelayStartsAtThreeConsecutiveTicks() {
        assertFalse(KnockbackDelayMath.groundDelay(0));
        assertFalse(KnockbackDelayMath.groundDelay(2));
        assertTrue(KnockbackDelayMath.groundDelay(3));
        assertTrue(KnockbackDelayMath.groundDelay(10));
    }

    @Test
    void selectsAirOrGroundDelayAndClamps() {
        assertEquals(200, KnockbackDelayMath.selectDelayMs(2, 200, 100), 1e-9);
        assertEquals(100, KnockbackDelayMath.selectDelayMs(3, 200, 100), 1e-9);
        assertEquals(0, KnockbackDelayMath.selectDelayMs(5, 200, -20), 1e-9);
        assertEquals(2500, KnockbackDelayMath.selectDelayMs(5, 200, 2500), 1e-9);
        assertEquals(3000, KnockbackDelayMath.selectDelayMs(5, 200, 5000), 1e-9);
    }

    @Test
    void targetFieldOfViewIsNinetyDegreesAndRangeIsFiveBlocks() {
        assertTrue(KnockbackDelayMath.nearCrosshair(0, 0));
        assertTrue(KnockbackDelayMath.nearCrosshair(45, 5.0));
        assertFalse(KnockbackDelayMath.nearCrosshair(45.01, 3.0));
        assertFalse(KnockbackDelayMath.nearCrosshair(5.0, 5.01));
        assertFalse(KnockbackDelayMath.nearCrosshair(-1, 3.0));
        assertFalse(KnockbackDelayMath.nearCrosshair(5.0, -1));
        assertFalse(KnockbackDelayMath.nearCrosshair(Double.NaN, 3.0));
    }

    @Test
    void cooldownRequiresMoreThan475MsSinceTheLastDelayedKnockback() {
        long start = 1_000_000_000L;
        assertTrue(KnockbackDelayMath.cooldownElapsed(start, 0, false));
        assertFalse(KnockbackDelayMath.cooldownElapsed(start, start, true));
        assertFalse(KnockbackDelayMath.cooldownElapsed(start + KnockbackDelayMath.COOLDOWN_NANOS, start, true));
        assertTrue(KnockbackDelayMath.cooldownElapsed(start + KnockbackDelayMath.COOLDOWN_NANOS + 1, start, true));
        assertFalse(KnockbackDelayMath.cooldownElapsed(start - 1, start, true));
        assertEquals(475_000_000L, KnockbackDelayMath.COOLDOWN_NANOS);
    }

    @Test
    void attackWindowCoversOneSecondAfterAnUnusedAttack() {
        long hit = 5_000_000_000L;
        assertFalse(KnockbackDelayMath.withinAttackWindow(hit + 1, hit, false));
        assertTrue(KnockbackDelayMath.withinAttackWindow(hit, hit, true));
        assertTrue(KnockbackDelayMath.withinAttackWindow(hit + KnockbackDelayMath.ATTACK_WINDOW_NANOS, hit, true));
        assertFalse(KnockbackDelayMath.withinAttackWindow(hit + KnockbackDelayMath.ATTACK_WINDOW_NANOS + 1, hit, true));
        assertFalse(KnockbackDelayMath.withinAttackWindow(hit - 1, hit, true));
        assertEquals(1_000_000_000L, KnockbackDelayMath.ATTACK_WINDOW_NANOS);
    }

    @Test
    void waterCheckBlocksOnlyWhenEnabledAndInLiquid() {
        assertTrue(KnockbackDelayMath.waterBlocked(true, true));
        assertFalse(KnockbackDelayMath.waterBlocked(false, true));
        assertFalse(KnockbackDelayMath.waterBlocked(true, false));
        assertFalse(KnockbackDelayMath.waterBlocked(false, false));
    }

    @Test
    void onlyYourDamageOnTheAttackedTargetCounts() {
        assertTrue(KnockbackDelayMath.isYourHit(42, 7, 42, 7));
        assertFalse(KnockbackDelayMath.isYourHit(42, 9, 42, 7)); // someone else hit your target
        assertFalse(KnockbackDelayMath.isYourHit(43, 7, 42, 7)); // you damaged a different entity
        assertFalse(KnockbackDelayMath.isYourHit(42, -1, 42, 7)); // damage with no attacker
        assertFalse(KnockbackDelayMath.isYourHit(7, 7, 7, 7)); // you damaged yourself
    }

    @Test
    void millisecondsConvertAndClamp() {
        assertEquals(100_000_000L, KnockbackDelayMath.msToNanos(100));
        assertEquals(0, KnockbackDelayMath.msToNanos(-5));
        assertEquals(0, KnockbackDelayMath.msToNanos(Double.NaN));
        assertEquals(2_500_000_000L, KnockbackDelayMath.msToNanos(2500));
        assertEquals(3_000_000_000L, KnockbackDelayMath.msToNanos(9000));
    }

    @Test
    void holdEndsWhenTheTargetCanBeHurtAgain() {
        // 500 ms immunity less the round trip.
        assertEquals(380, KnockbackDelayMath.hittableAfterMs(120), 1e-9);
        assertEquals(400, KnockbackDelayMath.hittableAfterMs(-1), 1e-9, "unknown ping");
        assertEquals(400, KnockbackDelayMath.hittableAfterMs(Double.NaN), 1e-9, "unknown ping");
        assertEquals(0, KnockbackDelayMath.hittableAfterMs(650), 1e-9, "never negative");
        // With the option on, a long delay is cut there; a short one is kept.
        assertEquals(380, KnockbackDelayMath.effectiveDelayMs(1500, true, 120), 1e-9);
        assertEquals(250, KnockbackDelayMath.effectiveDelayMs(250, true, 120), 1e-9);
        assertEquals(1500, KnockbackDelayMath.effectiveDelayMs(1500, false, 120), 1e-9);
        assertEquals(3000, KnockbackDelayMath.effectiveDelayMs(9000, false, 120), 1e-9, "slider cap");
    }

    @Test
    void onlyNonZeroVelocityCountsAsYourKnockback() {
        assertTrue(KnockbackDelayMath.nonZeroMotion(0.16));
        assertFalse(KnockbackDelayMath.nonZeroMotion(0));
        assertFalse(KnockbackDelayMath.nonZeroMotion(1e-9));
    }

    @Test
    void aHitCountsOnlyOutsideTheTargetsHurtImmunity() {
        long ms = 1_000_000L;
        assertTrue(KnockbackDelayMath.hitCounts(100 * ms, 0, false), "no earlier hit known");
        assertFalse(KnockbackDelayMath.hitCounts(1_300 * ms, 1_000 * ms, true), "300 ms after a counted hit");
        assertFalse(KnockbackDelayMath.hitCounts(1_499 * ms, 1_000 * ms, true));
        assertTrue(KnockbackDelayMath.hitCounts(1_500 * ms, 1_000 * ms, true), "the immunity is over");
    }

    @Test
    void onlyAnotherEntityHurtingYouEndsAHold() {
        assertTrue(KnockbackDelayMath.isHitOnYou(7, 12, 7), "an opponent hit you");
        assertFalse(KnockbackDelayMath.isHitOnYou(7, -1, 7), "fall, fire or poison: no causing entity");
        assertFalse(KnockbackDelayMath.isHitOnYou(7, 7, 7), "you hurt yourself");
        assertFalse(KnockbackDelayMath.isHitOnYou(12, 7, 7), "your hit on someone else");
    }

    @Test
    void theAnswerToAHitIsPendingForAboutOneRoundTrip() {
        long ms = 1_000_000L;
        assertTrue(KnockbackDelayMath.answerPending(1_100 * ms, 1_000 * ms, 120), "100 ms ago at 120 ms ping");
        assertTrue(KnockbackDelayMath.answerPending(1_220 * ms, 1_000 * ms, 120), "ping plus slack");
        assertFalse(KnockbackDelayMath.answerPending(1_221 * ms, 1_000 * ms, 120));
        assertTrue(KnockbackDelayMath.answerPending(1_200 * ms, 1_000 * ms, Double.NaN), "unknown ping: 100 ms");
        assertFalse(KnockbackDelayMath.answerPending(900 * ms, 1_000 * ms, 120), "not in the future");
    }

    @Test
    void anAttackIsChargedElevenSwordTicksAfterASwing() {
        float sword = 12.5f; // attack speed 1.6
        assertEquals(550, KnockbackDelayMath.msUntilCharged(0f, sword), 1e-9, "just swung");
        assertEquals(250, KnockbackDelayMath.msUntilCharged(6f / sword, sword), 1e-9, "6 ticks in: 5 to go");
        assertEquals(50, KnockbackDelayMath.msUntilCharged(10f / sword, sword), 1e-9, "10.5 / 12.5 is not above 0.9");
        assertEquals(0, KnockbackDelayMath.msUntilCharged(11f / sword, sword), 1e-9, "11.5 / 12.5 is");
        assertEquals(0, KnockbackDelayMath.msUntilCharged(1f, sword), 1e-9, "full");
        // A fist (attack speed 4, 5 ticks) needs 5 ticks: 4.5 / 5 is exactly 0.9, which is not above it.
        assertEquals(250, KnockbackDelayMath.msUntilCharged(0f, 5f), 1e-9);
        assertEquals(0, KnockbackDelayMath.msUntilCharged(0f, 0f), 1e-9, "no delay known");
    }
}
