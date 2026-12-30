package dev.erebus.client.input;

import io.netty.channel.ChannelFutureListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.network.protocol.cookie.ServerboundCookieResponsePacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundChatAckPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundCommandSuggestionPacket;
import net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundEditBookPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundPaddleBoatPacket;
import net.minecraft.network.protocol.game.ServerboundPickItemFromBlockPacket;
import net.minecraft.network.protocol.game.ServerboundPickItemFromEntityPacket;
import net.minecraft.network.protocol.game.ServerboundPlaceRecipePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundRecipeBookChangeSettingsPacket;
import net.minecraft.network.protocol.game.ServerboundRecipeBookSeenRecipePacket;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.network.protocol.game.ServerboundSeenAdvancementsPacket;
import net.minecraft.network.protocol.game.ServerboundSelectBundleItemPacket;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.network.protocol.game.ServerboundSetBeaconPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.network.protocol.game.ServerboundTeleportToEntityPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Holds outgoing game packets for modules that need the server to see an older state or a delayed stream. One FIFO
 * serves every owner, so packets never overtake each other between Block Hit's Lag and FakeLag.
 *
 * <p>A hold holds the packets in its {@link Scope} (movement only, movement and actions, or every delayable play packet
 * but keepalive replies; Blink uses the first and last, Block Hit's Lag the last) until the last hold is released; one
 * marked {@code flushOnAttack} ends as soon as an interact packet reaches the gate, after that packet has been put
 * behind the held ones. One that is not marked keeps its share of the queue until its own timer runs out. Packets no
 * hold covers may pass a held or delayed stream; that is the safety boundary. Packet order inside the held stream is
 * still first in, first out.
 *
 * <p>FakeLag registers a per-owner delay source instead. Delayed packets carry their own due time, stamped when they
 * enter the queue, so a later packet can never overtake an earlier one even when the delay changes. The due-aware
 * flush sends due packets in FIFO order; a full hold keeps back only the packets its scope covers, so a delayed
 * reply or other packet the hold does not cover (a keepalive reply during Blink, for example) still leaves on its
 * due time. On overflow the gate marks queued packets due and flushes in order, so a normal FakeLag stream never
 * has bursts.
 *
 * <p>While the real clock is in use, a single daemon scheduler wakes the gate at the next relevant due time (the due
 * time of the FIFO head, or the end of the holds that block it), so delayed packets and expired holds leave on time
 * instead of waiting for the next client tick or the next send. The client tick and send hook still check due packets
 * as a fallback. Tests inject a clock; with a test clock the scheduler is not used and tests drive time themselves.
 *
 * <p>Only play packets in a fixed list are delayed: gameplay packets such as movement, container clicks, chat and
 * tick end, plus the serverbound replies used to measure latency (keepalive, pong, cookie and resource-pack
 * replies). Delaying those replies too keeps the latency the server measures in step with the delayed stream.
 * Login, configuration, teleport acceptance, player-loaded, client commands, chat signing session setup and custom
 * payloads always pass, so a hold cannot time out the connection or block protocol setup. Every owner hold has a
 * deadline and the queue has a hard cap, so a stalled module can never grow it without bound. A server teleport,
 * respawn, dimension change or large position correction sends the whole queue at once, in order and ahead of the
 * answer to the teleport ({@link #resetSending()}); a disconnect drops it. {@link #resetGeneration()} changes on every
 * reset so delay sources such as FakeLag can restart from zero instead of holding new movement behind the old delay.
 */
public final class PacketGate {
    /** Sends one packet back through the connection. Given by the connection mixin on every send. */
    @FunctionalInterface
    public interface Sender {
        void send(Packet<?> packet, ChannelFutureListener listener);
    }

    private static final class Held {
        final Packet<?> packet;
        final ChannelFutureListener listener;
        long dueNanos;

        Held(Packet<?> packet, ChannelFutureListener listener, long dueNanos) {
            this.packet = packet;
            this.listener = listener;
            this.dueNanos = dueNanos;
        }
    }

    /** Which outgoing packets a full hold keeps back. */
    public enum Scope {
        /** Only position packets: player movement, vehicle movement and boat paddling. */
        MOVEMENT,
        /** Movement and every action in the world: use, attack, swing, player commands and input. */
        GAMEPLAY,
        /**
         * Every delayable play packet: gameplay, tick end, slot changes, containers, chat and the latency replies.
         * Keepalive replies still pass, so a long hold cannot time the connection out.
         */
        ALL;

        boolean holds(Packet<?> packet) {
            return switch (this) {
                case MOVEMENT -> packet instanceof ServerboundMovePlayerPacket
                        || packet instanceof ServerboundMoveVehiclePacket
                        || packet instanceof ServerboundPaddleBoatPacket;
                case GAMEPLAY -> holdable(packet);
                case ALL -> delayable(packet) && !(packet instanceof ServerboundKeepAlivePacket);
            };
        }
    }

    private record Hold(long deadlineNanos, boolean flushOnAttack, Scope scope) {
        Hold refreshed(long deadlineNanos, boolean flushOnAttack, Scope scope) {
            // Two calls for one owner keep the wider of the two scopes.
            Scope wider = scope.ordinal() > this.scope.ordinal() ? scope : this.scope;
            return new Hold(deadlineNanos, this.flushOnAttack || flushOnAttack, wider);
        }
    }

    private static final Object LOCK = new Object();
    /** Bound on queued packets; on overflow the gate flushes in order or lets the current packet pass. */
    private static final int MAX_QUEUED = 4096;
    private static final long NOT_SCHEDULED = Long.MIN_VALUE;
    private static final LongSupplier SYSTEM_CLOCK = System::nanoTime;

    private static final ArrayDeque<Held> queue = new ArrayDeque<>();
    private static final Map<Object, Hold> holds = new LinkedHashMap<>();
    private static final Map<Object, LongSupplier> delays = new LinkedHashMap<>();
    private static Sender sender;
    private static boolean flushing;

    /** Time source; replaced only by tests so delay rules can be checked without sleeping. */
    static LongSupplier clock = SYSTEM_CLOCK;

    /** Counts resets, so delay sources can tell when the gate dropped them and the queue. */
    private static volatile long generation;

    /** Single daemon thread that wakes the gate at its next due time. Created only when the real clock needs it. */
    private static ScheduledThreadPoolExecutor scheduler;
    private static ScheduledFuture<?> scheduledFlush;
    private static long scheduledForNanos = NOT_SCHEDULED;

    // Where the player was on the last tick, to send held packets off across a teleport or respawn.
    private static LocalPlayer lastPlayer;
    private static ResourceKey<Level> lastDimension;
    private static double lastX, lastY, lastZ;
    private static boolean havePos;
    /** Generation seen at the last tick, so a teleport reset is not repeated as a large move. */
    private static long lastTickGeneration;

    private PacketGate() {
    }

    /** Replaces the time source for tests; null restores {@link System#nanoTime()}. */
    static void setClockForTests(LongSupplier testClock) {
        synchronized (LOCK) {
            cancelScheduleLocked();
            clock = testClock == null ? SYSTEM_CLOCK : testClock;
        }
    }

    /** How many times the gate has been reset. Used by delay sources to restart smoothly after a reset. */
    public static long resetGeneration() {
        return generation;
    }

    /**
     * Holds outgoing game packets for {@code owner} until {@link #release(Object)} or {@code maxNanos}, whichever
     * comes first. Calling it again for the same owner refreshes the deadline and keeps the flush-on-attack flag.
     *
     * @param flushOnAttack whether the hold ends once an attack packet has been queued after the held packets
     */
    public static void hold(Object owner, long maxNanos, boolean flushOnAttack) {
        hold(owner, maxNanos, flushOnAttack, Scope.GAMEPLAY);
    }

    /**
     * Like {@link #hold(Object, long, boolean)}, holding only the packets in {@code scope}. While any full hold is
     * active the whole queue waits; packets outside every active hold's scope pass straight to the wire.
     */
    public static void hold(Object owner, long maxNanos, boolean flushOnAttack, Scope scope) {
        if (owner == null || maxNanos <= 0 || scope == null) return;
        synchronized (LOCK) {
            long now = clock.getAsLong();
            long deadline = now + maxNanos;
            Hold old = holds.get(owner);
            holds.put(owner, old == null ? new Hold(deadline, flushOnAttack, scope)
                    : old.refreshed(deadline, flushOnAttack, scope));
            scheduleLocked(now);
        }
    }

    /** Whether {@code owner} has a full hold. */
    public static boolean holding(Object owner) {
        synchronized (LOCK) {
            return holds.containsKey(owner);
        }
    }

    /**
     * Registers a per-packet delay for {@code owner}. The source is read on each queued gameplay packet while the
     * gate holds its lock, so it must only read volatile fields and must not touch game state or the gate.
     */
    public static void setDelay(Object owner, LongSupplier nanos) {
        if (owner == null) return;
        synchronized (LOCK) {
            if (nanos == null) delays.remove(owner);
            else delays.put(owner, nanos);
        }
    }

    /** Removes {@code owner}'s delay source. Packets already queued keep their due times. */
    public static void clearDelay(Object owner) {
        setDelay(owner, null);
    }

    /** Ends this owner's holds. Due packets go out now when no remaining hold still blocks them. */
    public static void release(Object owner) {
        if (owner == null) return;
        synchronized (LOCK) {
            if (holds.remove(owner) == null) return;
            long now = clock.getAsLong();
            flushDue(now);
            scheduleLocked(now);
        }
    }

    /**
     * Makes every queued packet due now and sends them in order, unless a full hold still blocks the queue (then
     * they leave as soon as it ends). FakeLag's Dynamic mode uses this to let its delayed stream go at once, so the
     * attack that follows reaches the server right behind the movement that puts you in range.
     */
    public static void releaseDelayed() {
        synchronized (LOCK) {
            if (queue.isEmpty()) return;
            long now = clock.getAsLong();
            accelerateLocked(now);
            flushDue(now);
            scheduleLocked(now);
        }
    }

    /** Drops holds, queued packets and delay sources without sending anything. */
    public static void reset() {
        synchronized (LOCK) {
            resetLocked();
        }
    }

    /**
     * Like {@link #reset()}, but first sends everything queued, in order, whatever holds it. For a teleport, before the
     * client answers it, and for a respawn. That is what a slow connection looks like: the server ignores the movement
     * in there while it waits for your answer to the teleport. The rest has to arrive, because the game sends a change
     * only once: without a lost sprint, key, slot or stopped-using packet the server keeps the old state (Grim then
     * sees you move at the wrong speed), and a lost chat message is just gone.
     */
    public static void resetSending() {
        synchronized (LOCK) {
            Sender s = sender;
            if (s != null && !flushing) {
                flushing = true;
                try {
                    Held held;
                    while ((held = queue.pollFirst()) != null) s.send(held.packet, held.listener);
                } catch (RuntimeException ignored) {
                    // The connection may already be closing; the state is cleared below either way.
                } finally {
                    flushing = false;
                }
            }
            resetLocked();
        }
    }

    private static void resetLocked() {
        holds.clear();
        delays.clear();
        queue.clear();
        flushing = false;
        sender = null;
        generation++;
        cancelScheduleLocked();
    }

    /** Whether anything holds or delays outgoing packets, or some are still waiting to leave. */
    public static boolean busy() {
        synchronized (LOCK) {
            return !holds.isEmpty() || !delays.isEmpty() || !queue.isEmpty();
        }
    }

    /** How many packets are waiting in the gate. */
    public static int pending() {
        synchronized (LOCK) {
            return queue.size();
        }
    }

    /**
     * Once per client tick: ends the queue on a disconnect, respawn, dimension change or large position jump,
     * releases holds whose deadline has passed, and sends delayed packets whose due time has arrived. The scheduler
     * handles due times on time; the connection send hook also checks before every packet, so this mainly keeps an
     * idle queue from lingering and catches the reset conditions.
     */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.getConnection() == null) {
            synchronized (LOCK) {
                if (!holds.isEmpty() || !queue.isEmpty() || !delays.isEmpty()) resetLocked();
            }
            lastPlayer = null;
            lastDimension = null;
            havePos = false;
            return;
        }
        long generationNow = generation;
        ResourceKey<Level> dimension = mc.level.dimension();
        double dx = player.getX() - lastX, dy = player.getY() - lastY, dz = player.getZ() - lastZ;
        // A reset since the last tick (a server teleport or respawn) already dealt with the old position's packets;
        // checking the same jump again would end the holds that started after it.
        boolean movedFar = havePos && generationNow == lastTickGeneration && teleportJump(dx, dy, dz);
        if (player != lastPlayer || dimension != lastDimension && !dimension.equals(lastDimension) || movedFar) {
            resetSending();
        }
        lastPlayer = player;
        lastDimension = dimension;
        lastX = player.getX();
        lastY = player.getY();
        lastZ = player.getZ();
        havePos = true;
        synchronized (LOCK) {
            long now = clock.getAsLong();
            expire(now);
            flushDue(now);
            scheduleLocked(now);
        }
        lastTickGeneration = generation;
    }

    /**
     * Whether a position change in one client tick is too large for normal movement (a riptide burst stays under it)
     * and counts as a teleport-like jump: old queued packets describe the place before the jump.
     */
    static boolean teleportJump(double dx, double dy, double dz) {
        return dx * dx + dy * dy + dz * dz > 64.0;
    }

    /**
     * Called by the connection send mixin before a packet leaves. Returns true when the packet was queued and the
     * original send must be cancelled.
     */
    public static boolean submit(Packet<?> packet, ChannelFutureListener listener, Sender s) {
        synchronized (LOCK) {
            // A packet sent by flushDue re-enters through the connection mixin: let it pass straight to the wire.
            if (flushing) return false;
            sender = s;
            long now = clock.getAsLong();
            expire(now);
            flushDue(now);

            boolean attack = packet instanceof ServerboundAttackPacket || packet instanceof ServerboundInteractPacket;
            boolean heldByFull = !holds.isEmpty() && heldByAnyHold(packet);
            boolean delayEligible = delayable(packet);
            long delayNanos = delayEligible && !delays.isEmpty() ? effectiveDelayNanos() : 0;

            // Even with the delay source gone, a packet behind an earlier delayed one must wait for it.
            boolean wouldOvertake = delayEligible && !queue.isEmpty() && queue.peekLast().dueNanos > now;
            boolean delayQueue = delayEligible && (delayNanos > 0 || wouldOvertake);

            if (heldByFull || delayQueue) {
                if (queue.size() >= MAX_QUEUED) {
                    if (holds.isEmpty()) {
                        accelerateLocked(now);
                        flushDue(now);
                    }
                    if (queue.size() >= MAX_QUEUED) {
                        scheduleLocked(now);
                        return false;
                    }
                }
                long due = now + (delayQueue ? delayNanos : 0);
                if (!queue.isEmpty()) due = Math.max(due, queue.peekLast().dueNanos);
                queue.addLast(new Held(packet, listener, due));
                if (attack) releaseOnAttack();
                flushDue(now);
                scheduleLocked(now);
                return true;
            }
            if (attack && !holds.isEmpty()) releaseOnAttack();
            flushDue(now);
            scheduleLocked(now);
            return false;
        }
    }

    /** Whether some active full hold's scope covers {@code packet}. Must be called with LOCK held. */
    private static boolean heldByAnyHold(Packet<?> packet) {
        for (Hold hold : holds.values()) {
            if (hold.scope().holds(packet)) return true;
        }
        return false;
    }

    /** Queues only packets that describe where the player is and what they do in the world. */
    private static boolean holdable(Packet<?> packet) {
        return packet instanceof ServerboundMovePlayerPacket
                || packet instanceof ServerboundPlayerActionPacket
                || packet instanceof ServerboundUseItemPacket
                || packet instanceof ServerboundUseItemOnPacket
                || packet instanceof ServerboundAttackPacket
                || packet instanceof ServerboundInteractPacket
                || packet instanceof ServerboundPunchPacket
                || packet instanceof ServerboundPlayerCommandPacket
                || packet instanceof ServerboundPlayerInputPacket;
    }

    /** Replies to the server's latency probes, delayed with play packets so measured ping matches the delay. */
    private static boolean isProtocolReply(Packet<?> packet) {
        return packet instanceof ServerboundKeepAlivePacket
                || packet instanceof ServerboundPongPacket
                || packet instanceof ServerboundCookieResponsePacket
                || packet instanceof ServerboundResourcePackPacket;
    }

    /**
     * Play packets FakeLag may delay: gameplay plus the latency-probe replies above. Protocol-critical packets are
     * deliberately left out: teleport acceptance, player-loaded, client commands, login/configuration traffic, chat
     * signing session setup and custom payloads always pass straight through.
     */
    private static boolean delayable(Packet<?> packet) {
        return holdable(packet)
                || isProtocolReply(packet)
                || packet instanceof ServerboundClientTickEndPacket
                || packet instanceof ServerboundSetCarriedItemPacket
                || packet instanceof ServerboundMoveVehiclePacket
                || packet instanceof ServerboundPaddleBoatPacket
                || packet instanceof ServerboundPlayerAbilitiesPacket
                || packet instanceof ServerboundPickItemFromBlockPacket
                || packet instanceof ServerboundPickItemFromEntityPacket
                || packet instanceof ServerboundContainerClickPacket
                || packet instanceof ServerboundContainerClosePacket
                || packet instanceof ServerboundContainerButtonClickPacket
                || packet instanceof ServerboundChatPacket
                || packet instanceof ServerboundChatCommandPacket
                || packet instanceof ServerboundChatCommandSignedPacket
                || packet instanceof ServerboundChatAckPacket
                || packet instanceof ServerboundTeleportToEntityPacket
                || packet instanceof ServerboundPlaceRecipePacket
                || packet instanceof ServerboundSetCreativeModeSlotPacket
                || packet instanceof ServerboundEditBookPacket
                || packet instanceof ServerboundRenameItemPacket
                || packet instanceof ServerboundSelectTradePacket
                || packet instanceof ServerboundSeenAdvancementsPacket
                || packet instanceof ServerboundRecipeBookChangeSettingsPacket
                || packet instanceof ServerboundRecipeBookSeenRecipePacket
                || packet instanceof ServerboundCommandSuggestionPacket
                || packet instanceof ServerboundSetBeaconPacket
                || packet instanceof ServerboundSignUpdatePacket
                || packet instanceof ServerboundSelectBundleItemPacket;
    }

    /** Maximum delay requested by all active delay sources, in nanoseconds; faulty sources count as zero. */
    private static long effectiveDelayNanos() {
        long max = 0;
        for (LongSupplier source : delays.values()) {
            try {
                max = Math.max(max, source.getAsLong());
            } catch (RuntimeException ignored) {
                // A broken source must never wedge the queue; treat it as no delay.
            }
        }
        return Math.max(0, max);
    }

    /** Drops holds whose deadline is up. Returns true if any went away. */
    private static boolean expire(long now) {
        boolean changed = false;
        Iterator<Map.Entry<Object, Hold>> it = holds.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue().deadlineNanos() <= now) {
                it.remove();
                changed = true;
            }
        }
        return changed;
    }

    /** Ends every hold that asked to be flushed by the next attack packet. */
    private static void releaseOnAttack() {
        holds.entrySet().removeIf(e -> e.getValue().flushOnAttack());
    }

    /** Makes every queued packet due at {@code now}. Must be called with LOCK held. */
    private static void accelerateLocked(long now) {
        for (Held held : queue) held.dueNanos = now;
    }

    /**
     * Sends due entries in queue order. A full hold keeps back only the packets its scope covers: due packets it does
     * not cover still leave on time. Must be called with LOCK held. A later entry never jumps ahead of an earlier one
     * that is not due.
     */
    private static void flushDue(long now) {
        if (flushing) return;
        if (queue.isEmpty()) return;
        Sender s = sender;
        if (s == null) {
            queue.clear();
            return;
        }
        flushing = true;
        try {
            Iterator<Held> it = queue.iterator();
            while (it.hasNext()) {
                Held h = it.next();
                if (h.dueNanos > now) break;
                // A full hold keeps back only the packets its scope covers; a packet it does not cover would have
                // passed straight through had it reached the gate during the hold, so it still leaves on time.
                if (!holds.isEmpty() && heldByAnyHold(h.packet)) continue;
                it.remove();
                s.send(h.packet, h.listener);
            }
        } catch (RuntimeException e) {
            queue.clear();
            throw e;
        } finally {
            flushing = false;
        }
    }

    /**
     * Wakes the gate when the queue head can first leave: after all full holds end, or at the head's due time. While a
     * full hold is active it also wakes at the earliest due time of a queued packet that hold does not cover. Must be
     * called with LOCK held.
     */
    private static long nextWakeLocked() {
        if (queue.isEmpty()) return Long.MAX_VALUE;
        if (!holds.isEmpty()) {
            long holdWake = Long.MIN_VALUE;
            for (Hold h : holds.values()) holdWake = Math.max(holdWake, h.deadlineNanos());
            long dueWake = Long.MAX_VALUE;
            for (Held h : queue) {
                if (!heldByAnyHold(h.packet)) {
                    dueWake = h.dueNanos;
                    break;
                }
            }
            return Math.min(holdWake, dueWake);
        }
        return queue.peekFirst().dueNanos;
    }

    /**
     * Makes sure one scheduler wake exists at or before the next time the queue could change. Must be called with
     * LOCK held. Test clocks drive time themselves, so no scheduler task is made for them.
     */
    private static void scheduleLocked(long now) {
        if (clock != SYSTEM_CLOCK) return;
        long wake = nextWakeLocked();
        if (wake == Long.MAX_VALUE) {
            cancelScheduleLocked();
            return;
        }
        if (scheduledFlush != null && !scheduledFlush.isDone() && scheduledForNanos <= wake) {
            // An earlier wake already exists; when it fires it will check the state and reschedule if needed.
            return;
        }
        cancelScheduleLocked();
        ensureSchedulerLocked();
        long delay = Math.max(1L, wake - now);
        try {
            scheduledForNanos = wake;
            scheduledFlush = scheduler.schedule(PacketGate::runScheduledFlush, delay, TimeUnit.NANOSECONDS);
        } catch (RejectedExecutionException e) {
            scheduledFlush = null;
            scheduledForNanos = NOT_SCHEDULED;
        }
    }

    private static void ensureSchedulerLocked() {
        if (scheduler != null) return;
        ScheduledThreadPoolExecutor exec = new ScheduledThreadPoolExecutor(1, r -> {
            Thread thread = new Thread(r, "Erebus PacketGate flush");
            thread.setDaemon(true);
            return thread;
        });
        exec.setRemoveOnCancelPolicy(true);
        scheduler = exec;
    }

    private static void cancelScheduleLocked() {
        if (scheduledFlush != null) {
            scheduledFlush.cancel(false);
            scheduledFlush = null;
        }
        scheduledForNanos = NOT_SCHEDULED;
    }

    /** Runs on the gate's daemon scheduler thread when the next due time arrives. */
    private static void runScheduledFlush() {
        synchronized (LOCK) {
            scheduledFlush = null;
            scheduledForNanos = NOT_SCHEDULED;
            long now = clock.getAsLong();
            try {
                expire(now);
                flushDue(now);
            } finally {
                scheduleLocked(clock.getAsLong());
            }
        }
    }
}
