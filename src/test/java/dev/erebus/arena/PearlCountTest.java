package dev.erebus.arena;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure: what the line about a fighter's choosing adds up. */
class PearlCountTest {
    private final PearlCount count = new PearlCount();

    @Test
    void theLineHasAFixedForm() {
        count.tick(true, 3_000_000);
        count.tick(true, 1_000_000);
        count.tick(false, 40_000);
        count.tick(false, 0);
        count.begun();
        count.begun();
        count.thrown();
        assertEquals("pearls match=7 fighter=pearl-down ticks=4 asked=50.0% begun=2 thrown=1 avgms=1.010 "
                + "askedms=2.000 worstms=3.000", count.line(7, "pearl-down"));
    }

    @Test
    void aMatchWithoutATickIsAllZeros() {
        assertEquals("pearls match=0 fighter=pearl ticks=0 asked=0.0% begun=0 thrown=0 avgms=0.000 askedms=0.000 "
                + "worstms=0.000", count.line(0, "pearl"));
    }
}
