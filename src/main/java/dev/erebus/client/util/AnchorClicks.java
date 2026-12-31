package dev.erebus.client.util;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;

/**
 * When you last placed, charged or set off a respawn anchor, by hand or by a module: modules click through the game's
 * own keys, so both come past here. Tells other modules that you're in the middle of a run of them.
 */
public final class AnchorClicks {
    /** Longest pause between two clicks of one run: a blast can keep you up and out of reach for over a second. */
    static final long RUN_MS = 1500;
    private static long last = Long.MIN_VALUE;

    private AnchorClicks() {
    }

    /** Your right-click on a block, as the game handles it. */
    public static void clicked(Player p, Level level, InteractionHand hand, BlockHitResult hit) {
        if (p.getItemInHand(hand).is(Items.RESPAWN_ANCHOR)
                || level.getBlockState(hit.getBlockPos()).is(Blocks.RESPAWN_ANCHOR)) last = System.currentTimeMillis();
    }

    /** Whether you're using anchors right now. */
    public static boolean running() {
        return inRun(last, System.currentTimeMillis());
    }

    static boolean inRun(long last, long now) {
        return last != Long.MIN_VALUE && now - last < RUN_MS;
    }
}
