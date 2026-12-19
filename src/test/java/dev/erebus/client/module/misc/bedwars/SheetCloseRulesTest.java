package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SheetCloseRulesTest {
    @Test
    void closesOnFireballThreat() {
        assertTrue(SheetCloseRules.shouldClose(true, false, false));
    }

    @Test
    void closesOnVoidFall() {
        assertTrue(SheetCloseRules.shouldClose(false, true, false));
    }

    @Test
    void closesWhenModuleOff() {
        assertTrue(SheetCloseRules.shouldClose(false, false, true));
    }

    @Test
    void staysOtherwise() {
        assertFalse(SheetCloseRules.shouldClose(false, false, false));
    }
}
