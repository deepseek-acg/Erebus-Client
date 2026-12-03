package dev.erebus.client.module.combat.crystal;
public final class CrystalEngine {
    public final Latency latency = new Latency();
    public final ServerClock clock = new ServerClock();
    public final GhostTracker ghosts = new GhostTracker();
    public void reset() {}
    public void beginTick(int now) {}
    public TargetTrack track(net.minecraft.world.entity.LivingEntity e) { return new TargetTrack(e); }
    public java.util.List<net.minecraft.world.entity.Entity> entities() { return java.util.List.of(); }
    public Protection selfProtection() { throw new UnsupportedOperationException("stub"); }
    public SearchResult search(SearchContext ctx) { return new SearchResult(null, Reject.NO_TARGET, 0); }
    public Rating rate(Spot current, SearchContext ctx) { return new Rating(null, Reject.NO_TARGET); }
    public BreakTiming breakTiming(Spot spot, SearchContext ctx) { throw new UnsupportedOperationException("stub"); }
    public float selfDamage(net.minecraft.world.phys.Vec3 center) { return Float.POSITIVE_INFINITY; }
    public Reject selfCheck(float taken, Rules rules) { return Reject.NONE; }
    public boolean crystalFitsNow(net.minecraft.core.BlockPos base, @org.jetbrains.annotations.Nullable TargetTrack t, int clickTick) { return false; }
    public boolean obsidianFitsNow(net.minecraft.core.BlockPos cell, @org.jetbrains.annotations.Nullable TargetTrack t, int clickTick, boolean requireMargin) { return false; }
    public Body predict(TargetTrack t, int clickTick) { throw new UnsupportedOperationException("stub"); }
}
