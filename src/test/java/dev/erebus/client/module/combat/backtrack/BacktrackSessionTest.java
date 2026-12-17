package dev.erebus.client.module.combat.backtrack;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure Backtrack state machine: Single-Hit windows/cooldown and Ping-Adaptive combat tracking. */
class BacktrackSessionTest {
    private static final long MS = 1_000_000L;
    private static final double HOLD = 150;
    private static final double COOLDOWN = 250;
    private static final double COMBAT = 1000;

    private final BacktrackSession<String> session = new BacktrackSession<>();

    @Test
    void singleHitOpensWindowThenNextHitStartsCooldown() {
        BacktrackSession.AttackResult first = session.attack("a", BacktrackSession.Mode.SINGLE_HIT, 0, HOLD, COOLDOWN);
        assertTrue(first.started());
        assertFalse(first.flushOld());
        assertFalse(first.heldHit());
        assertEquals("a", session.target());
        assertEquals(150 * MS, session.holdDeadlineNanos());

        BacktrackSession.AttackResult second = session.attack("a", BacktrackSession.Mode.SINGLE_HIT, 100 * MS,
                HOLD, COOLDOWN);
        assertTrue(second.heldHit());
        assertTrue(second.flushOld());
        assertFalse(second.started());
        assertFalse(session.active());
        assertEquals(350 * MS, session.cooldownUntilNanos());

        BacktrackSession.AttackResult duringCooldown = session.attack("a", BacktrackSession.Mode.SINGLE_HIT,
                300 * MS, HOLD, COOLDOWN);
        assertFalse(duringCooldown.started());
        assertFalse(duringCooldown.flushOld());
        assertFalse(session.active());

        BacktrackSession.AttackResult ready = session.attack("a", BacktrackSession.Mode.SINGLE_HIT, 350 * MS,
                HOLD, COOLDOWN);
        assertTrue(ready.started());
        assertEquals("a", session.target());
    }

    @Test
    void singleHitTimeoutEndsWindowAndStartsCooldown() {
        session.attack("a", BacktrackSession.Mode.SINGLE_HIT, 0, HOLD, COOLDOWN);
        assertEquals(BacktrackSession.Normalize.NONE,
                session.normalize(BacktrackSession.Mode.SINGLE_HIT, 149 * MS, true, true, COOLDOWN, COMBAT));
        assertTrue(session.active());

        assertEquals(BacktrackSession.Normalize.ENDED_COOLDOWN,
                session.normalize(BacktrackSession.Mode.SINGLE_HIT, 150 * MS, true, true, COOLDOWN, COMBAT));
        assertFalse(session.active());
        assertEquals(400 * MS, session.cooldownUntilNanos());
    }

    @Test
    void singleHitLossOrRangeEndsWindowAndStartsCooldown() {
        session.attack("a", BacktrackSession.Mode.SINGLE_HIT, 0, HOLD, COOLDOWN);
        assertEquals(BacktrackSession.Normalize.ENDED_COOLDOWN,
                session.normalize(BacktrackSession.Mode.SINGLE_HIT, 50 * MS, false, true, COOLDOWN, COMBAT));
        assertFalse(session.active());
        assertEquals(300 * MS, session.cooldownUntilNanos());

        session.reset();
        session.attack("a", BacktrackSession.Mode.SINGLE_HIT, 100 * MS, HOLD, COOLDOWN);
        assertEquals(BacktrackSession.Normalize.ENDED_COOLDOWN,
                session.normalize(BacktrackSession.Mode.SINGLE_HIT, 150 * MS, true, false, COOLDOWN, COMBAT));
        assertFalse(session.active());
        assertEquals(400 * MS, session.cooldownUntilNanos());
    }

    @Test
    void singleHitSwitchFlushesOldAndStartsNewTarget() {
        session.attack("a", BacktrackSession.Mode.SINGLE_HIT, 0, HOLD, COOLDOWN);
        BacktrackSession.AttackResult switched = session.attack("b", BacktrackSession.Mode.SINGLE_HIT, 50 * MS,
                HOLD, COOLDOWN);
        assertTrue(switched.flushOld());
        assertTrue(switched.started());
        assertFalse(switched.heldHit());
        assertEquals("b", session.target());
        assertEquals(200 * MS, session.holdDeadlineNanos());
    }

    @Test
    void singleHitModeSwitchEndsWithoutCooldown() {
        session.attack("a", BacktrackSession.Mode.SINGLE_HIT, 0, HOLD, COOLDOWN);
        assertEquals(BacktrackSession.Normalize.ENDED_NO_COOLDOWN,
                session.normalize(BacktrackSession.Mode.PING_ADAPTIVE, 50 * MS, true, true, COOLDOWN, COMBAT));
        assertFalse(session.active());
        assertEquals(0, session.cooldownUntilNanos());
    }

