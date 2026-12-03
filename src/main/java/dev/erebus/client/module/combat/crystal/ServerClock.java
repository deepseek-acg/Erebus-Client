package dev.erebus.client.module.combat.crystal;

/**
 * Server tick rate and silence, from the time packets vanilla sends every 20 server ticks
 * (MC server/MinecraftServer.java:1133-1135), and the setback window after a teleport packet.
 */
public final class ServerClock {
    private static final int WINDOW = 5;

    private final long[] game = new long[WINDOW];
    private final int[] client = new int[WINDOW];
    private int count;
    private int head;
    private int lastPacketTick;
    private boolean anyPacket;
    private int lastTeleport = Integer.MIN_VALUE / 2;

    /** Forget every packet and teleport. */
    public void reset() {
        count = 0;
        head = 0;
        anyPacket = false;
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
        lastPacketTick = clientTick;
        anyPacket = true;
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

    /** {@code now − lastPacketTick > max(50, 1000/tps)}; false before the first packet. */
    public boolean silent(int now) {
        if (!anyPacket) return false;
        return now - lastPacketTick > Math.max(50, 1000 / tps());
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
