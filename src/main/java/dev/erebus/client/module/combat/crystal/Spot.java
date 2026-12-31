package dev.erebus.client.module.combat.crystal;

/**
 * A rated spot.
 *
 * @param base           the obsidian or bedrock block (or the cell for one)
 * @param kind           what it started as; it stays the spot's identity when the block or a crystal appears
 * @param standing       the crystal to break first, or null
 * @param clickBlock     the block the use click goes on (the support under a fresh cell, otherwise the base)
 * @param clickFace      the face it must hit, or null for any
 * @param view           null until solved
 * @param dealt          damage to the target
 * @param taken          damage to us
 * @param breakClickTick absolute client tick the break should be clicked (hurt timing included)
 * @param clickTick      absolute client tick of the spot's first click (the block, the crystal, or the break of one
 *                       standing): the target is taken where it will be then, for its view
 * @param score          design §3.4, in health points
 * @param breach         the first blast is for the blocks shielding them: {@code dealt} is what it and the next one do
 */
public record Spot(net.minecraft.core.BlockPos base, Kind kind, TargetTrack target,
                   @org.jetbrains.annotations.Nullable net.minecraft.world.entity.boss.enderdragon.EndCrystal standing,
                   net.minecraft.core.BlockPos clickBlock, @org.jetbrains.annotations.Nullable net.minecraft.core.Direction clickFace,
                   @org.jetbrains.annotations.Nullable dev.erebus.client.input.Crosshair.Aim view,
                   float dealt, float taken, boolean lethal, boolean pops, boolean kills, int breakClickTick, int clickTick,
                   double score, boolean breach) {
    /** The same spot with this view. */
    public Spot withView(dev.erebus.client.input.Crosshair.Aim v) {
        return new Spot(base, kind, target, standing, clickBlock, clickFace, v, dealt, taken, lethal, pops, kills,
                breakClickTick, clickTick, score, breach);
    }

    /** Same base, kind and target. */
    public boolean sameSpot(Spot o) {
        return o != null && base.equals(o.base) && kind == o.kind && target == o.target;
    }
}
