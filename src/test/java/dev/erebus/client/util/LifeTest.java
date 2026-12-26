package dev.erebus.client.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LifeTest {
    @Test
    void aNewPlayerIsReportedOnce() {
        Life life = new Life();
        Object first = new Object(), second = new Object();
        assertTrue(life.renewed(first));
        assertFalse(life.renewed(first));
        assertTrue(life.renewed(second), "a respawn");
        assertFalse(life.renewed(second));
    }

    @Test
    void noPlayerIsNotANewLife() {
        Life life = new Life();
        Object player = new Object();
        life.renewed(player);
        assertFalse(life.renewed(null), "nothing to start over between worlds");
        assertFalse(life.renewed(player), "the same player again");
    }

    @Test
    void eachWatcherSeesTheChangeItself() {
        Object player = new Object();
        Life one = new Life(), other = new Life();
        assertTrue(one.renewed(player));
        assertTrue(other.renewed(player));
    }
}
