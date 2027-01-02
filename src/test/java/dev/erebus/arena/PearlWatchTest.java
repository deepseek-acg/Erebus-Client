package dev.erebus.arena;

import dev.erebus.arena.PearlSummary.Line;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: which pearl was thrown for what, and what is put down to it. Player 0 throws, 1 is the opponent. */
class PearlWatchTest {
    private static final Vec3 SPOT = new Vec3(3, 76, 4);
    private final PearlWatch watch = new PearlWatch();

    private List<Line> lines() {
        return watch.lines(5, 0, "a", "pearl");
    }

    private PearlSummary.Row only() {
        assertEquals(1, lines().size());
        return lines().getFirst().pearl();
    }

    private void ticks(int n) {
        for (int i = 0; i < n; i++) watch.tick();
    }

    /** Pearl 9, announced, thrown and landed right away. */
    private void land() {
        watch.announced(0, "shield", SPOT);
        watch.thrown(0, 9);
        watch.landed(9, 2, SPOT, "block");
    }

    @Test
    void aLandingIsComparedWithThePlan() {
        watch.announced(0, "shield", SPOT);
        watch.thrown(0, 9);
        ticks(2);
        watch.landed(9, 2, SPOT.add(0, 0, 0.5), "opponent");
        assertEquals(new Line(5, "a", "pearl", true, new PearlSummary.Row("shield", 2, 0.5, "opponent", 0, 0, 0)),
                lines().getFirst());
    }

    @Test
    void theAnnouncementMayComeJustAfterThePearl() {
        watch.thrown(0, 9);
        ticks(1);
        watch.announced(0, "close", SPOT);
        assertEquals("close", only().why());
    }

    @Test
    void anAnnouncementWithoutAPearlIsNoPearlAndNotTheNextOnes() {
        watch.announced(0, "down", SPOT);
        ticks(20);
        assertTrue(lines().isEmpty());
        watch.thrown(0, 9);
        watch.announced(0, "close", SPOT);
        assertEquals("close", only().why());
    }

    @Test
    void aPearlStillInTheAirHasNotLanded() {
        watch.announced(0, "close", SPOT);
        watch.thrown(0, 9);
        ticks(5);
        assertFalse(lines().getFirst().landed());
    }

    @Test
    void theLandingsOwnDamageIsItsCostAlone() {
        land();
        watch.landingCost(0, 3.4f);
        watch.hurt(0, 1, 5);
        assertEquals(3.4f, only().cost());
        assertEquals(5, only().taken());
    }

    @Test
    void aLandingsCostIsThatOfThePearlThatJustLanded() {
        watch.announced(0, "close", SPOT);
        watch.thrown(0, 9);
        ticks(20);
        watch.announced(0, "down", SPOT);
        watch.thrown(0, 10);
        watch.landed(10, 1, SPOT, "block");
        watch.landingCost(0, 1);
        ticks(5);
        watch.landed(9, 25, SPOT, "block");
        watch.landingCost(0, 3.4f);
        assertEquals(3.4f, lines().getFirst().pearl().cost());
        assertEquals(1, lines().getLast().pearl().cost());
    }

    @Test
    void aPearlFightersPearlWithoutAnAnnouncementIsNotLost() {
        watch.thrown(0, 9);
        watch.landed(9, 2, SPOT, "block");
        assertNull(only().why());
        assertEquals(0, only().missed());
        assertNull(watch.lines(5, 0, "a", "pearl-down").getFirst().pearl().why());
        assertNull(watch.lines(5, 0, "a", "reset").getFirst().pearl().why());
        // these throw with Auto Pearl, which announces nothing
        assertTrue(watch.lines(5, 0, "a", "anchor").isEmpty());
    }

    @Test
    void twentyTicksAfterItCount() {
        watch.hurt(0, 1, 50);
        land();
        watch.hurt(1, 0, 1);
        ticks(20);
        watch.hurt(1, 0, 2);
        watch.hurt(0, Ledger.NOBODY, 4);
        ticks(1);
        watch.hurt(1, 0, 100);
        watch.hurt(0, 1, 100);
        assertEquals(3, only().dealt());
        assertEquals(4, only().taken());
    }

    /** What they do to themselves is not our doing, and our own blast is something we took. */
    @Test
    void ownBlastsAreTakenAndNeverDealt() {
        land();
        watch.hurt(1, 1, 7);
        watch.hurt(0, 0, 6);
        assertEquals(0, only().dealt());
        assertEquals(6, only().taken());
    }

    @Test
    void theOtherPlayersPearlsAreTheirs() {
        land();
        watch.announced(1, "down", SPOT);
        watch.thrown(1, 10);
        assertEquals("shield", only().why());
        assertEquals("down", watch.lines(5, 1, "b", "pearl").getFirst().pearl().why());
    }

    @Test
    void aNewMatchStartsWithNone() {
        land();
        watch.clear();
        assertTrue(lines().isEmpty());
    }
}
