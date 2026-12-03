package dev.erebus.client.module.combat.crystal;
public final class FlightModel {
    private FlightModel() {}
    public interface Floor {
        double below(double x, double y, double z);
    }
    public record State(double x, double y, double z, double vx, double vy, double vz, boolean onGround) {}
    public static State step(State s, Floor floor) { throw u(); }
    public static State advance(State s, int ticks, Floor floor) { throw u(); }
    private static UnsupportedOperationException u() { return new UnsupportedOperationException("stub"); }
}
