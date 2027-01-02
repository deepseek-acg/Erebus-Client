package dev.erebus.client.module.movement;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

/**
 * What a fall-type hit (a fall or a pearl's landing) takes off a player, from the armor and effects they wear now:
 * reads them for {@link ClutchMath#reduced}.
 */
public final class FallHit {
    private FallHit() {
    }

    /** The damage after Protection, Feather Falling and Resistance, in health points. */
    public static double reduced(Player p, double raw) {
        MobEffectInstance res = p.getEffect(MobEffects.RESISTANCE);
        return ClutchMath.reduced(raw, protection(p), res == null ? -1 : res.getAmplifier());
    }

    /** Protection levels on all armour plus 3 per Feather Falling level on the boots. */
    private static int protection(Player p) {
        int points = 0;
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                EquipmentSlot.FEET}) {
            ItemStack s = p.getItemBySlot(slot);
            if (s.isEmpty()) continue;
            points += level(p, Enchantments.PROTECTION, s);
            if (slot == EquipmentSlot.FEET) points += 3 * level(p, Enchantments.FEATHER_FALLING, s);
        }
        return points;
    }

    private static int level(Player p, ResourceKey<Enchantment> key, ItemStack s) {
        try {
            Holder<Enchantment> h = p.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
            return EnchantmentHelper.getItemEnchantmentLevel(h, s);
        } catch (RuntimeException e) { // a datapack without it
            return 0;
        }
    }
}
