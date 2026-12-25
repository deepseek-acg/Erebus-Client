package dev.erebus.client.input;

import dev.erebus.client.module.combat.KnockbackDelay;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;

/**
 * Holds incoming game packets for Blink (Bi-directional) and KnockbackDelay, in one ordered queue so neither can put a
 * packet ahead of an older one. The hook is the task the network thread hands to the game thread
 * ({@code PacketProcessor$ListenerAndPacket.handle()}), so a held packet is replayed later through the same vanilla
 * path, with its accepting check and error handling. Keepalives and disconnects are answered on the network thread
 * and never reach this queue, so a hold cannot time the connection out.
 *
 * <p>A hold freezes everything the server says after it starts: other players' movement, block changes, health, the
 * latency probes anticheats use to match their packets to yours, and knockback. Replaying all of it in order
 * makes the hold look like a lag spike rather than a skipped packet. A login, respawn or configuration switch, or a
 * change of connection or player, ends every hold: the queue is replayed before the switch (or dropped if the
 * connection it belongs to is gone).
 */
public final class InboundGate {
    /** At this many queued tasks every hold ends, so a forgotten hold cannot grow the queue without bound. */
    static final int MAX_QUEUED = 8192;

    private static final InboundHolds<InboundPacketTask> holds = new InboundHolds<>(MAX_QUEUED);
    private static ClientPacketListener queuedFor;
    private static LocalPlayer queuedPlayer;

    private InboundGate() {
    }

    /**
     * Called at the head of every incoming task on the game thread. Returns true when the task was queued and its
     * handler must not run now.
     */
    public static boolean intercept(InboundPacketTask task) {
        Minecraft mc = Minecraft.getInstance();
        if (task == null || !mc.isSameThread()) return false;
        ClientPacketListener conn = mc.getConnection();
        if (conn == null || task.erebus$listener() != conn || mc.player == null) {
            // Not the play connection (login or configuration traffic) or no world: never held.
            if (!holds.replaying()) dropIfStale(mc);
            return false;
        }
        if (!holds.replaying()) {
            dropIfStale(mc);
            if (endsHolds(task.erebus$packet()) && (holds.holding() || holds.size() > 0)) {
                // Everything held arrived before the switch: run it first, in order, then let the switch run.
                holds.releaseAll();
                holds.drain(InboundGate::replay);
            }
        }
        long now = System.nanoTime();
        // Read before the offer: a task queued into a hold that was already running can end it early, but the task
        // that starts a hold must not end that same hold.
        boolean knockbackHeld = !holds.replaying() && KnockbackDelay.holdsBefore(now);
        boolean queued = holds.offer(task, now, t -> KnockbackDelay.startsHold(t, now), InboundGate::replay);
        if (queued) {
            queuedFor = conn;
            queuedPlayer = mc.player;
            // Replays the queue at once, this task included, when it ends the hold (low health, the knockback limit,
            // the target dying or leaving).
            if (knockbackHeld) KnockbackDelay.queuedDuringHold(task);
        }
        return queued;
    }

    /** Holds for {@code owner} until {@code deadlineNanos} (a {@link System#nanoTime()} value), or refreshes it. */
    public static void hold(Object owner, long deadlineNanos) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread() || mc.getConnection() == null || mc.player == null) return;
        dropIfStale(mc);
        holds.hold(owner, deadlineNanos);
        queuedFor = mc.getConnection();
        queuedPlayer = mc.player;
    }

    /** Whether {@code owner} holds. */
    public static boolean holding(Object owner) {
        return holds.holding(owner);
    }

    /**
     * Runs the task that started a hold now, while the holds stay on, when it is the oldest task waiting and
     * {@code owner} holds. KnockbackDelay uses it to apply your knockback at your attack and keep the rest queued
     * until the attack has gone out. Returns whether it ran.
     */
    public static boolean replayTrigger(Object owner) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread() || !holds.holding(owner)) return false;
        dropIfStale(mc);
        return holds.replayFrontTrigger(InboundGate::replay);
    }

    /** Whether {@code owner} holds and its deadline is still ahead of {@code nowNanos}. */
    public static boolean holdingUntilAfter(Object owner, long nowNanos) {
        return holds.holding(owner) && holds.deadline(owner) - nowNanos > 0;
    }

    /** Whether the queue is being replayed right now: the task being handled is a held one running late. */
    public static boolean replaying() {
        return holds.replaying();
    }

    /** Whether anything holds. */
    public static boolean holding() {
        return holds.holding();
    }

    /** How many incoming tasks are waiting. */
    public static int pending() {
        return holds.size();
    }

    /**
     * Ends {@code owner}'s hold. When it was the last one, the queue is replayed now, in order, if this is the game
     * thread and the connection it was held on is still the live one; otherwise at the next tick or dropped. During a
     * client tick it always waits for the next one's start (see {@link InboundHolds#settle}).
     */
    public static void release(Object owner) {
        if (!holds.release(owner)) return;
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) return;
        dropIfStale(mc);
        holds.settle(InboundGate::replay);
    }

    /**
     * At the start of every client tick, before anything sends a packet: ends holds whose deadline passed and replays
     * the queue when nothing holds any more.
     */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        dropIfStale(mc);
        if (holds.replaying()) return;
        holds.beginTick(System.nanoTime(), InboundGate::replay);
    }

    /** At the end of every client tick, after its last packet. */
    public static void tickEnded() {
        holds.endTick();
    }

    /** Whether a client tick is running, so an answer to the server sent now could land behind an attack. */
    public static boolean inTick() {
        return holds.inTick();
    }

    /** Drops the queue and holds when the connection or player they belong to is gone. */
    private static void dropIfStale(Minecraft mc) {
        if (!holds.holding() && holds.size() == 0) return;
        if (mc.getConnection() == null || mc.player == null || mc.getConnection() != queuedFor
                || mc.player != queuedPlayer) {
            holds.clear();
            queuedFor = null;
            queuedPlayer = null;
        }
    }

    private static void replay(InboundPacketTask task) {
        task.erebus$replay();
    }

    /**
     * Packets that start a new world or protocol state. Held packets from before them would land in the wrong world,
     * so the holds end and the queue is replayed first; the switch itself then runs at once.
     */
    private static boolean endsHolds(Packet<?> packet) {
        if (packet instanceof ClientboundBundlePacket bundle) {
            for (Packet<?> sub : bundle.subPackets()) {
                if (endsHolds(sub)) return true;
            }
            return false;
        }
        return packet instanceof ClientboundStartConfigurationPacket
                || packet instanceof ClientboundLoginPacket
                || packet instanceof ClientboundRespawnPacket;
    }
}