    @Test
    void singleHitUnsafeAndCorrectionStartCooldown() {
        session.attack("a", BacktrackSession.Mode.SINGLE_HIT, 0, HOLD, COOLDOWN);
        assertTrue(session.onUnsafe(50 * MS, COOLDOWN));
        assertFalse(session.active());
        assertEquals(300 * MS, session.cooldownUntilNanos());

        session.reset();
        session.attack("a", BacktrackSession.Mode.SINGLE_HIT, 100 * MS, HOLD, COOLDOWN);
        assertTrue(session.onCorrection(160 * MS, COOLDOWN));
        assertFalse(session.active());
        assertEquals(410 * MS, session.cooldownUntilNanos());
    }

    @Test
    void pingAdaptiveStartsRefreshesAndSwitchesTarget() {
        BacktrackSession.AttackResult started = session.attack("a", BacktrackSession.Mode.PING_ADAPTIVE, 0,
                HOLD, COOLDOWN);
        assertTrue(started.started());
        assertFalse(started.flushOld());
        assertEquals("a", session.target());
        assertEquals(BacktrackSession.Mode.PING_ADAPTIVE, session.activeMode());

        BacktrackSession.AttackResult refreshed = session.attack("a", BacktrackSession.Mode.PING_ADAPTIVE, 500 * MS,
                HOLD, COOLDOWN);
        assertTrue(refreshed.refreshed());
        assertFalse(refreshed.started());
        assertEquals(500 * MS, session.lastAttackNanos());

        BacktrackSession.AttackResult switched = session.attack("b", BacktrackSession.Mode.PING_ADAPTIVE, 600 * MS,
                HOLD, COOLDOWN);
        assertTrue(switched.flushOld());
        assertTrue(switched.started());
        assertEquals("b", session.target());
        assertEquals(600 * MS, session.lastAttackNanos());
        assertEquals(0, session.cooldownUntilNanos());
    }

    @Test
    void pingAdaptiveExpiresAfterCombatTimeWithoutCooldown() {
        session.attack("a", BacktrackSession.Mode.PING_ADAPTIVE, 0, HOLD, COOLDOWN);
        assertEquals(BacktrackSession.Normalize.NONE,
                session.normalize(BacktrackSession.Mode.PING_ADAPTIVE, 999 * MS, true, true, COOLDOWN, COMBAT));
        assertTrue(session.active());

        assertEquals(BacktrackSession.Normalize.ENDED_NO_COOLDOWN,
                session.normalize(BacktrackSession.Mode.PING_ADAPTIVE, 1000 * MS, true, true, COOLDOWN, COMBAT));
        assertFalse(session.active());
        assertEquals(0, session.cooldownUntilNanos());
    }

    @Test
    void pingAdaptiveLossOrRangeEndsWithoutCooldown() {
        session.attack("a", BacktrackSession.Mode.PING_ADAPTIVE, 0, HOLD, COOLDOWN);
        assertEquals(BacktrackSession.Normalize.ENDED_NO_COOLDOWN,
                session.normalize(BacktrackSession.Mode.PING_ADAPTIVE, 100 * MS, false, true, COOLDOWN, COMBAT));
        assertFalse(session.active());
        assertEquals(0, session.cooldownUntilNanos());

        session.reset();
        session.attack("a", BacktrackSession.Mode.PING_ADAPTIVE, 100 * MS, HOLD, COOLDOWN);
        assertEquals(BacktrackSession.Normalize.ENDED_NO_COOLDOWN,
                session.normalize(BacktrackSession.Mode.PING_ADAPTIVE, 150 * MS, true, false, COOLDOWN, COMBAT));
        assertFalse(session.active());
        assertEquals(0, session.cooldownUntilNanos());
    }

    @Test
    void pingAdaptiveUnsafeAndCorrectionKeepTargetActive() {
        session.attack("a", BacktrackSession.Mode.PING_ADAPTIVE, 0, HOLD, COOLDOWN);
        assertFalse(session.onUnsafe(50 * MS, COOLDOWN));
        assertTrue(session.active());
        assertEquals("a", session.target());
        assertFalse(session.onCorrection(60 * MS, COOLDOWN));
        assertTrue(session.active());
        assertEquals("a", session.target());
        assertEquals(0, session.lastAttackNanos());
    }

    @Test
    void resetClearsTargetCooldownAndMode() {
        session.attack("a", BacktrackSession.Mode.SINGLE_HIT, 0, HOLD, COOLDOWN);
        session.attack("a", BacktrackSession.Mode.SINGLE_HIT, 50 * MS, HOLD, COOLDOWN);
        assertFalse(session.active());
        assertTrue(session.cooldownUntilNanos() > 0);
        session.reset();
        assertNull(session.target());
        assertFalse(session.active());
        assertNull(session.activeMode());
        assertEquals(0, session.cooldownUntilNanos());
        assertTrue(session.attack("b", BacktrackSession.Mode.SINGLE_HIT, 50 * MS, HOLD, COOLDOWN).started());
    }
}
