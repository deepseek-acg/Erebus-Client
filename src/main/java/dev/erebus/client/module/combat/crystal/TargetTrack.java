package dev.erebus.client.module.combat.crystal;
public final class TargetTrack {
    private final net.minecraft.world.entity.LivingEntity e;
    public TargetTrack(net.minecraft.world.entity.LivingEntity e) { this.e = e; }
    public net.minecraft.world.entity.LivingEntity entity() { return e; }
    public void update(int now, Latency lat) {}
    public void ourHit(int tick, KnockbackPrior.Hit hit, float swordF, Latency lat) {}
    public void ourBlast(int clickTick, float f, Latency lat) {}
    public net.minecraft.world.phys.Vec3 serverFeet() { return e.position(); }
    public net.minecraft.world.phys.Vec3 serverVelocity() { return net.minecraft.world.phys.Vec3.ZERO; }
    public boolean onGround() { return e.onGround(); }
    public float hpTotal() { return e.getHealth() + e.getAbsorptionAmount(); }
    public HurtWindow hurtWindow() { return HurtWindow.NONE; }
    public Protection protection() { throw new UnsupportedOperationException("stub"); }
    public int victimRttTicks() { return 0; }
    public boolean liftLive(int now) { return false; }
    public int hitTick() { return Integer.MIN_VALUE; }
}
