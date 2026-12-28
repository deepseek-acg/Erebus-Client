package dev.erebus.client.module.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The fall the server has for you, tick by tick, for the modules whose clicks need a smash: the client's own
 * {@code fallDistance} is not reset by a rise ({@code ServerGamePacketListenerImpl.handleMovePlayer} resets the
 * server's), nor a tick early by water coming up. One per module, updated on every one of its ticks.
 */
final class ServerFall {
    private int tick = -1;

    /**
     * This tick's fall, from last tick's {@code fall}: reset on the ground, on any rise, on a ladder, in water, under
     * Slow Falling or Levitation, and when the coming move meets water ({@link #resets}); grown by every descent. The
     * movement of the last tick is the one the server has processed by the time this tick's attack reaches it, so the
     * value is the one its smash check will use. {@code push} is what the movement keys add to the coming move.
     */
    double update(Player p, double fall, Vec3 push) {
        if (tick != p.tickCount - 1) {
            // first tick, or after a gap: the client's fall is the best start, unless a rise just reset the server's
            tick = p.tickCount;
            return p.onGround() || p.getDeltaMovement().y > 0 ? 0 : Math.max(0, p.fallDistance);
        }
        tick = p.tickCount;
        double dy = p.getY() - p.yo;
        if (Math.abs(dy) > 4) return 0; // a teleport or a knockback, not a tick of falling
        if (p.onClimbable()) return 0;
        if (p.hasEffect(MobEffects.SLOW_FALLING) || p.hasEffect(MobEffects.LEVITATION)) return 0;
        // touching water resets the fall every tick (Entity.updateInWaterStateAndDoWaterCurrentPushing)
        if (p.isInWater()) return 0;
        double next = MaceMath.serverFall(fall, dy, p.onGround(), p.isFallFlying());
        return resets(p, p.position(), DiveMath.step(p.getDeltaMovement()).add(push)) ? 0 : next;
    }

    /** Starts over: the next {@link #update} reads the client's fall again. */
    void reset() {
        tick = -1;
    }

    /**
     * Whether the server has the fall reset by the time an attack from {@code feet} reaches it, with {@code move} as
     * the coming move: water, a ladder, vine, cobweb or berry bush ({@code ServerPlayer.fallDamageResettingHack}:
     * blocks in {@code BlockTags.FALL_DAMAGE_RESETTING} whose inside shape meets the move, the exit portals, or water)
     * where the feet are, or, moving a block or more a tick, along that move ({@link DiveMath#resetsNext}).
     */
    static boolean resets(Player p, Vec3 feet, Vec3 move) {
        var level = Minecraft.getInstance().level;
        if (level == null) return false;
        Vec3 from = feet.add(0, 0.01, 0);
        Vec3 to = move.lengthSqr() >= 1 ? feet.add(move) : feet;
        AABB box = p.getDimensions(p.getPose()).makeBoundingBox(to); // the sweep takes the box at the end of the move
        boolean[] reset = {false};
        BlockGetter.forEachBlockIntersectedBetween(from, to, box, (pos, iteration) -> {
            BlockState state = level.getBlockState(pos);
            var fluid = state.getFluidState();
            if (state.is(Blocks.END_PORTAL) || state.is(Blocks.END_GATEWAY)
                    || state.is(BlockTags.FALL_DAMAGE_RESETTING)
                    && state.getEntityInsideCollisionShape(level, pos, p).clip(from, to, pos) != null
                    || fluid.is(FluidTags.WATER) && p.collidedWithFluid(fluid, pos, from, to)) {
                reset[0] = true;
                return false;
            }
            return true;
        });
        return reset[0];
    }
}
