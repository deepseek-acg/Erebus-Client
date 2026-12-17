package dev.erebus.client.module.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure: what a use click on a respawn anchor does, as RespawnAnchorBlock decides it. */
class AnchorUseTest {
    @Test
    void glowstoneInTheMainHandChargesUntilFull() {
        for (int c = 0; c < 4; c++) assertEquals(AnchorSequence.AnchorUse.CHARGE, AnchorSequence.AnchorUse.of(true, false, c));
        assertEquals(AnchorSequence.AnchorUse.EXPLODE, AnchorSequence.AnchorUse.of(true, false, 4), "a full anchor goes off even with glowstone");
    }

    @Test
    void anythingElseSetsAChargedAnchorOff() {
        assertEquals(AnchorSequence.AnchorUse.EXPLODE, AnchorSequence.AnchorUse.of(false, false, 1));
        assertEquals(AnchorSequence.AnchorUse.EXPLODE, AnchorSequence.AnchorUse.of(false, false, 4));
        assertEquals(AnchorSequence.AnchorUse.NOTHING, AnchorSequence.AnchorUse.of(false, false, 0), "an empty anchor does nothing");
    }

    @Test
    void offhandGlowstoneChargesInsteadOfDetonating() {
        // the detonate click (empty hand or a safe item) passes to the offhand's glowstone while there's room
        assertEquals(AnchorSequence.AnchorUse.CHARGE, AnchorSequence.AnchorUse.of(false, true, 1));
        assertEquals(AnchorSequence.AnchorUse.CHARGE, AnchorSequence.AnchorUse.of(false, true, 3));
        assertEquals(AnchorSequence.AnchorUse.EXPLODE, AnchorSequence.AnchorUse.of(false, true, 4), "only a full anchor goes off");
    }
}
