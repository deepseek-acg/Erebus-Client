package dev.erebus.client.module.combat.crystal;

import java.util.Arrays;

/**
 * Server tick rate and silence, from the time packets vanilla sends every 20 server ticks
 * (MC server/MinecraftServer.java:1133-1135), and the setback window after a teleport packet.
 *
 * <p>Not every server keeps that up: some send the time once on join, or at a pace of their own. So a missing time
 * packet only means something against the rhythm this server has shown, other answers from its tick count as a sign of
 * life too, and no silence is believed for longer than the connection would have survived it.
 */
public final class ServerClock {
    private static final int WINDOW = 5;
    /** Time packets closer together than this are a burst (a join, a world change), not a rhythm. */
    private static final int LEAST_RHYTHM = 10;
    /** The game drops a connection that says nothing for 30 seconds: still connected after that, it wasn't silent. */
    private static final int READ_TIMEOUT = 600;

    private final long[] game = new long[WINDOW];
    private final int[] client = new int[WINDOW];
    private int count;
    private int head;
    private int lastHeard = Integer.MIN_VALUE / 2;
    private int lastTeleport = Integer.MIN_VALUE / 2;

    /** Forget every packet and teleport. */
    public void reset() {
        count = 0;
        head = 0;
        lastHeard = Integer.MIN_VALUE / 2;
        lastTeleport = Integer.MIN_VALUE / 2;
    }

    /** A {@code ClientboundSetTimePacket} carrying {@code gameTime} arrived at client tick {@code clientTick}. */
    public void onTimePacket(long gameTime, int clientTick) {
        // a game time that went backwards is a new world or a /time reset: start over
        if (count > 0 && gameTime < game[(head + WINDOW - 1) % WINDOW]) count = 0;
        game[head] = gameTime;
        client[head] = clientTick;
        head = (head + 1) % WINDOW;
        count = Math.min(WINDOW, count + 1);
        onHeard(clientTick);
    }

    /** Anything the server only sends from its own tick (an entity moved, a click was answered): it is running. */
    public void onHeard(int clientTick) {
        lastHeard = Math.max(lastHeard, clientTick);
    }

    /** The usual client ticks between two time packets (the median of the last few), or 0 while there is no rhythm. */
    private int rhythm() {
        if (count < 3) return 0;
        int[] gaps = new int[count - 1];
        int oldest = (head + WINDOW - count) % WINDOW;
        for (int i = 0; i < gaps.length; i++) {
            gaps[i] = client[(oldest + i + 1) % WINDOW] - client[(oldest + i) % WINDOW];
        }
        Arrays.sort(gaps);
        int median = gaps[gaps.length / 2];
        return median < LEAST_RHYTHM ? 0 : median;
    }

    /** 20 until 2 packets; then {@code Δgame/Δclient·20} over the last 5, clamped 1..20. */
    public double tps() {
        if (count < 2) return 20;
        int newest = (head + WINDOW - 1) % WINDOW;
        int oldest = (head + WINDOW - count) % WINDOW;
        double dGame = game[newest] - game[oldest];
        double dClient = client[newest] - client[oldest];
        if (dClient <= 0 || dGame <= 0) return 20;
        return Math.max(1, Math.min(20, dGame / dClient * 20));
    }

    /** Nothing heard for two and a half of the server's usual time packets (50 ticks at 20 tps): it isn't answering. */
    public boolean silent(int now) {
        return quiet(now, Math.max(50, rhythm() * 5 / 2));
    }

    /** The next time packet is half a second late: the server or the connection has stalled, and answers are late. */
    public boolean overdue(int now) {
        return quiet(now, rhythm() + 10);
    }

    private boolean quiet(int now, int allowed) {
        int since = now - lastHeard;
        return rhythm() > 0 && since > allowed && since <= Math.max(READ_TIMEOUT, allowed);
    }

    /** A teleport (position) packet arrived at {@code clientTick}. */
    public void onTeleport(int clientTick) {
        lastTeleport = clientTick;
    }

    /** Within {@code ceil(answer) + 2} ticks of the last teleport: anticheats cancel actions while a setback is pending. */
    public boolean settling(int now, Latency lat) {
        return now - lastTeleport <= Math.ceil(lat.answer()) + 2;
    }
}
