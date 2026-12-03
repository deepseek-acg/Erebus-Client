package dev.erebus.client.module.combat.crystal;
public final class KnockbackPrior {
    private KnockbackPrior() {}
    public record Hit(double attackerX, double attackerZ, float attackerYaw, boolean sprintCharged, int knockbackLevel) {}
    public static net.minecraft.world.phys.Vec3 velocity(net.minecraft.world.phys.Vec3 targetFeet, net.minecraft.world.phys.Vec3 v0,
            boolean onGround, Hit hit, double kbRes, boolean fresh, boolean extraApplies) { throw u(); }
    private static UnsupportedOperationException u() { return new UnsupportedOperationException("stub"); }
}
