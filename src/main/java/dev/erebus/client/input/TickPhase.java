package dev.erebus.client.input;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.TickRateManager;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lets the client tick a few milliseconds later when {@link PhaseAligner} finds that the server's answers to our
 * crystals keep arriving just after a client tick instead of just before it. A shift only holds time back from the
 * game's tick timer, as a short frame hitch would: the client never ticks faster or twice, and nothing is sent.
 *
 * <p>Everything here belongs to the game thread, except {@link #arrived}, which the network thread calls.
 */
public final class TickPhase {
    /** The most of a frame's time that is held back: the picture slows for a moment instead of stopping. */
    private static final double MAX_SHARE = 0.2;
    private static final int MAX_ARRIVALS = 64;

    private static final PhaseAligner aligner = new PhaseAligner(System::nanoTime);
    /** Milliseconds of a shift still to be held back. */
    private static double pending;
    private static ClientLevel level;
    private static long levelSince;
    private static long frameStart;
    /**
     * When the client tick of the place click whose answer is awaited was due, or 0 when there is none worth measuring.
     * Due, not begun: a tick begins with the next frame, and that delay differs from tick to tick.
     */
    private static volatile long clickTickDue;
    /** When crystals' spawn packets came in since that click, by entity id. */
    private static final Map<Integer, Long> arrivals = new ConcurrentHashMap<>();

    private TickPhase() {
    }

    /**
     * How much of this frame's time the tick timer must not count, in milliseconds. Called for every frame. It is
     * always less than the frame's time, so the timer still moves forward and the partial tick never runs back.
     */
    public static double hold(double frameMs) {
        frameStart = System.nanoTime();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level) {
            level = mc.level;
            levelSince = frameStart;
            forget();
        }
        if (level == null) return 0;
        TickRateManager rate = level.tickRateManager();
        // The end of a pause puts the timer back to where it stood when the pause began, while the server's went on:
        // the offset is another one from then on. At another tick rate it is no fixed offset at all.
        if (mc.isPaused() || !rate.runsNormally() || rate.tickrate() != 20f) {
            forget();
            return 0;
        }
        double held = share(pending, frameMs);
        pending -= held;
        return held;
    }

    /** What one frame of {@code frameMs} holds back of a shift of which {@code pendingMs} are left. */
    static double share(double pendingMs, double frameMs) {
        return Math.min(pendingMs, Math.max(0, frameMs) * MAX_SHARE);
    }

    private static void forget() {
        pending = 0;
        clickTickDue = 0;
        arrivals.clear();
        aligner.reset();
    }

    /**
     * Our own place click goes out now.
     *
     * @param measure false when its answer says nothing about the clocks (after a teleport, in a lag spike)
     */
    public static void clicked(boolean measure) {
        clickTickDue = 0;
        arrivals.clear();
        if (!measure || pending > 0 || gatesBusy()) return;
        // what the timer has left after its whole ticks is how long ago the last one was due, as of the frame's start
        float left = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
        clickTickDue = frameStart - (long) (left * 50_000_000);
    }

    /** Network thread: a crystal's spawn packet came in. */
    public static void arrived(int id) {
        if (clickTickDue != 0 && arrivals.size() < MAX_ARRIVALS) arrivals.putIfAbsent(id, System.nanoTime());
    }

    /**
     * The crystal of our last place click is there, {@code ticks} after the click. Starts a shift when the answers call
     * for one.
     *
     * @param measure as in {@link #clicked}
     * @return the milliseconds the client's tick is being shifted by from now on, or 0
     */
    public static double answered(int id, int ticks, boolean measure) {
        long sent = clickTickDue;
        clickTickDue = 0;
        Long at = arrivals.get(id);
        if (sent == 0 || at == null || !measure || gatesBusy()) return 0;
        aligner.sample((at - sent) / 1e6, ticks);
        Minecraft mc = Minecraft.getInstance();
        double shift = aligner.shift(pingMs(mc), 1000.0 / Math.max(1, mc.getFps()));
        if (shift > 0) pending = shift;
        return shift;
    }

    /** A module holds packets back in either direction: how long an answer takes is its doing, not the clocks'. */
    private static boolean gatesBusy() {
        return PacketGate.busy() || InboundGate.holding() || InboundGate.pending() > 0;
    }

    /** The ping to the server at most, or infinity while it isn't known: a shift is only for a ping known to be low. */
    private static double pingMs(Minecraft mc) {
        ClientPacketListener conn = mc.getConnection();
        if (conn == null || mc.player == null) return Double.POSITIVE_INFINITY;
        if (conn.getConnection().isMemoryConnection()) return 0; // single player: its server measures no ping
        PlayerInfo info = conn.getPlayerInfo(mc.player.getUUID());
        if (info == null) return Double.POSITIVE_INFINITY;
        InetAddress server = conn.getConnection().getRemoteAddress() instanceof InetSocketAddress a
                ? a.getAddress() : null;
        boolean local = server != null
                && (server.isLoopbackAddress() || server.isSiteLocalAddress() || server.isLinkLocalAddress());
        return pingBound(info.getLatency(), (System.nanoTime() - levelSince) / 1e9, local);
    }

    /**
     * The highest ping that fits what the tab list shows. The server measures it every 15 seconds, sends it out every
     * 30, and shows an average that starts at 0 and takes a quarter of each new measure: a 100 ms ping reads 0, then
     * 25, then 43. So the shown number is scaled up by how much of the real one it can hold by now, plus the 3 ms the
     * server's rounding can hide. A lasting 0 only counts in the local network, as tab plugins often show 0 for all.
     */
    static double pingBound(int shownMs, double secondsInWorld, boolean localNetwork) {
        int measures = Math.max(shownMs > 0 ? 1 : 0, (int) Math.floor((secondsInWorld - 30) / 15));
        if (measures < 1 || shownMs <= 0 && !localNetwork) return Double.POSITIVE_INFINITY;
        return shownMs / (1 - Math.pow(0.75, measures)) + 3;
    }
}
