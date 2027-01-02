package dev.erebus.client.bot;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Hand-made paths on a flat floor. We start at the origin and they stand along +z, so forward is +z. */
class FootworkTest {
    private static final ToDoubleFunction<Vec3> NOTHING = p -> 0;
    private static final Predicate<Vec3> FINE = p -> false;
    /** 15 half hearts within 2 blocks of where we stand. */
    private static final ToDoubleFunction<Vec3> CRYSTAL = p -> p.length() < 2 ? 15 : 0;

    /** They stand still {@code away} blocks ahead. */
    private static Footwork.Scene scene(double away, float myCharge, float foeCharge, double wanted,
                                        ToDoubleFunction<Vec3> ready, Predicate<Vec3> bad) {
        return new Footwork.Scene(new Vec3(0, 0, away), Vec3.ZERO, myCharge, foeCharge, wanted, ready, bad);
    }

    /** A step that moves by the same amount along z every tick. */
    private static Step step(int forward, int left, double z) {
        List<Vec3> path = new ArrayList<>();
        for (int tick = 1; tick <= Steps.TICKS; tick++) path.add(new Vec3(0, 0, z * tick));
        return new Step(forward, left, false, forward == 1, path);
    }

    private static final Step STILL = step(0, 0, 0), FORWARD = step(1, 0, 0.12), BACK = step(-1, 0, -0.55);

    @Test
    void chargedItGoesInWithASprint() {
        Footwork.Choice choice = Footwork.choose(List.of(STILL, BACK, FORWARD), null,
                scene(3.6, 1, 0, 3, NOTHING, FINE), Footwork.Weights.ALL);
        assertEquals(FORWARD, choice.step());
        // in reach from the third tick: 2.94 from the eye to their body
        assertEquals(8 * (1 - 3 / 20.0), choice.ours(), 1e-9);
        assertEquals(0, choice.theirs());
        assertEquals(0.6, choice.off(), 1e-9);
        assertEquals(choice.ours() - choice.off(), choice.score(), 1e-9);
    }

    @Test
    void emptyItStaysOutOfTheirReach() {
        Footwork.Choice choice = Footwork.choose(List.of(FORWARD, STILL, BACK), null,
                scene(3.4, 0, 1, 3.2, NOTHING, FINE), Footwork.Weights.ALL);
        assertEquals(STILL, choice.step());
        assertEquals(0, choice.theirs());
    }

    @Test
    void halfChargedASwordLandsFromTheFifthTick() {
        // a sword takes 12.5 ticks to fill up and counts as charged at 0.9
        Footwork.Choice choice = Footwork.choose(List.of(STILL), null,
                scene(3, 0.5f, 0, 3, NOTHING, FINE), Footwork.Weights.ALL);
        assertEquals(4 * (1 - 5 / 20.0), choice.ours(), 1e-9);
        assertEquals(0, choice.theirs());
        choice = Footwork.choose(List.of(STILL), null, scene(3, 0, 0.5f, 3, NOTHING, FINE), Footwork.Weights.ALL);
        assertEquals(8 * (1 - 5 / 20.0), choice.theirs(), 1e-9);
        assertEquals(0, choice.ours());
    }

    @Test
    void theirHitCountsAsASprintingOne() {
        Footwork.Choice choice = Footwork.choose(List.of(STILL), null,
                scene(3, 0, 1, 3, NOTHING, FINE), Footwork.Weights.ALL);
        assertEquals(8 * (1 - 1 / 20.0), choice.theirs(), 1e-9);
        assertEquals(-choice.theirs(), choice.score(), 1e-9);
    }

    @Test
    void theirBodyMovesOn() {
        // 4 away and coming 0.2 a tick: 3.2 away after the fourth tick, 2.9 from eye to body
        Footwork.Scene coming = new Footwork.Scene(new Vec3(0, 0, 4), new Vec3(0, 0, -0.2), 1, 1, 2, NOTHING, FINE);
        Footwork.Choice choice = Footwork.choose(List.of(STILL), null, coming, Footwork.Weights.ALL);
        assertEquals(8 * (1 - 4 / 20.0), choice.theirs(), 1e-9);
        // standing still is a plain hit
        assertEquals(4 * (1 - 4 / 20.0), choice.ours(), 1e-9);
        assertEquals(0, choice.off(), 1e-9);
    }

