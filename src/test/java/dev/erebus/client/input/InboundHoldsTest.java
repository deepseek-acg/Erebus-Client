package dev.erebus.client.input;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InboundHoldsTest {
    private final Object blink = new Object();
    private final Object kb = new Object();
    private final List<String> ran = new ArrayList<>();
    private final InboundHolds<String> holds = new InboundHolds<>(100);
    private Predicate<String> starter = t -> false;

    /** What the handler mixin does: offer the task; when not queued, its handler runs. */
    private void arrive(String task, long now) {
        if (!holds.offer(task, now, t -> starter.test(t), replay)) ran.add(task);
    }

    /** A replayed task goes through the mixin again, exactly like a new one. */
    private final Consumer<String> replay = t -> {
        if (!holds.offer(t, 0, x -> starter.test(x), this.replay)) ran.add(t);
    };

    @Test
    void passesWhenNothingHolds() {
        arrive("a", 0);
        arrive("b", 0);
        assertEquals(List.of("a", "b"), ran);
    }

    @Test
    void holdsEverythingAndReplaysInOrder() {
        holds.hold(blink, Long.MAX_VALUE);
        arrive("a", 0);
        arrive("b", 0);
        assertTrue(ran.isEmpty());
        holds.release(blink);
        holds.drain(replay);
        assertEquals(List.of("a", "b"), ran);
        assertEquals(0, holds.size());
    }

    @Test
    void triggerHoldsItselfAndWhatFollowsUntilItsDeadline() {
        starter = t -> {
            if (!t.equals("velocity")) return false;
            holds.hold(kb, 100);
            return true;
        };
        arrive("before", 0);
        arrive("velocity", 10);
        arrive("probe", 20);
        arrive("move", 50);
        assertEquals(List.of("before"), ran);
        // The next task after the deadline replays the queue first, then runs itself.
        arrive("after", 120);
        assertEquals(List.of("before", "velocity", "probe", "move", "after"), ran);
    }

    @Test
    void newTaskNeverOvertakesTheQueueWhenTheHoldEndsOnArrival() {
        holds.hold(kb, 100);
        arrive("a", 0);
        arrive("b", 200);
        assertEquals(List.of("a", "b"), ran);
    }

    @Test
    void replayedTriggerStartsANewHoldAndStopsTheReplay() {
        holds.hold(blink, Long.MAX_VALUE);
        arrive("a", 0);
        arrive("velocity", 0);
        arrive("c", 0);
        starter = t -> {
            if (!t.equals("velocity")) return false;
            holds.hold(kb, 500);
            return true;
        };
        holds.release(blink);
        holds.drain(replay);
        assertEquals(List.of("a"), ran);
        assertEquals(2, holds.size());
        assertTrue(holds.holding(kb));
        starter = t -> false;
        holds.expire(1000);
        holds.drain(replay);
        assertEquals(List.of("a", "velocity", "c"), ran);
    }

    @Test
    void releasingOneOwnerKeepsTheQueueWhileAnotherHolds() {
        holds.hold(blink, Long.MAX_VALUE);
        holds.hold(kb, Long.MAX_VALUE);
        arrive("a", 0);
        holds.release(kb);
        holds.drain(replay);
        assertTrue(ran.isEmpty());
        assertTrue(holds.holding());
    }

    @Test
    @SuppressWarnings("unchecked")
    void capEndsEveryHoldAndReplaysInOrder() {
        InboundHolds<String> small = new InboundHolds<>(3);
        List<String> out = new ArrayList<>();
        Consumer<String>[] r = new Consumer[1];
        r[0] = t -> {
            if (!small.offer(t, 0, x -> false, r[0])) out.add(t);
        };
        small.hold(blink, Long.MAX_VALUE);
        for (String t : List.of("a", "b", "c")) {
            if (!small.offer(t, 0, x -> false, r[0])) out.add(t);
        }
        assertEquals(List.of("a", "b", "c"), out);
        assertFalse(small.holding());
        assertEquals(0, small.size());
    }

    @Test
    void clearDropsWithoutRunning() {
        holds.hold(blink, Long.MAX_VALUE);
        arrive("a", 0);
        holds.clear();
        holds.drain(replay);
        assertTrue(ran.isEmpty());
        assertFalse(holds.holding());
    }

    @Test
    void releasingRightAfterATaskIsQueuedReplaysItInOrderOnce() {
        // What KnockbackDelay does when a second hit on you arrives during its hold: the task is queued, then the
        // hold ends and the queue drains at once, so the hit runs behind what came before it, and only once.
        holds.hold(kb, Long.MAX_VALUE);
        arrive("a", 0);
        assertTrue(holds.offer("hit", 0, t -> false, replay));
        holds.release(kb);
        holds.drain(replay);
        assertEquals(List.of("a", "hit"), ran);
        assertEquals(0, holds.size());
        arrive("b", 0);
        assertEquals(List.of("a", "hit", "b"), ran);
    }

    @Test
    void theTriggerCanRunAheadWhileTheRestStaysHeld() {
        // KnockbackDelay's Release on hit: your knockback runs at the head of your attack, the rest after it.
        starter = t -> {
            if (!t.equals("velocity")) return false;
            holds.hold(kb, Long.MAX_VALUE);
            return true;
        };
        arrive("velocity", 0);
        arrive("probe", 0);
        arrive("position", 0);
        assertTrue(holds.replayFrontTrigger(replay));
        assertEquals(List.of("velocity"), ran, "the velocity ran once, not asked to start a hold again");
        assertTrue(holds.holding(kb));
        assertEquals(2, holds.size());
        assertFalse(holds.replayFrontTrigger(replay), "the probe did not start a hold: it stays queued");
        holds.release(kb);
        holds.drain(replay);
        assertEquals(List.of("velocity", "probe", "position"), ran);
    }

    @Test
    void aReleaseDuringTheTickWaitsForTheNextOne() {
        // An answer sent after an attack in the same tick is what Grim's Post and PacketOrderB flag.
        holds.hold(kb, Long.MAX_VALUE);
        arrive("probe", 0);
        holds.beginTick(0, replay);
        holds.release(kb);
        holds.settle(replay);
        assertTrue(ran.isEmpty(), "still in the tick");
        holds.endTick();
        holds.beginTick(1, replay);
        assertEquals(List.of("probe"), ran);
    }

    @Test
    void aReleaseBetweenTicksRunsAtOnce() {
        holds.hold(kb, Long.MAX_VALUE);
        arrive("probe", 0);
        holds.beginTick(0, replay);
        holds.endTick();
        holds.release(kb);
        holds.settle(replay);
        assertEquals(List.of("probe"), ran);
    }

    @Test
    void whatArrivesBeforeTheNextTickStaysBehindALateRelease() {
        holds.hold(kb, Long.MAX_VALUE);
        arrive("first", 0);
        holds.beginTick(0, replay);
        holds.release(kb);
        holds.settle(replay);
        holds.endTick();
        arrive("second", 0);
        assertEquals(List.of("first", "second"), ran);
    }

    @Test
    void aNewHoldInTheSameTickKeepsOnlyWhatComesAfterTheRelease() {
        // Blink's Auto send lets go and holds again at once
        holds.hold(blink, Long.MAX_VALUE);
        arrive("old", 0);
        holds.beginTick(0, replay);
        holds.release(blink);
        holds.settle(replay);
        holds.hold(blink, Long.MAX_VALUE);
        holds.endTick();
        arrive("new", 0);
        holds.beginTick(1, replay);
        assertEquals(List.of("old"), ran);
        assertEquals(1, holds.size());
    }
}
