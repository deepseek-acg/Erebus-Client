package dev.erebus.client.module.combat.crystal;
public record Spot(net.minecraft.core.BlockPos base, Kind kind, TargetTrack target,
                   @org.jetbrains.annotations.Nullable net.minecraft.world.entity.boss.enderdragon.EndCrystal standing,
                   net.minecraft.core.BlockPos clickBlock, @org.jetbrains.annotations.Nullable net.minecraft.core.Direction clickFace,
                   @org.jetbrains.annotations.Nullable dev.erebus.client.input.Crosshair.Aim view,
                   float dealt, float taken, boolean lethal, boolean pops, boolean kills, int breakClickTick, double score) {
    public Spot withView(dev.erebus.client.input.Crosshair.Aim v) {
        return new Spot(base, kind, target, standing, clickBlock, clickFace, v, dealt, taken, lethal, pops, kills, breakClickTick, score);
    }
    public boolean sameSpot(Spot o) { return o != null && base.equals(o.base) && kind == o.kind && target == o.target; }
}
