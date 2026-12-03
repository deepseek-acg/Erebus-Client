package dev.erebus.client.module.combat.crystal;
public final class ServerClock {
    public void reset() {}
    public void onTimePacket(long gameTime, int clientTick) {}
    public double tps() { return 20; }
    public boolean silent(int now) { return false; }
    public void onTeleport(int clientTick) {}
    public boolean settling(int now, Latency lat) { return false; }
}
