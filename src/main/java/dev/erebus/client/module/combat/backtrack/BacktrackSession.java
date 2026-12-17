package dev.erebus.client.module.combat.backtrack;

/**
 * Pure state machine for Backtrack. It tracks which target is held, the mode that started the hold, and the
 * timestamps for Single-Hit windows and Ping-Adaptive combat. It knows nothing about entities, packets or the queue,
 * so every transition can be tested without Minecraft.
 *
 * @param <T> target identity type; equality decides whether two attacks are on the same target
 */
public final class BacktrackSession<T> {
    public enum Mode { SINGLE_HIT, PING_ADAPTIVE }

    /** What checking an active hold against time, validity and range did. */
    public enum Normalize {
        NONE,
        /** Ended without starting Cooldown (mode switch or Ping-Adaptive end). */
        ENDED_NO_COOLDOWN,
        /** Ended a Single-Hit window and started Cooldown. */
        ENDED_COOLDOWN
    }

    /**
     * What one attack did to the session.
     *
     * @param flushOld  the previous hold's queued packets must be replayed
     * @param started   a hold for the attacked target starts now, with a fresh shadow
     * @param refreshed an active Ping-Adaptive target was attacked again
     * @param heldHit   a Single-Hit follow-up hit ended the window and started Cooldown
     */
    public record AttackResult(boolean flushOld, boolean started, boolean refreshed, boolean heldHit) {
    }

    private T target;
    private Mode activeMode;
    private long holdDeadlineNanos;
    private long lastAttackNanos;
    private long cooldownUntilNanos;

    public T target() {
        return target;
    }

    public boolean active() {
        return target != null;
    }

    public Mode activeMode() {
        return activeMode;
    }

    public long holdDeadlineNanos() {
        return holdDeadlineNanos;
    }

    public long lastAttackNanos() {
        return lastAttackNanos;
    }

    public long cooldownUntilNanos() {
        return cooldownUntilNanos;
    }

    /** Clears all tracking and any remaining Cooldown. */
    public void reset() {
        target = null;
        activeMode = null;
        holdDeadlineNanos = 0;
        lastAttackNanos = 0;
        cooldownUntilNanos = 0;
    }

    /** Clears the active hold, optionally starting Cooldown at {@code nowNanos}. */
    public void clearActive(boolean startCooldown, long nowNanos, double cooldownMs) {
        target = null;
        activeMode = null;
        holdDeadlineNanos = 0;
        lastAttackNanos = 0;
        if (startCooldown) cooldownUntilNanos = nowNanos + BacktrackMath.msToNanos(cooldownMs);
    }

    /**
     * Applies mode switches, deadlines, validity and range to the active hold. The caller flushes or drops the queue
     * when the outcome is not {@link Normalize#NONE}.
     */
    public Normalize normalize(Mode currentMode, long nowNanos, boolean valid, boolean inRange,
                               double cooldownMs, double combatMs) {
        if (target == null) return Normalize.NONE;
        if (activeMode != currentMode) {
            clearActive(false, nowNanos, cooldownMs);
            return Normalize.ENDED_NO_COOLDOWN;
        }
        if (activeMode == Mode.SINGLE_HIT) {
            if (nowNanos >= holdDeadlineNanos || !valid || !inRange) {
                clearActive(true, nowNanos, cooldownMs);
                return Normalize.ENDED_COOLDOWN;
            }
            return Normalize.NONE;
        }
        if (nowNanos - lastAttackNanos >= BacktrackMath.msToNanos(combatMs) || !valid || !inRange) {
            clearActive(false, nowNanos, cooldownMs);
            return Normalize.ENDED_NO_COOLDOWN;
        }
        return Normalize.NONE;
    }

    /**
     * Applies one valid attack. In Single-Hit the first attack starts a window; the next attack on the same target is
     * the held hit and starts Cooldown. In Ping-Adaptive the latest target stays active and each attack refreshes its
     * combat time. Switching targets ends the old hold first.
     */
    public AttackResult attack(T next, Mode currentMode, long nowNanos, double holdMs, double cooldownMs) {
        if (next == null) return new AttackResult(false, false, false, false);
        if (currentMode == Mode.SINGLE_HIT) {
            if (target != null && target.equals(next)) {
                clearActive(true, nowNanos, cooldownMs);
                return new AttackResult(true, false, false, true);
            }
            boolean hadOld = target != null;
            if (hadOld) clearActive(false, nowNanos, cooldownMs);
            if (nowNanos >= cooldownUntilNanos) {
                target = next;
                activeMode = Mode.SINGLE_HIT;
                holdDeadlineNanos = nowNanos + BacktrackMath.msToNanos(holdMs);
                lastAttackNanos = 0;
                return new AttackResult(hadOld, true, false, false);
            }
            return new AttackResult(hadOld, false, false, false);
        }
        if (target != null && target.equals(next)) {
            lastAttackNanos = nowNanos;
            return new AttackResult(false, false, true, false);
        }
        boolean hadOld = target != null;
        if (hadOld) clearActive(false, nowNanos, cooldownMs);
        target = next;
        activeMode = Mode.PING_ADAPTIVE;
        holdDeadlineNanos = 0;
        lastAttackNanos = nowNanos;
        return new AttackResult(hadOld, true, false, false);
    }

    /** Whether ending because the held view is no longer server-hittable must clear the session (Single-Hit only). */
    public boolean onUnsafe(long nowNanos, double cooldownMs) {
        return endSingleIfActive(nowNanos, cooldownMs);
    }

    /** Whether ending for an absolute server correction must clear the session (Single-Hit only). */
    public boolean onCorrection(long nowNanos, double cooldownMs) {
        return endSingleIfActive(nowNanos, cooldownMs);
    }

    private boolean endSingleIfActive(long nowNanos, double cooldownMs) {
        if (target == null || activeMode != Mode.SINGLE_HIT) return false;
        clearActive(true, nowNanos, cooldownMs);
        return true;
    }
}
