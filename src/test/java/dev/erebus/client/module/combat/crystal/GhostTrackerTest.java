package dev.erebus.client.module.combat.crystal;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: Crystal optimizer's ghost bookkeeping. */
class GhostTrackerTest {
    static final BlockPos BASE = new BlockPos(10, 64, 10);
    static final Vec3 POS = new Vec3(10.5, 65, 10.5);

    @Test
    void confirmedByServer() {
        GhostTracker g = new GhostTracker();
        g.removed(7, UUID.randomUUID(), POS, BASE, 100);
        assertNotNull(g.pendingAt(BASE));
        assertEquals(3, g.serverRemoved(7, 103));
        assertNull(g.pendingAt(BASE));
        assertEquals(-1, g.serverRemoved(7, 104));
    }

    @Test
    void expiry() {
        GhostTracker g = new GhostTracker();
        g.removed(1, UUID.randomUUID(), POS, BASE, 100);
        g.removed(2, UUID.randomUUID(), POS, BASE.east(3), 102);
        assertTrue(g.expired(105, 5).isEmpty());
        assertEquals(1, g.expired(106, 5).size());
        assertEquals(1, g.expired(108, 5).get(0).id());
        assertEquals(2, g.expired(108, 5).get(1).id());
    }

    @Test
    void restoreThenSecondGhost() {
        GhostTracker g = new GhostTracker();
        UUID u = UUID.randomUUID();
        g.removed(5, u, POS, BASE, 100);
        assertFalse(g.pendingAt(BASE).restoredOnce());
        g.markRestored(5);
        // back in the world: no longer an unconfirmed removal
        assertNull(g.pendingAt(BASE));
        assertTrue(g.expired(200, 5).isEmpty());
        g.removed(5, u, POS, BASE, 120);
        assertTrue(g.pendingAt(BASE).restoredOnce());
        assertEquals(1, g.strikes(130, 200));
        g.abandon(5, 130);
        assertNull(g.pendingAt(BASE));
        assertEquals(1, g.phantoms(130).size());
        assertEquals(PlaceRules.crystalBox(BASE), g.phantoms(229).get(0));
        assertTrue(g.phantoms(230).isEmpty());
        // a restore and an abandon: two strikes; a second crystal's restore makes three
        assertEquals(2, g.strikes(130, 200));
        g.removed(6, UUID.randomUUID(), POS, BASE.west(2), 140);
        g.markRestored(6);
        assertEquals(3, g.strikes(150, 200));
        assertEquals(0, g.strikes(500, 200));
    }

    @Test
    void spawnConfirms() {
        GhostTracker g = new GhostTracker();
        g.removed(3, UUID.randomUUID(), POS, BASE, 100);
        g.spawnedOn(BASE.above());
        assertNotNull(g.pendingAt(BASE));
        g.spawnedOn(BASE);
        assertNull(g.pendingAt(BASE));
    }

    @Test
    void expiryDecision() {
        GhostTracker.Pending first = new GhostTracker.Pending(1, UUID.randomUUID(), POS, BASE, 100, false);
        GhostTracker.Pending again = new GhostTracker.Pending(2, UUID.randomUUID(), POS, BASE, 100, true);
        assertEquals(GhostTracker.Expiry.RESTORE, GhostTracker.expiry(first, false));
        assertEquals(GhostTracker.Expiry.ABANDON, GhostTracker.expiry(again, false), "put back before: left hidden");
        assertEquals(GhostTracker.Expiry.ANSWERED, GhostTracker.expiry(first, true), "a crystal on its base answers it");
        assertEquals(GhostTracker.Expiry.ANSWERED, GhostTracker.expiry(again, true));
    }

    /** The place after a break can land after the spot was let go of: a crystal on the base is an answer, not a ghost. */
    @Test
    void newCrystalAnswersAnOverdueGhost() {
        GhostTracker g = new GhostTracker();
        g.removed(9, UUID.randomUUID(), POS, BASE, 100);
        assertEquals(1, g.expired(120, 10).size());
        g.spawnedOn(BASE);
        assertTrue(g.expired(120, 10).isEmpty());
        assertEquals(0, g.strikes(120, 200), "no strike for a break that landed");
        assertTrue(g.phantoms(120).isEmpty(), "no phantom box on a base that works");
    }

    /** At ping, a place can stay in flight past the smoothed timeout: the old ghost on that base must keep waiting. */
    @Test
    void overdueGhostOnTheBaseBeingReplacedWaitsForThePlace() {
        GhostTracker.Pending p = new GhostTracker.Pending(1, UUID.randomUUID(), POS, BASE, 100, false);
        assertTrue(GhostTracker.waitsForPlace(p, BASE, true));
        assertFalse(GhostTracker.waitsForPlace(p, BASE, false), "no place in flight: normal expiry");
        assertFalse(GhostTracker.waitsForPlace(p, BASE.east(2), true), "another base: normal expiry");
        assertFalse(GhostTracker.waitsForPlace(p, null, true));
        assertFalse(GhostTracker.waitsForPlace(null, BASE, true));
        // the base is compared by position, not by instance
        assertTrue(GhostTracker.waitsForPlace(p, new BlockPos(10, 64, 10), true));
    }

    @Test
    void resolvedAndClear() {
        GhostTracker g = new GhostTracker();
        g.removed(3, UUID.randomUUID(), POS, BASE, 100);
        g.resolved(3);
        assertNull(g.pendingAt(BASE));
        g.removed(4, UUID.randomUUID(), POS, BASE, 100);
        g.clear();
        assertTrue(g.all().isEmpty());
    }
}
