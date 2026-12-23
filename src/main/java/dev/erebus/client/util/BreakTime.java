package dev.erebus.client.util;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.state.BlockState;

/**
 * How long a block takes to mine with an item you aren't holding. The game only works it out for the item in hand
 * ({@code BlockStateBase.getDestroyProgress}); this is the same sum for any other.
 */
public final class BreakTime {
    /** What {@link #ticks} gives for a block that can't be broken. */
    public static final int NEVER = Integer.MAX_VALUE;

    private BreakTime() {
    }

    /** Ticks to break a block that gains {@code progress} (1 = broken) a tick. */
    public static int ticks(double progress) {
        if (!(progress > 0)) return NEVER;
        // a hair off, so 30 ticks of 1/30 aren't counted as 31
        return progress >= 1 ? 1 : (int) Math.ceil(1 / progress - 1.0E-4);
    }

    /** The share of a block mined in a tick, from its hardness, the mining speed and whether it is the right tool. */
    public static double progress(double speed, double hardness, boolean rightTool) {
        if (hardness < 0) return 0;
        if (hardness == 0) return 1;
        return speed / hardness / (rightTool ? 30 : 100);
    }

    /** The ticks {@code p} needs to break the block at {@code pos} with {@code stack}. */
    public static int ticks(Player p, ItemStack stack, BlockState state, BlockPos pos) {
        return ticks(progress(speed(stack, state) * pace(p), state.getDestroySpeed(p.level(), pos),
                rightTool(stack, state)));
    }

    /** The ticks someone with no effects standing on the ground needs with {@code stack}. */
    public static int plainTicks(ItemStack stack, BlockState state, BlockPos pos) {
        return ticks(progress(speed(stack, state), state.getDestroySpeed(Minecraft.getInstance().level, pos),
                rightTool(stack, state)));
    }

    private static boolean rightTool(ItemStack stack, BlockState state) {
        return !state.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(state);
    }

    /** The item's own speed on this block, Efficiency included (it only counts on blocks the tool is made for). */
    private static double speed(ItemStack stack, BlockState state) {
        double speed = stack.getDestroySpeed(state);
        int efficiency = speed > 1 ? level(stack, Enchantments.EFFICIENCY) : 0;
        return efficiency > 0 ? speed + efficiency * efficiency + 1 : speed;
    }

    /** What makes the player mine faster or slower whatever they hold ({@code Player.getDestroySpeed}). */
    private static double pace(Player p) {
        double f = p.getAttributeValue(Attributes.BLOCK_BREAK_SPEED);
        if (MobEffectUtil.hasDigSpeed(p)) f *= 1 + (MobEffectUtil.getDigSpeedAmplification(p) + 1) * 0.2;
        if (p.hasEffect(MobEffects.MINING_FATIGUE)) {
            f *= switch (p.getEffect(MobEffects.MINING_FATIGUE).getAmplifier()) {
                case 0 -> 0.3;
                case 1 -> 0.09;
                case 2 -> 0.0027;
                default -> 8.1E-4;
            };
        }
        if (p.isEyeInFluid(FluidTags.WATER)) f *= p.getAttributeValue(Attributes.SUBMERGED_MINING_SPEED);
        return p.onGround() ? f : f / 5;
    }

    private static int level(ItemStack stack, ResourceKey<Enchantment> enchantment) {
        try {
            return EnchantmentHelper.getItemEnchantmentLevel(Minecraft.getInstance().level.registryAccess()
                    .lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchantment), stack);
        } catch (Exception e) { // a datapack without it
            return 0;
        }
    }
}
