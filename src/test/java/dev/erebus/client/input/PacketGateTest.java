package dev.erebus.client.input;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.network.protocol.cookie.ServerboundCookieResponsePacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure PacketGate queue rules: hold, delay, ordering, overlap, deadline, reset and pass-through. */
class PacketGateTest {
    private final List<Packet<?>> sent = new ArrayList<>();
    private final PacketGate.Sender sender = (packet, listener) -> sent.add(packet);

    @AfterEach
    void cleanup() {
        PacketGate.reset();
        PacketGate.setClockForTests(null);
    }

    @Test
    void holdsThenFlushesInOrderOnRelease() {
        Object owner = new Object();
        Packet<?> first = swing(InteractionHand.MAIN_HAND);
        Packet<?> second = swing(InteractionHand.OFF_HAND);
        PacketGate.hold(owner, 1_000_000_000L, false);
        assertTrue(PacketGate.submit(first, null, sender));
        assertTrue(PacketGate.submit(second, null, sender));
        assertEquals(0, sent.size());
        assertEquals(2, PacketGate.pending());
        PacketGate.release(owner);
        assertEquals(List.of(first, second), sent);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void busyWhileAnythingHoldsDelaysOrWaits() {
        Object owner = new Object();
        assertFalse(PacketGate.busy());
        PacketGate.hold(owner, 1_000_000_000L, false);
        assertTrue(PacketGate.busy());
        PacketGate.release(owner);
        assertFalse(PacketGate.busy());
        PacketGate.holdActionOnly(owner, 1_000_000_000L);
        assertTrue(PacketGate.busy());
        PacketGate.release(owner);
        PacketGate.setDelay(owner, () -> 1_000_000_000L);
        assertTrue(PacketGate.busy());
        assertTrue(PacketGate.submit(swing(InteractionHand.MAIN_HAND), null, sender));
        PacketGate.clearDelay(owner);
        assertTrue(PacketGate.busy(), "the delayed packet has not left yet");
        PacketGate.reset();
        assertFalse(PacketGate.busy());
    }

    @Test
    void lastHoldReleasesTheSharedQueue() {
        Object one = new Object();
        Object two = new Object();
        Packet<?> packet = swing(InteractionHand.MAIN_HAND);
        PacketGate.hold(one, 1_000_000_000L, false);
        PacketGate.hold(two, 1_000_000_000L, false);
        assertTrue(PacketGate.submit(packet, null, sender));
        PacketGate.release(one);
        assertEquals(0, sent.size());
        assertEquals(1, PacketGate.pending());
        PacketGate.release(two);
        assertEquals(List.of(packet), sent);
    }

    @Test
    void expiredHoldFlushesOnNextSendEvenWithoutRelease() {
        long[] now = {0L}; // with real time, a slow machine takes longer than the hold to reach the next line
        PacketGate.setClockForTests(() -> now[0]);
        Object owner = new Object();
        Packet<?> held = swing(InteractionHand.MAIN_HAND);
        Packet<?> next = swing(InteractionHand.OFF_HAND);
        PacketGate.hold(owner, 1_000_000L, false);
        assertTrue(PacketGate.submit(held, null, sender));
        now[0] = 1_000_000L;
        // the next send expires the stale hold, flushes held first, and then passes itself through
        assertFalse(PacketGate.submit(next, null, sender));
        assertEquals(List.of(held), sent);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void nonHoldablePacketPassesThroughDuringHold() {
        Object owner = new Object();
        Packet<?> held = swing(InteractionHand.MAIN_HAND);
        Packet<?> other = new ServerboundKeepAlivePacket(42L);
        PacketGate.hold(owner, 1_000_000_000L, false);
        assertTrue(PacketGate.submit(held, null, sender));
        assertFalse(PacketGate.submit(other, null, sender));
        assertEquals(0, sent.size());
        PacketGate.release(owner);
        assertEquals(List.of(held), sent);
    }

    @Test
    void resetDropsQueuedPacketsWithoutSending() {
        Object owner = new Object();
        Packet<?> held = swing(InteractionHand.MAIN_HAND);
        PacketGate.hold(owner, 1_000_000_000L, false);
        assertTrue(PacketGate.submit(held, null, sender));
        PacketGate.reset();
        assertEquals(0, PacketGate.pending());
        PacketGate.release(owner);
        assertEquals(0, sent.size());
        // after the reset, new packets pass straight through (the game sends them, not the gate)
        Packet<?> later = swing(InteractionHand.OFF_HAND);
        assertFalse(PacketGate.submit(later, null, sender));
        assertEquals(0, sent.size());
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void delayedPacketsWaitForDueTimeInFifoOrder() {
        long[] now = {0L};
        long[] delay = {100_000_000L};
        PacketGate.setClockForTests(() -> now[0]);
        Object owner = new Object();
        PacketGate.setDelay(owner, () -> delay[0]);
        Packet<?> first = swing(InteractionHand.MAIN_HAND);
        Packet<?> second = swing(InteractionHand.OFF_HAND);
        assertTrue(PacketGate.submit(first, null, sender));
        now[0] = 50_000_000L;
        assertTrue(PacketGate.submit(second, null, sender));
        assertEquals(0, sent.size());
        assertEquals(2, PacketGate.pending());

        Packet<?> pass = passThrough(1);
        now[0] = 99_999_999L;
        assertFalse(PacketGate.submit(pass, null, sender));
        assertEquals(0, sent.size());
        now[0] = 100_000_000L;
        assertFalse(PacketGate.submit(pass, null, sender));
        assertEquals(List.of(first), sent);
        assertEquals(1, PacketGate.pending());
        now[0] = 149_999_999L;
        assertFalse(PacketGate.submit(pass, null, sender));
        assertEquals(List.of(first), sent);
        now[0] = 150_000_000L;
        assertFalse(PacketGate.submit(pass, null, sender));
        assertEquals(List.of(first, second), sent);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void anAttackWaitsBehindTheDelayedStream() {
        long[] now = {0L};
        PacketGate.setClockForTests(() -> now[0]);
        PacketGate.setDelay(new Object(), () -> 100_000_000L);
        Packet<?> step = movement();
        Packet<?> attack = new ServerboundAttackPacket(5);
        assertTrue(PacketGate.submit(step, null, sender));
        assertTrue(PacketGate.submit(attack, null, sender), "an attack must not overtake the steps before it");
        PacketGate.releaseDelayed();
        assertEquals(List.of(step, attack), sent);
    }

    @Test
    void anAttackEndsAHoldThatAsksForIt() {
        Packet<?> held = movement();
        Packet<?> attack = new ServerboundAttackPacket(5);
        PacketGate.hold(new Object(), 1_000_000_000L, true);
        assertTrue(PacketGate.submit(held, null, sender));
        assertTrue(PacketGate.submit(attack, null, sender));
        assertEquals(List.of(held, attack), sent);
    }

    @Test
    void playRepliesAreDelayedInOrderWithGameplayPackets() {
        long[] now = {0L};
        PacketGate.setClockForTests(() -> now[0]);
        Object owner = new Object();
        PacketGate.setDelay(owner, () -> 100_000_000L);
        Packet<?> gameplay = swing(InteractionHand.MAIN_HAND);
        Packet<?> pong = new ServerboundPongPacket(7);
        Packet<?> keepAlive = new ServerboundKeepAlivePacket(9L);
        assertTrue(PacketGate.submit(gameplay, null, sender));
        assertTrue(PacketGate.submit(pong, null, sender));
        assertTrue(PacketGate.submit(keepAlive, null, sender));
        assertEquals(0, sent.size());
        assertEquals(3, PacketGate.pending());
        now[0] = 100_000_000L;
        assertFalse(PacketGate.submit(passThrough(1), null, sender));
        assertEquals(List.of(gameplay, pong, keepAlive), sent);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void resetPreservingRepliesSendsQueuedRepliesInOrderAndDropsGameplay() {
        long[] now = {0L};
        PacketGate.setClockForTests(() -> now[0]);
        Object owner = new Object();
        PacketGate.setDelay(owner, () -> 100_000_000L);
        Packet<?> first = swing(InteractionHand.MAIN_HAND);
        Packet<?> pong = new ServerboundPongPacket(1);
        Packet<?> cookie = new ServerboundCookieResponsePacket(
                Identifier.fromNamespaceAndPath("erebus", "test"), new byte[]{1, 2});
        Packet<?> second = swing(InteractionHand.OFF_HAND);
        Packet<?> resourcePack = new ServerboundResourcePackPacket(
                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                ServerboundResourcePackPacket.Action.DECLINED);
        Packet<?> keepAlive = new ServerboundKeepAlivePacket(5L);
        assertTrue(PacketGate.submit(first, null, sender));
        assertTrue(PacketGate.submit(pong, null, sender));
        assertTrue(PacketGate.submit(cookie, null, sender));
        assertTrue(PacketGate.submit(second, null, sender));
        assertTrue(PacketGate.submit(resourcePack, null, sender));
        assertTrue(PacketGate.submit(keepAlive, null, sender));
        assertEquals(6, PacketGate.pending());
        PacketGate.resetPreservingReplies();
        assertEquals(List.of(pong, cookie, resourcePack, keepAlive), sent);
        assertEquals(0, PacketGate.pending());
        // the reset cleared the delay source too, so a later packet passes like any other
        assertFalse(PacketGate.submit(swing(InteractionHand.OFF_HAND), null, sender));
        assertEquals(4, sent.size());
    }

    @Test
    void newerPacketCannotOvertakeOlderDelayedOneWhenDelayDrops() {
        long[] now = {0L};
        long[] delay = {100_000_000L};
        PacketGate.setClockForTests(() -> now[0]);
        Object owner = new Object();
        PacketGate.setDelay(owner, () -> delay[0]);
        Packet<?> first = swing(InteractionHand.MAIN_HAND);
        Packet<?> second = swing(InteractionHand.OFF_HAND);
        assertTrue(PacketGate.submit(first, null, sender));
        now[0] = 20_000_000L;
        delay[0] = 0L;
        assertTrue(PacketGate.submit(second, null, sender));
        assertEquals(2, PacketGate.pending());
        assertEquals(0, sent.size());
        now[0] = 100_000_000L;
        assertFalse(PacketGate.submit(passThrough(2), null, sender));
        assertEquals(List.of(first, second), sent);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void releaseDelayedSendsTheWholeDelayedQueueInOrderAtOnce() {
        long[] now = {0L};
        long[] delay = {400_000_000L};
        PacketGate.setClockForTests(() -> now[0]);
        Object owner = new Object();
        PacketGate.setDelay(owner, () -> delay[0]);
        Packet<?> first = swing(InteractionHand.MAIN_HAND);
        Packet<?> second = swing(InteractionHand.OFF_HAND);
        assertTrue(PacketGate.submit(first, null, sender));
        now[0] = 50_000_000L;
        assertTrue(PacketGate.submit(second, null, sender));
        assertEquals(0, sent.size());

        delay[0] = 0;
        PacketGate.releaseDelayed();
        assertEquals(List.of(first, second), sent);
        assertEquals(0, PacketGate.pending());
        // With the delay source at zero and nothing queued, the next packet goes straight out.
        assertFalse(PacketGate.submit(swing(InteractionHand.MAIN_HAND), null, sender));
    }

    @Test
    void releaseDelayedWaitsForAFullHold() {
        long[] now = {0L};
        PacketGate.setClockForTests(() -> now[0]);
        Object delayOwner = new Object();
        Object holdOwner = new Object();
        PacketGate.setDelay(delayOwner, () -> 400_000_000L);
        PacketGate.hold(holdOwner, 1_000_000_000L, false);
        Packet<?> held = swing(InteractionHand.MAIN_HAND);
        assertTrue(PacketGate.submit(held, null, sender));
        PacketGate.releaseDelayed();
        assertEquals(0, sent.size());
        PacketGate.release(holdOwner);
        assertEquals(List.of(held), sent, "already due once the hold ends");
    }

    @Test
    void ownerHoldBlocksDelayedReleaseUntilItEnds() {
        long[] now = {0L};
        PacketGate.setClockForTests(() -> now[0]);
        Object owner = new Object();
        PacketGate.setDelay(owner, () -> 100_000_000L);
        PacketGate.hold(owner, 1_000_000_000L, false);
        Packet<?> held = swing(InteractionHand.MAIN_HAND);
        assertTrue(PacketGate.submit(held, null, sender));
        now[0] = 100_000_000L;
        assertFalse(PacketGate.submit(passThrough(3), null, sender));
        assertEquals(0, sent.size());
        assertEquals(1, PacketGate.pending());
        PacketGate.release(owner);
        assertEquals(List.of(held), sent);
    }

    @Test
    void resetDropsDelayedQueueAndDelaySource() {
        long[] now = {0L};
        PacketGate.setClockForTests(() -> now[0]);
        Object owner = new Object();
        PacketGate.setDelay(owner, () -> 100_000_000L);
        Packet<?> held = swing(InteractionHand.MAIN_HAND);
        assertTrue(PacketGate.submit(held, null, sender));
        PacketGate.reset();
        assertEquals(0, PacketGate.pending());
        assertEquals(0, sent.size());
        Packet<?> later = swing(InteractionHand.OFF_HAND);
        assertFalse(PacketGate.submit(later, null, sender));
        assertEquals(0, sent.size());
    }

    @Test
    void expiredHoldFlushesDueDelayedPackets() {
        long[] now = {0L};
        PacketGate.setClockForTests(() -> now[0]);
        Object owner = new Object();
        PacketGate.setDelay(owner, () -> 10_000_000L);
        PacketGate.hold(owner, 20_000_000L, false);
        Packet<?> held = swing(InteractionHand.MAIN_HAND);
        assertTrue(PacketGate.submit(held, null, sender));
        now[0] = 20_000_000L;
        assertFalse(PacketGate.submit(passThrough(4), null, sender));
        assertEquals(List.of(held), sent);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void reentrantSenderKeepsWireOrderOnReleaseAndFlush() {
        long[] now = {0L};
        PacketGate.setClockForTests(() -> now[0]);
        List<Packet<?>> wire = new ArrayList<>();
        PacketGate.Sender[] reentrant = new PacketGate.Sender[1];
        // Mirrors ConnectionSendMixin: a flushed packet re-enters submit and leaves when submit returns false.
        reentrant[0] = (packet, listener) -> {
            if (!PacketGate.submit(packet, listener, reentrant[0])) wire.add(packet);
        };
        Object holder = new Object();
        Packet<?> a = swing(InteractionHand.MAIN_HAND);
        Packet<?> b = swing(InteractionHand.OFF_HAND);
        PacketGate.hold(holder, 1_000_000_000L, false);
        assertTrue(PacketGate.submit(a, null, reentrant[0]));
        assertTrue(PacketGate.submit(b, null, reentrant[0]));
        PacketGate.release(holder);
        assertEquals(List.of(a, b), wire);

        wire.clear();
        Object delayer = new Object();
        PacketGate.setDelay(delayer, () -> 100_000_000L);
        Packet<?> c = swing(InteractionHand.MAIN_HAND);
        Packet<?> d = swing(InteractionHand.OFF_HAND);
        assertTrue(PacketGate.submit(c, null, reentrant[0]));
        assertTrue(PacketGate.submit(d, null, reentrant[0]));
        now[0] = 100_000_000L;
        // a passing packet triggers flushDue; flushed packets re-enter submit and then go on the wire in order
        assertFalse(PacketGate.submit(passThrough(9), null, reentrant[0]));
        assertEquals(List.of(c, d), wire);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void resetPreservingRepliesKeepsWireOrderWithReentrantSender() {
        long[] now = {0L};
        PacketGate.setClockForTests(() -> now[0]);
        List<Packet<?>> wire = new ArrayList<>();
        PacketGate.Sender[] reentrant = new PacketGate.Sender[1];
        reentrant[0] = (packet, listener) -> {
            if (!PacketGate.submit(packet, listener, reentrant[0])) wire.add(packet);
        };
        Object owner = new Object();
        PacketGate.setDelay(owner, () -> 100_000_000L);
        Packet<?> first = swing(InteractionHand.MAIN_HAND);
        Packet<?> pong = new ServerboundPongPacket(3);
        Packet<?> second = swing(InteractionHand.OFF_HAND);
        Packet<?> keepAlive = new ServerboundKeepAlivePacket(4L);
        assertTrue(PacketGate.submit(first, null, reentrant[0]));
        assertTrue(PacketGate.submit(pong, null, reentrant[0]));
        assertTrue(PacketGate.submit(second, null, reentrant[0]));
        assertTrue(PacketGate.submit(keepAlive, null, reentrant[0]));
        assertEquals(4, PacketGate.pending());
        PacketGate.resetPreservingReplies();
        assertEquals(List.of(pong, keepAlive), wire);
        assertEquals(0, PacketGate.pending());
        // the reset cleared the delay source and ended flushing, so a later packet passes to the game
        Packet<?> later = swing(InteractionHand.MAIN_HAND);
        assertFalse(PacketGate.submit(later, null, reentrant[0]));
        assertEquals(List.of(pong, keepAlive), wire);
    }

    @Test
    void actionOnlyHoldKeepsActionsButLetsMovementAndOtherPacketsPass() {
        Object owner = new Object();
        Packet<?> action = action();
        PacketGate.holdActionOnly(owner, 1_000_000_000L);
        Packet<?> swing = swing(InteractionHand.MAIN_HAND);
        assertFalse(PacketGate.submit(swing, null, sender)); // no use waiting: a swing on its own passes
        assertTrue(PacketGate.submit(action, null, sender));
        assertFalse(PacketGate.submit(movement(), null, sender));
        assertFalse(PacketGate.submit(ServerboundClientTickEndPacket.INSTANCE, null, sender));
        assertFalse(PacketGate.submit(new ServerboundKeepAlivePacket(1L), null, sender));
        assertEquals(1, PacketGate.pending());
        assertEquals(0, sent.size());
        PacketGate.release(owner);
        assertEquals(List.of(action), sent);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void swingWaitsBehindTheUseItBelongsTo() {
        // the game sends a block's use and then its swing; NoCheatPlus counts swings between blocks, so a swing let
        // through ahead of its held use flags BLOCKPLACE_NOSWING
        Object owner = new Object();
        Packet<?> use = action();
        Packet<?> swing = swing(InteractionHand.MAIN_HAND);
        PacketGate.holdActionOnly(owner, 1_000_000_000L);
        assertTrue(PacketGate.submit(use, null, sender));
        assertTrue(PacketGate.submit(swing, null, sender));
        assertFalse(PacketGate.submit(movement(), null, sender));
        assertEquals(2, PacketGate.pending());
        PacketGate.release(owner);
        assertEquals(List.of(use, swing), sent);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void actionOnlyHoldExpiresAtDeadline() {
        long[] now = {0L};
        PacketGate.setClockForTests(() -> now[0]);
        Object owner = new Object();
        Packet<?> action = action();
        PacketGate.holdActionOnly(owner, 50_000_000L);
        assertTrue(PacketGate.submit(action, null, sender));
        now[0] = 49_999_999L;
        assertFalse(PacketGate.submit(movement(), null, sender));
        assertEquals(0, sent.size());
        assertEquals(1, PacketGate.pending());
        now[0] = 50_000_000L;
        assertFalse(PacketGate.submit(movement(), null, sender));
        assertEquals(List.of(action), sent);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void actionOnlyHoldRefreshExtendsDeadline() {
        long[] now = {0L};
        PacketGate.setClockForTests(() -> now[0]);
        Object owner = new Object();
        Packet<?> action = action();
        PacketGate.holdActionOnly(owner, 50_000_000L);
        assertTrue(PacketGate.submit(action, null, sender));
        now[0] = 40_000_000L;
        PacketGate.holdActionOnly(owner, 50_000_000L);
        now[0] = 60_000_000L;
        assertFalse(PacketGate.submit(movement(), null, sender));
        assertEquals(0, sent.size());
        now[0] = 90_000_000L;
        assertFalse(PacketGate.submit(movement(), null, sender));
        assertEquals(List.of(action), sent);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void actionOnlyHoldDoesNotBlockOlderDelayedHead() {
        long[] now = {0L};
        PacketGate.setClockForTests(() -> now[0]);
        Object delayer = new Object();
        Object owner = new Object();
        PacketGate.setDelay(delayer, () -> 100_000_000L);
        Packet<?> move = movement();
        assertTrue(PacketGate.submit(move, null, sender));
        now[0] = 20_000_000L;
        PacketGate.holdActionOnly(owner, 1_000_000_000L);
        Packet<?> action = action();
        assertTrue(PacketGate.submit(action, null, sender));
        now[0] = 100_000_000L;
        assertFalse(PacketGate.submit(passThrough(5), null, sender));
        assertEquals(List.of(move), sent);
        assertEquals(1, PacketGate.pending());
        now[0] = 120_000_000L;
        PacketGate.release(owner);
        assertEquals(List.of(move, action), sent);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void heldActionDoesNotBlockLaterDelayedMovement() {
        long[] now = {0L};
        PacketGate.setClockForTests(() -> now[0]);
        Object delayer = new Object();
        Object owner = new Object();
        PacketGate.setDelay(delayer, () -> 100_000_000L);
        PacketGate.holdActionOnly(owner, 200_000_000L);
        Packet<?> action = action();
        Packet<?> move = movement();
        assertTrue(PacketGate.submit(action, null, sender));
        now[0] = 10_000_000L;
        assertTrue(PacketGate.submit(move, null, sender));
        now[0] = 110_000_000L;
        assertFalse(PacketGate.submit(passThrough(6), null, sender));
        assertEquals(List.of(move), sent);
        assertEquals(1, PacketGate.pending());
        now[0] = 199_999_999L;
        assertFalse(PacketGate.submit(passThrough(6), null, sender));
        assertEquals(List.of(move), sent);
        assertEquals(1, PacketGate.pending());
        now[0] = 200_000_000L;
        assertFalse(PacketGate.submit(passThrough(6), null, sender));
        assertEquals(List.of(move, action), sent);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void fullHoldStillBlocksMovementDuringActionOnlyHold() {
        Object actionOwner = new Object();
        Object fullOwner = new Object();
        PacketGate.holdActionOnly(actionOwner, 1_000_000_000L);
        PacketGate.hold(fullOwner, 1_000_000_000L, false);
        Packet<?> action = action();
        Packet<?> move = movement();
        assertTrue(PacketGate.submit(action, null, sender));
        assertTrue(PacketGate.submit(move, null, sender));
        assertEquals(2, PacketGate.pending());
        PacketGate.release(actionOwner);
        assertEquals(0, sent.size());
        assertEquals(2, PacketGate.pending());
        PacketGate.release(fullOwner);
        assertEquals(List.of(action, move), sent);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void resetClearsActionOnlyHoldAndChangesGeneration() {
        long before = PacketGate.resetGeneration();
        Object owner = new Object();
        PacketGate.holdActionOnly(owner, 1_000_000_000L);
        assertTrue(PacketGate.submit(action(), null, sender));
        PacketGate.reset();
        assertTrue(PacketGate.resetGeneration() > before);
        assertEquals(0, PacketGate.pending());
        assertEquals(0, sent.size());
        assertFalse(PacketGate.submit(action(), null, sender));
        assertEquals(0, sent.size());
        long mid = PacketGate.resetGeneration();
        PacketGate.resetPreservingReplies();
        assertTrue(PacketGate.resetGeneration() > mid);
    }

    @Test
    void actionHoldDeadlineFlushesOnSchedulerWithoutAnotherSend() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        List<Packet<?>> wire = new CopyOnWriteArrayList<>();
        PacketGate.Sender async = (packet, listener) -> {
            wire.add(packet);
            done.countDown();
        };
        Object owner = new Object();
        Packet<?> action = action();
        PacketGate.holdActionOnly(owner, 300_000_000L);
        assertTrue(PacketGate.submit(action, null, async));
        assertEquals(1, PacketGate.pending());
        assertTrue(done.await(2, TimeUnit.SECONDS));
        assertEquals(List.of(action), wire);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void delayedPacketFlushesOnSchedulerWithoutAnotherSend() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        List<Packet<?>> wire = new CopyOnWriteArrayList<>();
        PacketGate.Sender async = (packet, listener) -> {
            wire.add(packet);
            done.countDown();
        };
        Object owner = new Object();
        PacketGate.setDelay(owner, () -> 250_000_000L);
        Packet<?> move = movement();
        assertTrue(PacketGate.submit(move, null, async));
        assertEquals(1, PacketGate.pending());
        assertTrue(done.await(2, TimeUnit.SECONDS));
        assertEquals(List.of(move), wire);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void movementScopeHoldsOnlyMovement() {
        Object owner = new Object();
        Packet<?> move = movement();
        Packet<?> hit = swing(InteractionHand.MAIN_HAND);
        PacketGate.hold(owner, 1_000_000_000L, false, PacketGate.Scope.MOVEMENT);
        assertTrue(PacketGate.submit(move, null, sender));
        assertFalse(PacketGate.submit(hit, null, sender));
        assertFalse(PacketGate.submit(ServerboundClientTickEndPacket.INSTANCE, null, sender));
        // Packets the gate passes are sent by the caller; only the held movement waits for the release.
        assertEquals(1, PacketGate.pending());
        PacketGate.release(owner);
        assertEquals(List.of(move), sent);
    }

    @Test
    void allScopeHoldsTickEndAndLatencyRepliesButNotKeepalive() {
        Object owner = new Object();
        Packet<?> move = movement();
        Packet<?> pong = new ServerboundPongPacket(11);
        Packet<?> keepAlive = new ServerboundKeepAlivePacket(12L);
        PacketGate.hold(owner, 1_000_000_000L, false, PacketGate.Scope.ALL);
        assertTrue(PacketGate.submit(move, null, sender));
        assertTrue(PacketGate.submit(ServerboundClientTickEndPacket.INSTANCE, null, sender));
        assertTrue(PacketGate.submit(pong, null, sender));
        assertFalse(PacketGate.submit(keepAlive, null, sender));
        assertFalse(PacketGate.submit(passThrough(3), null, sender));
        assertEquals(3, PacketGate.pending());
        PacketGate.release(owner);
        assertEquals(List.of(move, ServerboundClientTickEndPacket.INSTANCE, pong), sent);
    }

    @Test
    void refreshingAHoldKeepsTheWiderScope() {
        Object owner = new Object();
        PacketGate.hold(owner, 1_000_000_000L, false, PacketGate.Scope.ALL);
        PacketGate.hold(owner, 1_000_000_000L, false, PacketGate.Scope.MOVEMENT);
        assertTrue(PacketGate.submit(ServerboundClientTickEndPacket.INSTANCE, null, sender));
        assertTrue(PacketGate.holding(owner));
    }

    @Test
    void delayedPacketNotCoveredByAHoldStillLeavesOnTime() {
        long[] now = {0L};
        PacketGate.setClockForTests(() -> now[0]);
        Object delayer = new Object();
        Object holder = new Object();
        PacketGate.setDelay(delayer, () -> 100_000_000L);
        PacketGate.hold(holder, 1_000_000_000L, false, PacketGate.Scope.MOVEMENT);
        Packet<?> move = movement();
        Packet<?> keepAlive = new ServerboundKeepAlivePacket(7L);
        assertTrue(PacketGate.submit(move, null, sender));
        assertTrue(PacketGate.submit(keepAlive, null, sender));
        assertEquals(2, PacketGate.pending());
        now[0] = 100_000_000L;
        assertFalse(PacketGate.submit(passThrough(1), null, sender));
        assertEquals(List.of(keepAlive), sent, "the hold only covers movement");
        assertEquals(1, PacketGate.pending());
        PacketGate.release(holder);
        assertEquals(List.of(keepAlive, move), sent);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void delayedPacketNotCoveredByAHoldFlushesOnScheduler() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        List<Packet<?>> wire = new CopyOnWriteArrayList<>();
        PacketGate.Sender async = (packet, listener) -> {
            wire.add(packet);
            done.countDown();
        };
        Object delayer = new Object();
        Object holder = new Object();
        PacketGate.setDelay(delayer, () -> 250_000_000L);
        PacketGate.hold(holder, 1_000_000_000L, false, PacketGate.Scope.MOVEMENT);
        Packet<?> move = movement();
        Packet<?> pong = new ServerboundPongPacket(4);
        assertTrue(PacketGate.submit(move, null, async));
        assertTrue(PacketGate.submit(pong, null, async));
        assertTrue(done.await(2, TimeUnit.SECONDS));
        assertEquals(List.of(pong), wire);
        PacketGate.release(holder);
        assertEquals(List.of(pong, move), wire);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void clearingADelaySourceDoesNotLetANewerPacketOvertake() {
        long[] now = {0L};
        PacketGate.setClockForTests(() -> now[0]);
        Object owner = new Object();
        PacketGate.setDelay(owner, () -> 100_000_000L);
        Packet<?> first = swing(InteractionHand.MAIN_HAND);
        assertTrue(PacketGate.submit(first, null, sender));
        now[0] = 10_000_000L;
        PacketGate.clearDelay(owner);
        Packet<?> second = swing(InteractionHand.OFF_HAND);
        assertTrue(PacketGate.submit(second, null, sender));
        assertEquals(2, PacketGate.pending());
        assertEquals(0, sent.size());
        now[0] = 100_000_000L;
        assertFalse(PacketGate.submit(passThrough(7), null, sender));
        assertEquals(List.of(first, second), sent);
        assertEquals(0, PacketGate.pending());
    }

    @Test
    void onlyJumpsPastEightBlocksCountAsATeleportMove() {
        assertFalse(PacketGate.teleportJump(4.5, 0, 0));
        assertFalse(PacketGate.teleportJump(8.0, 0, 0));
        assertTrue(PacketGate.teleportJump(8.01, 0, 0));
        assertTrue(PacketGate.teleportJump(5, 5, 5));
    }

    private static Packet<?> action() {
        return new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM,
                BlockPos.ZERO, Direction.DOWN);
    }

    private static Packet<?> movement() {
        return new ServerboundMovePlayerPacket.StatusOnly(false, false);
    }

    private static Packet<?> swing(InteractionHand hand) {
        return ServerboundPunchPacket.INSTANCE;
    }

    private static Packet<?> passThrough(int teleportId) {
        return new ServerboundAcceptTeleportationPacket(teleportId, 0, 0, 0, 0, 0);
    }
}
