package dev.erebus.client.module.combat.backtrack;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.world.InteractionHand;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure Backtrack queue: FIFO order, timed expiry, cap and clearing. */
class BacktrackQueueTest {
    @Test
    void keepsPacketsInArrivalOrder() {
        BacktrackQueue queue = new BacktrackQueue();
        Packet<?> first = packet();
        Packet<?> second = packet();
        Packet<?> third = packet();
        assertTrue(queue.offer(first, 1));
        assertTrue(queue.offer(second, 2));
        assertTrue(queue.offer(third, 3));
        assertEquals(3, queue.size());
        assertEquals(List.of(first, second, third), queue.drainAll());
        assertTrue(queue.isEmpty());
    }

    @Test
    void takeExpiredFlushesOnlyDuePacketsInOrder() {
        BacktrackQueue queue = new BacktrackQueue();
        Packet<?> first = packet();
        Packet<?> second = packet();
        Packet<?> third = packet();
        queue.offer(first, 0);
        queue.offer(second, 100_000_000L);
        queue.offer(third, 200_000_000L);

        List<Packet<?>> due = queue.takeExpired(250_000_000L, 150_000_000L);
        assertEquals(List.of(first, second), due);
        assertEquals(1, queue.size());
        assertEquals(List.of(third), queue.drainAll());
    }

    @Test
    void capRefusesMoreUntilDrained() {
        BacktrackQueue queue = new BacktrackQueue();
        for (int i = 0; i < BacktrackQueue.MAX_PACKETS; i++) {
            assertTrue(queue.offer(packet(), i));
        }
        assertEquals(32, BacktrackQueue.MAX_PACKETS);
        assertEquals(BacktrackQueue.MAX_PACKETS, queue.size());
        assertFalse(queue.offer(packet(), 999));
        assertEquals(BacktrackQueue.MAX_PACKETS, queue.drainAll().size());
        assertTrue(queue.offer(packet(), 1000));
        assertEquals(1, queue.size());
    }

    @Test
    void takeExpiredCanLimitOneTickReplayBatch() {
        BacktrackQueue queue = new BacktrackQueue();
        for (int i = 0; i < 12; i++) queue.offer(packet(), i);
        List<Packet<?>> first = queue.takeExpired(1000, 100, 5);
        assertEquals(5, first.size());
        assertEquals(7, queue.size());
        List<Packet<?>> second = queue.takeExpired(1000, 100, 5);
        assertEquals(5, second.size());
        assertEquals(2, queue.size());
        assertEquals(2, queue.drainAll().size());
    }

    @Test
    void oldestAgeTracksTheFrontPacket() {
        BacktrackQueue queue = new BacktrackQueue();
        assertEquals(-1, queue.oldestAgeNanos(1000));
        queue.offer(packet(), 100);
        queue.offer(packet(), 200);
        assertEquals(900, queue.oldestAgeNanos(1000));
        queue.takeExpired(1000, 0, 1);
        assertEquals(800, queue.oldestAgeNanos(1000));
    }

    @Test
    void clearDropsEverything() {
        BacktrackQueue queue = new BacktrackQueue();
        queue.offer(packet(), 0);
        queue.offer(packet(), 1);
        queue.clear();
        assertTrue(queue.isEmpty());
        assertEquals(0, queue.size());
        assertTrue(queue.drainAll().isEmpty());
    }

    private static Packet<?> packet() {
        return new ServerboundSwingPacket(InteractionHand.MAIN_HAND);
    }
}
