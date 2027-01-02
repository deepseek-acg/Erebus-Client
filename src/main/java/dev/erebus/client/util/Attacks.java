package dev.erebus.client.util;

import dev.erebus.client.module.combat.Friends;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * When you last attacked: a hit or a swing at someone, a crystal placed or broken, or a respawn anchor placed, charged
 * or set off. By hand or by a module: modules click through the game's own keys, so both come past here. Tells other
 * modules that you're in the middle of an attack.
 */
public final class Attacks {
    /** Longest pause between two clicks of one attack: a blast can keep you up and out of reach for over a second. */
    static final long RUN_MS = 1500;
    /** How close an opponent is for a swing at the air to be one at them. */
    private static final double NEAR = 6;
    private static long last = Long.MIN_VALUE;

    private Attacks() {
    }

    /** Your right-click on a block, as the game handles it. */
    public static void clicked(Player p, Level level, InteractionHand hand, BlockHitResult hit) {
        ItemStack item = p.getItemInHand(hand);
        BlockState on = level.getBlockState(hit.getBlockPos());
        boolean crystal = item.is(Items.END_CRYSTAL) && (on.is(Blocks.OBSIDIAN) || on.is(Blocks.BEDROCK));
        if (crystal || item.is(Items.RESPAWN_ANCHOR) || on.is(Blocks.RESPAWN_ANCHOR)) last = System.currentTimeMillis();
    }

    /** Your hit on {@code target}, once it has been sent. */
    public static void hit(Entity target) {
        if (target instanceof LivingEntity || target instanceof EndCrystal) last = System.currentTimeMillis();
    }

    /** Your attack click that found nothing: with an opponent this close, it was meant for them. */
    public static void missed(Player me, Level level) {
        for (Player p : level.players()) {
            if (p != me && p.isAlive() && !p.isSpectator() && p.distanceToSqr(me) < NEAR * NEAR && !Friends.is(p)) {
                last = System.currentTimeMillis();
                return;
            }
        }
    }

    /** Whether you're attacking right now. */
    public static boolean running() {
        return inRun(last, System.currentTimeMillis());
    }

    static boolean inRun(long last, long now) {
        return last != Long.MIN_VALUE && now - last < RUN_MS;
    }
}
