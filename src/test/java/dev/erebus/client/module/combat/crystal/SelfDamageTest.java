package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure: a target with Thorns gets a small self-damage allowance, and a killing blast is still refused. */
class SelfDamageTest {
    private static Rules rules(float maxSelf, boolean antiSuicide, float margin) {
        return new Rules(6f, maxSelf, antiSuicide, margin, false, 0f, 90.0, false, true, 0,
                180.0, 180.0, false, 2f, -1f, 0);
    }

    @Test
    void thornsAllowsOneMoreHeartOfSelfDamage() {
        Rules r = rules(10f, true, 2f);
        assertEquals(Reject.SELF_DAMAGE, SelfDamage.check(10.5f, 20f, r, false));
        assertEquals(Reject.NONE, SelfDamage.check(10.5f, 20f, r, true));
        assertEquals(Reject.SELF_DAMAGE, SelfDamage.check(12.5f, 20f, r, true));
    }

    @Test
    void thornsRelaxesTheSafetyMarginByOneHalfHeart() {
        Rules r = rules(10f, true, 2f);
        assertEquals(Reject.COULD_KILL_YOU, SelfDamage.check(8f, 10f, r, false));
        assertEquals(Reject.NONE, SelfDamage.check(8f, 10f, r, true));
        assertEquals(Reject.COULD_KILL_YOU, SelfDamage.check(9.5f, 10f, r, true));
    }

    @Test
    void thornsNeverAcceptsAKillingBlast() {
        Rules r = rules(10f, true, 2f);
        assertEquals(Reject.COULD_KILL_YOU, SelfDamage.check(10f, 10f, r, true));
        assertEquals(Reject.COULD_KILL_YOU, SelfDamage.check(12f, 10f, r, true));
        assertEquals(Reject.COULD_KILL_YOU, SelfDamage.check(20f, 20f, r, true));
        // with no safety margin at all, Thorns cannot lower it below zero
        Rules noMargin = rules(10f, true, 0f);
        assertEquals(Reject.COULD_KILL_YOU, SelfDamage.check(10f, 10f, noMargin, true));
        assertEquals(Reject.NONE, SelfDamage.check(9.5f, 10f, noMargin, true));
    }

    @Test
    void zeroMaxSelfDamageStaysZero() {
        Rules r = rules(0f, false, 0f);
        assertEquals(Reject.SELF_DAMAGE, SelfDamage.check(1f, 20f, r, true));
        assertEquals(Reject.NONE, SelfDamage.check(0f, 20f, r, true));
    }

    @Test
    void nonThornsAndVoidChecksAreUnchanged() {
        Rules r = rules(10f, true, 2f);
        assertEquals(Reject.NONE, SelfDamage.check(7f, 10f, r, false));
        assertEquals(Reject.COULD_KILL_YOU, SelfDamage.check(8f, 10f, r, false));
        assertEquals(Reject.SELF_DAMAGE, SelfDamage.check(10.5f, 20f, r, false));
        assertEquals(Reject.VOID, SelfDamage.check(Float.POSITIVE_INFINITY, 20f, r, true));
        assertEquals(Reject.VOID, SelfDamage.check(Float.NaN, 20f, r, true));
    }
}
