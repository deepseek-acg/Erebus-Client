package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Giving a slot back after a module was switched off from a menu. */
class SlotReturnTest {
    private final SlotReturn slots = new SlotReturn();

    @Test
    void comesBackOnceWhenTheMenuCloses() {
        slots.owe(0, 4);
        assertEquals(-1, slots.due(true, 4));
        assertEquals(-1, slots.due(true, 4));
        assertEquals(0, slots.due(false, 4));
        assertEquals(-1, slots.due(false, 4));
    }

    @Test
    void aSlotPickedMeanwhileStays() {
        slots.owe(0, 4);
        assertEquals(-1, slots.due(true, 6));
        assertEquals(-1, slots.due(false, 4), "given up for good, even if the old slot is picked again");
    }

    @Test
    void leavingTheWorldForgetsIt() {
        slots.owe(0, 4);
        assertEquals(-1, slots.due(false, -1));
        assertEquals(-1, slots.due(false, 4));
    }

    @Test
    void nothingOwedNothingPicked() {
        assertEquals(-1, slots.due(false, 0));
    }
}
