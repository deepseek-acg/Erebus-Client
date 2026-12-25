package dev.erebus.client.module.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/** Aim Assist's pull as mouse counts, which are added to the player's own. */
class AimPullTest {
    @Test
    void aTurnThatIsNoNumberNeverReachesTheMouse() {
        AimPull pull = new AimPull();
        assertArrayEquals(new double[]{0, 0}, pull.counts(Double.NaN, 1), 0);
        assertArrayEquals(new double[]{0, 0}, pull.counts(1, Double.NEGATIVE_INFINITY), 0);
    }
}
