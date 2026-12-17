package dev.erebus.client.module.combat.crystal;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: where the pearl-back count starts (the spot a hit-up comes down on, not the one it found them at). */
class PearlBackTest {
    static final Vec3 HIT = new Vec3(0, 64, 0);

    @Test
    void nothingToMeasureBeforeAHit() {
        PearlBack back = new PearlBack();
        assertFalse(back.waiting(0));
        assertNull(back.origin());
        assertTrue(back.moved(new Vec3(20, 64, 0), HIT, 5, 0), "nothing recorded: the pearl is used");
    }

    @Test
    void aLiftCountsFromWhereTheyLand() {
        PearlBack back = new PearlBack();
        back.hit(HIT, true, 100);
        assertTrue(back.waiting(100), "the knock-up hasn't shown yet");
        back.tick(new Vec3(1.5, 65.2, 0.5), false, 103); // thrown through the air by the blast
        assertTrue(back.waiting(103));
        Vec3 land = new Vec3(3.2, 64, 1.4);
        back.tick(land, true, 112);
        assertFalse(back.waiting(112));
        assertEquals(land, back.origin(), "the count starts where they came down, not where the blast found them");
        // the blast threw them far from us, but that is where the count starts, not ground they covered
        assertFalse(back.moved(land, new Vec3(3.2, 64, 12), 5, 112));
    }

    @Test
    void nothingIsCountedWhileTheyAreStillInTheAir() {
        PearlBack back = new PearlBack();
        back.hit(HIT, true, 0);
        back.tick(new Vec3(4, 66, 4), false, 2);
        Vec3 up = new Vec3(12, 70, 12);
        assertFalse(back.moved(up, new Vec3(0, 64, -20), 5, 3),
                "far from the hit spot and from us, but still up: the count hasn't started");
    }

    @Test
    void afterTheLandingTheCountRunsFromThere() {
        PearlBack back = new PearlBack();
        back.hit(HIT, true, 0);
        back.tick(new Vec3(0, 65, 0), false, 1);
        Vec3 land = new Vec3(1, 64, 0);
        back.tick(land, true, 12);
        Vec3 me = new Vec3(0.5, 64, 0);
        assertFalse(back.moved(new Vec3(1.5, 64, 0), me, 5, 14), "barely moved: still in reach");
        assertTrue(back.moved(new Vec3(7, 64, 0), me, 5, 30), "ran off past the range and away from us");
        assertFalse(back.moved(new Vec3(7, 64, 0), new Vec3(9, 64, 0), 5, 30), "ran past the range, but at us");
    }

    @Test
    void aHitThatDoesNotLiftThemKeepsTheSpotItFoundThemAt() {
        PearlBack back = new PearlBack();
        back.hit(HIT, true, 10);
        for (int t = 11; t <= 10 + PearlBack.LIFT_WAIT; t++) back.tick(HIT, true, t);
        assertTrue(back.waiting(10 + PearlBack.LIFT_WAIT), "still inside the wait for a lift");
        back.tick(HIT, true, 11 + PearlBack.LIFT_WAIT);
        assertFalse(back.waiting(11 + PearlBack.LIFT_WAIT), "no lift came: the hit's own spot stands");
        assertEquals(HIT, back.origin());
        assertTrue(back.moved(new Vec3(7, 64, 0), HIT, 5, 40), "walked off from where they were hit: the pearl");
    }

    @Test
    void aHitWhileTheyAreAlreadyUpCountsFromTheNextLanding() {
        PearlBack back = new PearlBack();
        back.hit(new Vec3(0.5, 70, 0.5), false, 5); // juggled where the hit found them
        assertTrue(back.waiting(5));
        assertTrue(back.waiting(9));
        Vec3 land = new Vec3(2, 64, 2);
        back.tick(land, true, 10);
        assertFalse(back.waiting(10));
        assertEquals(land, back.origin());
    }

    @Test
    void onlyTheFirstLandingCounts() {
        PearlBack back = new PearlBack();
        back.hit(HIT, true, 0);
        back.tick(new Vec3(0, 65, 0), false, 1);
        Vec3 first = new Vec3(2, 64, 0);
        back.tick(first, true, 12);
        // they jump and land again further off: the count still starts at the first landing
        back.tick(new Vec3(2, 65.5, 0), false, 20);
        back.tick(new Vec3(3, 64, 0), true, 26);
        assertEquals(first, back.origin());
    }

    @Test
    void aNewHitStartsTheMeasureAgain() {
        PearlBack back = new PearlBack();
        back.hit(HIT, true, 0);
        back.tick(new Vec3(0, 65, 0), false, 1);
        Vec3 first = new Vec3(1, 64, 0);
        back.tick(first, true, 10);
        assertEquals(first, back.origin());
        // hit again on the ground and knocked up a second time: the count starts at the landing after that
        back.hit(first, true, 30);
        back.tick(new Vec3(1, 65.5, 0), false, 31);
        Vec3 second = new Vec3(2, 64, 3);
        back.tick(second, true, 40);
        assertEquals(second, back.origin());
    }

    @Test
    void aLiftThatStaysUpFallsBackToTheHitSpot() {
        PearlBack back = new PearlBack();
        back.hit(HIT, true, 0);
        back.tick(new Vec3(0, 74, 0), false, 1); // the lift
        int last = PearlBack.FALL_MAX + 2; // one tick past the longest a knock-up may stay up
        for (int t = 2; t <= last; t++) back.tick(new Vec3(t * 0.1, 74, 0), false, t);
        assertFalse(back.waiting(last), "a fall off the map is not the hit's knock-up");
        Vec3 land = new Vec3(9, 64, 9);
        back.tick(land, true, last + 1);
        assertEquals(HIT, back.origin(), "the landing long after the hit doesn't move the start");
    }

    @Test
    void zeroBeyondAlwaysWantsThePearl() {
        PearlBack back = new PearlBack();
        back.hit(HIT, true, 0);
        back.tick(new Vec3(0, 65, 0), false, 1);
        assertTrue(back.moved(new Vec3(0, 65, 0), HIT, 0, 2), "0 always goes to the pearl, even in the air");
    }

    @Test
    void theHitStaysRecentForItsWindow() {
        PearlBack back = new PearlBack();
        assertFalse(back.recent(0, 60), "nothing recorded");
        back.hit(HIT, true, 100);
        assertTrue(back.recent(100, 60));
        assertTrue(back.recent(160, 60), "the window's last tick");
        assertFalse(back.recent(161, 60));
        back.clear();
        assertFalse(back.recent(100, 60));
    }

    @Test
    void clearForgetsTheFight() {
        PearlBack back = new PearlBack();
        back.hit(HIT, true, 0);
        back.clear();
        assertFalse(back.waiting(0));
        assertNull(back.origin());
        assertTrue(back.moved(new Vec3(9, 64, 9), HIT, 5, 1), "nothing recorded: the pearl is used");
    }
}
