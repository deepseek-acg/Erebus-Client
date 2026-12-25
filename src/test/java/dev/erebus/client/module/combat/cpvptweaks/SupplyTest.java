package dev.erebus.client.module.combat.cpvptweaks;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SupplyTest {
    private final Supply supply = new Supply();

    private boolean low(int count, int enough) {
        supply.see(count);
        return supply.low(count, enough);
    }

    @Test
    void aKitThatNeverHadItIsNotLowOnIt() {
        assertFalse(low(0, 2));
        assertFalse(low(1, 2)); // one from the start is this kit's normal
        assertFalse(low(0, 2));
    }

    @Test
    void usingItUpIsRunningLow() {
        assertFalse(low(6, 2));
        assertFalse(low(2, 2));
        assertTrue(low(1, 2));
        assertTrue(low(0, 2));
        assertFalse(low(3, 2)); // picked up again
        assertTrue(low(1, 2));
    }

    @Test
    void zeroTurnsItOff() {
        assertFalse(low(5, 0));
        assertFalse(low(0, 0));
    }

    @Test
    void raisingTheSettingPastWhatYouHadIsNotRunningLow() {
        assertFalse(low(3, 2));
        assertFalse(low(3, 5));
    }

    @Test
    void aNewLifeStartsOver() {
        low(6, 2);
        supply.forget();
        assertFalse(low(0, 2));
    }
}
