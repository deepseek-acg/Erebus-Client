package dev.erebus.client.module.combat.crystal;
public final class Latency {
    public void reset() {}
    public void seedPing(int ms) {}
    public void sample(int ticks) {}
    public double answer() { return 1; }
    public double rtt() { return 0.5; }
    public int timeout() { return 3; }
    public void tpsFactor(double f) {}
}
