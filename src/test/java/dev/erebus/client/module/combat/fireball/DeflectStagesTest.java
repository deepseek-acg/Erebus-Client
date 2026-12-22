package dev.erebus.client.module.combat.fireball;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import dev.erebus.client.module.combat.fireball.DeflectStages.Stage;
import dev.erebus.client.module.combat.fireball.DeflectStages.Step;
import dev.erebus.client.module.combat.fireball.DeflectStages.Tick;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class DeflectStagesTest {
    /** A fireball in reach, under the crosshair, the sent view on line: everything a click wants. */
    private static Tick ready(int ticksInStage) {
        return new Tick(true, true, true, true, false, false, false, ticksInStage);
    }

    private static void assertStep(Step s, Stage next, boolean click, boolean release) {
        assertEquals(next, s.next(), "next stage");
        assertEquals(click, s.click(), "click");
        assertEquals(release, s.release(), "release");
    }

    @Test
    void idleStartsTurnOnThreat() {
        assertStep(DeflectStages.step(Stage.IDLE, new Tick(true, false, false, false, false, false, false, 0)),
                Stage.TURN, false, false);
    }

    @Test
    void noThreatNoTurn() {
        // under the crosshair and in reach, but it will miss you: the camera stays yours
        assertStep(DeflectStages.step(Stage.IDLE, new Tick(false, true, true, true, true, false, false, 0)),
                Stage.IDLE, false, false);
    }

    @Test
    void clicksOnlyWhenSentViewOnLine() {
        Tick offLine = new Tick(true, true, false, true, false, false, false, 2);
        assertStep(DeflectStages.step(Stage.TURN, offLine), Stage.TURN, false, false);
        Tick noCrosshair = new Tick(true, true, true, false, false, false, false, 2);
        assertStep(DeflectStages.step(Stage.TURN, noCrosshair), Stage.TURN, false, false);
        Tick outOfReach = new Tick(true, false, true, true, false, false, false, 2);
        assertStep(DeflectStages.step(Stage.TURN, outOfReach), Stage.TURN, false, false);
        assertStep(DeflectStages.step(Stage.TURN, ready(2)), Stage.HIT, true, false);
    }

    @Test
    void clicksOnLastChanceEvenOffLine() {
        Tick lastChance = new Tick(true, true, false, true, true, false, false, 0);
        assertStep(DeflectStages.step(Stage.TURN, lastChance), Stage.HIT, true, false);
        // the last chance still needs the crosshair on it: a click at nothing would only swing
        Tick lastChanceMissing = new Tick(true, true, false, false, true, false, false, 0);
        assertStep(DeflectStages.step(Stage.TURN, lastChanceMissing), Stage.TURN, false, false);
    }

    @Test
    void blockedDropsTurnAndReleases() {
        // a screen, Block Clutch or another module's hands: same input, whichever it is
        Tick blocked = new Tick(true, true, true, true, true, true, false, 1);
        assertStep(DeflectStages.step(Stage.IDLE, blocked), Stage.IDLE, false, false);
        assertStep(DeflectStages.step(Stage.TURN, blocked), Stage.BACK, false, true);
        assertStep(DeflectStages.step(Stage.HIT, blocked), Stage.BACK, false, true);
        // the fireball gone or no longer a threat mid-turn drops the turn too
        Tick gone = new Tick(false, false, false, false, false, false, false, 3);
        assertStep(DeflectStages.step(Stage.TURN, gone), Stage.BACK, false, true);
    }

    @Test
    void hitEndsWhenDeflected() {
        Tick deflected = new Tick(true, true, true, true, false, false, true, 1);
        assertStep(DeflectStages.step(Stage.HIT, deflected), Stage.BACK, false, false);
        Tick gone = new Tick(false, false, false, false, false, false, false, 1);
        assertStep(DeflectStages.step(Stage.HIT, gone), Stage.BACK, false, false);
        // the view is handed back on entering BACK; the hands go with the next step
        assertStep(DeflectStages.step(Stage.BACK, ready(1)), Stage.IDLE, false, true);
    }

    @Test
    void oneRetryThenGiveUp() {
        assertStep(DeflectStages.step(Stage.HIT, ready(1)), Stage.HIT, false, false);
        assertStep(DeflectStages.step(Stage.HIT, ready(2)), Stage.HIT, true, false);
        assertStep(DeflectStages.step(Stage.HIT, ready(3)), Stage.BACK, false, false);
        // no retry once it has left reach
        Tick outOfReach = new Tick(true, false, true, true, false, false, false, 2);
        assertStep(DeflectStages.step(Stage.HIT, outOfReach), Stage.HIT, false, false);
    }

    @Test
    void farThreatWaitsUntilTurnNeeded() {
        // 90 degrees at 600 deg/s is 3 ticks of turning, plus 3 ticks margin: start 6 ticks before reach
        assertFalse(DeflectStages.turnNeeded(new DeflectMath.Window(10, 14), 90, 600));
        assertFalse(DeflectStages.turnNeeded(new DeflectMath.Window(7, 9), 90, 600));
        assertTrue(DeflectStages.turnNeeded(new DeflectMath.Window(6, 9), 90, 600));
        // already in reach: turn now, however far
        assertTrue(DeflectStages.turnNeeded(new DeflectMath.Window(0, 1), 180, 600));
        // never in reach within the forecast: nothing to click, so no turn
        assertFalse(DeflectStages.turnNeeded(null, 0, 600));
    }

    @Test
    void inReachThreatNotHiddenByEarlierFarOne() {
        // A lands first but its reach window is 10 ticks off (not due: 10 > 0/30 + 3); B is in reach now.
        List<DeflectMath.Threat> threats = List.of(new DeflectMath.Threat(5, Vec3.ZERO, DeflectMath.Kind.DIRECT, 0),
                new DeflectMath.Threat(8, Vec3.ZERO, DeflectMath.Kind.DIRECT, 0));
        List<DeflectMath.Window> windows = List.of(new DeflectMath.Window(10, 12), new DeflectMath.Window(0, 3));
        assertEquals(1, DeflectStages.dueIndex(threats, windows, new double[]{0, 0}, 600, 1, -1));
        // both due: the earlier impact wins (ties: the direct one)
        windows = List.of(new DeflectMath.Window(2, 4), new DeflectMath.Window(0, 3));
        assertEquals(0, DeflectStages.dueIndex(threats, windows, new double[]{0, 0}, 600, 1, -1));
        // none due yet: nothing to handle now
        windows = List.of(new DeflectMath.Window(10, 12), new DeflectMath.Window(8, 9));
        assertEquals(-1, DeflectStages.dueIndex(threats, windows, new double[]{0, 0}, 600, 1, -1));
    }

    @Test
    void aimLeadsTwoTicks() {
        // in reach from now on: aim for the click two ticks away, where the view asked for now is used
        assertEquals(2, DeflectStages.aimTick(new DeflectMath.Window(0, 5)));
        assertEquals(2, DeflectStages.aimTick(new DeflectMath.Window(1, 5)));
        // not in reach yet: where it comes into reach
        assertEquals(6, DeflectStages.aimTick(new DeflectMath.Window(6, 9)));
        // never past the last tick it can be hit
        assertEquals(1, DeflectStages.aimTick(new DeflectMath.Window(0, 1)));
        assertEquals(0, DeflectStages.aimTick(new DeflectMath.Window(0, 0)));
    }

    @Test
    void ownFireballIgnoredUntilTurnedBack() {
        Vec3 out = new Vec3(0, -0.5, 1);
        // your fireball jump or throw, still on its way out (speeding up, curving a little)
        assertTrue(DeflectStages.ignoreOwn(true, out, new Vec3(0.3, -0.6, 1.4)));
        // nothing seen of its motion yet: still yours, left alone
        assertTrue(DeflectStages.ignoreOwn(true, null, out));
        // an opponent hit it back at you: more than 90 degrees round, so it counts
        assertFalse(DeflectStages.ignoreOwn(true, out, new Vec3(0.2, 0.1, -1)));
        // someone else's fireball always counts
        assertFalse(DeflectStages.ignoreOwn(false, out, out));
    }

    @Test
    void offLineIsTheAngleBetweenViews() {
        assertEquals(0, DeflectStages.offLine(10, 20, 370, 20), 1e-4);
        assertEquals(8, DeflectStages.offLine(0, 0, 8, 0), 1e-4);
        // near the pole a big yaw step is a small turn of the view
        assertTrue(DeflectStages.offLine(0, 89, 90, 89) < 2);
    }

    @Test
    void nearMissesOfYourSideAreLeftAlone() {
        Vec3 out = new Vec3(0, 0, 1), back = new Vec3(0, 0, -1);
        // an opponent's counts, coming or already past you (its blast behind you still pushes)
        assertTrue(DeflectStages.nearMissCounts(false, false, false, out, out));
        assertTrue(DeflectStages.nearMissCounts(false, false, true, out, out));
        // a teammate's or friend's does not, until someone has hit it back
        assertFalse(DeflectStages.nearMissCounts(false, true, false, out, out));
        assertFalse(DeflectStages.nearMissCounts(false, true, false, null, out));
        assertTrue(DeflectStages.nearMissCounts(false, true, false, out, back));
        // yours, sent back at you, counts while it comes; the one you have just hit away is not hit again
        assertTrue(DeflectStages.nearMissCounts(true, false, false, out, back));
        assertFalse(DeflectStages.nearMissCounts(true, false, true, back, out));
    }

    private static DeflectMath.Threat threat(DeflectMath.Kind kind, int tick) {
        return new DeflectMath.Threat(tick, Vec3.ZERO, kind, 1);
    }

    @Test
    void thePingAddsWholeTicksToTheLead() {
        assertEquals(0, DeflectStages.pingTicks(-1)); // unknown
        assertEquals(0, DeflectStages.pingTicks(30)); // a local server: only the wait for its tick
        assertEquals(1, DeflectStages.pingTicks(100));
        assertEquals(3, DeflectStages.pingTicks(190));
        assertEquals(DeflectStages.LEAD_LEAST + 2, DeflectStages.leastLead(2));
    }

    @Test
    void aNearMissIsClickedWhileAClickIsSureToLand() {
        DeflectMath.Window w = new DeflectMath.Window(0, 5);
        DeflectMath.Threat blast = threat(DeflectMath.Kind.BLAST, 4); // last there on tick 3
        assertEquals(0, DeflectStages.lastUsefulTick(blast, w, DeflectStages.clickLead(blast.kind(), true, 0)));
        // the view the server has would burst it beside you: one more tick for a better one
        assertEquals(1, DeflectStages.lastUsefulTick(blast, w, DeflectStages.clickLead(blast.kind(), false, 0)));
        // a direct hit waits for the line for as long as a click may still land
        DeflectMath.Threat hit = threat(DeflectMath.Kind.DIRECT, 4);
        assertEquals(2, DeflectStages.lastUsefulTick(hit, w, DeflectStages.clickLead(hit.kind(), true, 0)));
        assertEquals(1, DeflectStages.lastUsefulTick(hit, w, DeflectStages.clickLead(hit.kind(), true, 1)));
        // leaving reach first
        assertEquals(1, DeflectStages.lastUsefulTick(hit, new DeflectMath.Window(0, 1), 0));
    }

    @Test
    void theCameraIsNotTakenForANearMissTheTurnIsTooLateFor() {
        DeflectMath.Threat pass = threat(DeflectMath.Kind.PASS, 2);
        DeflectMath.Window now = new DeflectMath.Window(0, 2);
        assertFalse(DeflectStages.worthTurning(pass, now, 170, 600, 1, false));
        assertFalse(DeflectStages.worthTurning(pass, now, 40, 600, 1, false)); // 2 ticks of turning, 1 useful
        assertTrue(DeflectStages.worthTurning(pass, now, 25, 600, 1, false));
        assertFalse(DeflectStages.worthTurning(pass, now, 25, 600, 2, false)); // a tick of ping more
        // no turn needed, or a direct hit: tried all the same
        assertTrue(DeflectStages.worthTurning(pass, now, 0, 600, 5, true));
        assertTrue(DeflectStages.worthTurning(threat(DeflectMath.Kind.DIRECT, 2), now, 170, 600, 1, false));
        // a blast behind you, bursting later but out of reach after this tick
        assertFalse(DeflectStages.worthTurning(threat(DeflectMath.Kind.BLAST, 9), new DeflectMath.Window(0, 0), 25, 600,
                1, false));
        // and so it is not picked, nor does it hide one that can be hit
        List<DeflectMath.Threat> threats = List.of(threat(DeflectMath.Kind.BLAST, 2), threat(DeflectMath.Kind.PASS, 5));
        List<DeflectMath.Window> windows = List.of(now, new DeflectMath.Window(0, 5));
        assertEquals(1, DeflectStages.dueIndex(threats, windows, new double[]{90, 90}, 600, 1, -1));
        assertEquals(0, DeflectStages.dueIndex(threats, windows, new double[]{90, 90}, 600, 1, 0));
    }

    @Test
    void aDirectHitTakesOverFromAClickedNearMiss() {
        assertTrue(DeflectStages.directTakesOver(Stage.HIT, DeflectMath.Kind.BLAST));
        assertTrue(DeflectStages.directTakesOver(Stage.HIT, DeflectMath.Kind.PASS));
        assertFalse(DeflectStages.directTakesOver(Stage.HIT, DeflectMath.Kind.DIRECT)); // its own retry comes first
        assertTrue(DeflectStages.directTakesOver(Stage.BACK, DeflectMath.Kind.DIRECT));
        assertFalse(DeflectStages.directTakesOver(Stage.TURN, null)); // chosen anew every tick anyway
        assertFalse(DeflectStages.directTakesOver(Stage.IDLE, null));
    }
}
