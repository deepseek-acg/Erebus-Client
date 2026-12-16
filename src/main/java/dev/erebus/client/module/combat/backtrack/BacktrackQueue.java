package dev.erebus.client.module.combat.backtrack;

import net.minecraft.network.protocol.Packet;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * FIFO queue of original incoming target packets with their arrival times. All calls run on the client thread. The cap
 * keeps a stuck hold from growing without bound.
 */
public final class BacktrackQueue {
    /** Most packets one hold may queue before its owner flushes it. */
    static final int MAX_PACKETS = 32;

    /** One held packet and the {@code System.nanoTime()} at which it arrived. */
    private record Entry(Packet<?> packet, long receivedNanos) {
    }

    private final ArrayDeque<Entry> entries = new ArrayDeque<>();

    int size() {
        return entries.size();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    /** Adds a packet at the back; false when the queue is full or the packet is null. */
    public boolean offer(Packet<?> packet, long nowNanos) {
        if (packet == null || entries.size() >= MAX_PACKETS) return false;
        entries.addLast(new Entry(packet, nowNanos));
        return true;
    }

    /** Removes packets from the front, in order, once their age reaches {@code delayNanos}. */
    public List<Packet<?>> takeExpired(long nowNanos, long delayNanos) {
        return takeExpired(nowNanos, delayNanos, Integer.MAX_VALUE);
    }

    /**
     * Removes at most {@code maxPackets} packets from the front, in order, once their age reaches {@code delayNanos}.
     * A positive limit stops one tick from replaying a large stale batch all at once.
     */
    public List<Packet<?>> takeExpired(long nowNanos, long delayNanos, int maxPackets) {
        long delay = Math.max(0, delayNanos);
        int limit = Math.max(0, maxPackets);
        List<Packet<?>> out = new ArrayList<>();
        while (!entries.isEmpty() && out.size() < limit
                && nowNanos - entries.peekFirst().receivedNanos() >= delay) {
            out.add(entries.pollFirst().packet());
        }
        return out;
    }

    /** Age of the oldest held packet at {@code nowNanos}, or -1 when the queue is empty. */
    public long oldestAgeNanos(long nowNanos) {
        Entry first = entries.peekFirst();
        return first == null ? -1 : nowNanos - first.receivedNanos();
    }

    /** Removes every packet in arrival order. */
    public List<Packet<?>> drainAll() {
        List<Packet<?>> out = new ArrayList<>(entries.size());
        Entry entry;
        while ((entry = entries.pollFirst()) != null) out.add(entry.packet());
        return out;
    }

    /** Drops every packet without replaying it. */
    public void clear() {
        entries.clear();
    }
}
