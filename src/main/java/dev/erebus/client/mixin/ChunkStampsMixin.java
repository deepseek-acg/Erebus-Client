package dev.erebus.client.mixin;

import dev.erebus.client.util.ChunkStamps;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Every block change in a client chunk, for {@link ChunkStamps}: the server's updates and the client's own predicted
 * placements and breaks all go through here. The integrated server's chunks are the same class, so it checks the side.
 */
@Mixin(LevelChunk.class)
public abstract class ChunkStampsMixin {
    @Shadow
    @Final
    Level level;

    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void erebus$stamp(BlockPos pos, BlockState state, int flags, CallbackInfoReturnable<BlockState> cir) {
        // null: nothing changed
        if (cir.getReturnValue() != null && level.isClientSide()) ChunkStamps.bump(pos.getX() >> 4, pos.getZ() >> 4);
    }
}