    @Test
    void aSprintBeatsAnEquallyEarlyPlainHit() {
        Step plain = step(0, 1, 0.12);
        Footwork.Choice choice = Footwork.choose(List.of(plain, FORWARD), null,
                scene(3.6, 1, 0, 3, NOTHING, FINE), Footwork.Weights.ALL);
        assertEquals(FORWARD, choice.step());
    }

    @Test
    void itLeavesACrystalThatStandsReady() {
        Footwork.Choice choice = Footwork.choose(List.of(STILL, BACK), null,
                scene(6, 0, 0, 6, CRYSTAL, FINE), Footwork.Weights.ALL);
        assertEquals(BACK, choice.step());
        assertEquals(0, choice.ready());
    }

    @Test
    void withoutDodgeItDoesNot() {
        Footwork.Choice choice = Footwork.choose(List.of(STILL, BACK), null,
                scene(6, 0, 0, 6, CRYSTAL, FINE), Footwork.Weights.TIMING);
        assertEquals(STILL, choice.step());
    }

    @Test
    void itAsksNothingWhenReadyCountsForNothing() {
        ToDoubleFunction<Vec3> never = p -> {
            throw new AssertionError("asked about " + p);
        };
        Footwork.Choice choice = Footwork.choose(List.of(STILL, BACK), null,
                scene(6, 0, 0, 6, never, FINE), Footwork.Weights.TIMING);
        assertEquals(0, choice.ready());
    }

    @Test
    void itAsksOnlyAboutTheSixBest() {
        // best first: each ends 0.1 further from the wanted distance than the one before
        List<Step> steps = new ArrayList<>();
        for (int i = 0; i < 8; i++) steps.add(step(0, 0, -0.01 * i));
        List<Vec3> asked = new ArrayList<>();
        // something waits at the first six, nothing at the last two
        ToDoubleFunction<Vec3> ready = p -> {
            asked.add(p);
            return p.z > -0.22 ? 15 : 0;
        };
        Footwork.Choice choice = Footwork.choose(steps.reversed(), null,
                scene(6, 0, 0, 6, ready, FINE), Footwork.Weights.ALL);
        // the places after 4 ticks
        assertEquals(steps.subList(0, 6).stream().map(s -> s.path().get(3)).toList(), asked);
        assertEquals(steps.getFirst(), choice.step());
        assertEquals(15, choice.ready());
    }

    @Test
    void lavaIsNeverWorthAHit() {
        // only passed through: the path ends past it
        Predicate<Vec3> lava = p -> p.z > 0.5 && p.z < 0.7;
        Footwork.Choice choice = Footwork.choose(List.of(FORWARD, STILL), null,
                scene(3.6, 1, 0, 3, NOTHING, lava), Footwork.Weights.ALL);
        assertEquals(STILL, choice.step());
    }

    @Test
    void nearlyEqualKeepsGoing() {
        assertEquals(1, keptOrSwitched(0.3).step().left());
    }

    @Test
    void aJumpIsTheSameWay() {
        Step jump = new Step(0, 1, true, false, step(0, 1, 0).path());
        Step walk = step(0, 1, -0.01);
        // the jump ends 0.1 nearer, and both go on the same way, so nothing holds it back
        assertEquals(jump, Footwork.choose(List.of(walk, jump), walk, scene(6, 0, 0, 6, NOTHING, FINE),
                Footwork.Weights.ALL).step());
    }

    @Test
    void standingStillIsNoWayToKeep() {
        Step better = step(1, 0, 0.01);
        assertEquals(better, Footwork.choose(List.of(STILL, better), STILL, scene(6, 0, 0, 5.8, NOTHING, FINE),
                Footwork.Weights.ALL).step());
    }

    @Test
    void clearlyBetterSwitches() {
        assertEquals(0, keptOrSwitched(2).step().left());
    }

    /** The keys held last tick now end {@code worse} blocks further from the wanted distance than standing still. */
    private static Footwork.Choice keptOrSwitched(double worse) {
        Step held = step(0, 1, -worse / Steps.TICKS);
        // last tick's path led somewhere else, only the keys tell that it is the same step
        Step last = step(0, 1, 0.1);
        return Footwork.choose(List.of(STILL, held), last, scene(6, 0, 0, 6, NOTHING, FINE), Footwork.Weights.ALL);
    }
}
