package dev.erebus.client.module.combat.crystal;

import dev.erebus.client.module.combat.MaceMath;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

/**
 * The local player's weapon arithmetic (design §4.6). A crystal breaks on any hit whose damage or Sharpness bonus is
 * above 0 (MC Player.java:956, EndCrystal.hurtServer ignores the amount), whatever the charge, unless the item carries
 * MINIMUM_ATTACK_CHARGE: then the server drops the attack below that charge ({@code cannotAttackWithItem},
 * MC ServerGamePacketListenerImpl.java:1782, Player.java:1800-1804). Attack damage isn't synced
 * (MC Attributes.java:14) and whether the client's attribute map reflects effects is unverified, so it is worked out
 * here from the item's modifiers and our own effects.
 */
public final class WeaponMath {
    private WeaponMath() {
    }

    /**
     * The ATTACK_DAMAGE attribute with {@code main} in the main hand: base (1.0, MC Player.java:212) + the item's MAINHAND
     * modifiers + Strength {@code 3·(amp+1)} − Weakness {@code 4·(amp+1)} (MC MobEffects.java:39-43, 69-73), with the
     * vanilla operation order, floored at 0 (MC Attributes.java:14).
     */
    public static double attackDamage(ItemStack main, LocalPlayer p) {
        double base = p.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) ? p.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) : 1.0;
        double[] add = {0}, mulBase = {0}, mulTotal = {1};
        if (!main.isEmpty()) {
            main.forEachModifier(EquipmentSlot.MAINHAND, (attr, mod) -> {
                if (!attr.equals(Attributes.ATTACK_DAMAGE)) return;
                if (mod.operation() == AttributeModifier.Operation.ADD_VALUE) add[0] += mod.amount();
                else if (mod.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_BASE) mulBase[0] += mod.amount();
                else mulTotal[0] *= 1 + mod.amount();
            });
        }
        MobEffectInstance strength = p.getEffect(MobEffects.STRENGTH);
        if (strength != null) add[0] += 3.0 * (strength.getAmplifier() + 1);
        MobEffectInstance weakness = p.getEffect(MobEffects.WEAKNESS);
        if (weakness != null) add[0] -= 4.0 * (weakness.getAmplifier() + 1);
        double v = base + add[0];
        v += (base + add[0]) * mulBase[0];
        v *= mulTotal[0];
        return Math.max(0, v);
    }

    /** Sharpness's bonus at full charge: {@code 0.5·level + 0.5}, or 0 without Sharpness. */
    public static double sharpnessBonus(ItemStack main, LocalPlayer p) {
        int level = level(main, p, Enchantments.SHARPNESS);
        return level > 0 ? 0.5 * level + 0.5 : 0;
    }

    /**
     * Not a spear ({@link #spear}), no MINIMUM_ATTACK_CHARGE (vanilla gives it only to spears, MC Item.java:500, but any
     * item can carry it; whether the charge would suffice isn't relied on), and {@code attackDamage > 0 || sharpnessBonus > 0}.
     */
    public static boolean breaksCrystal(ItemStack main, LocalPlayer p) {
        if (spear(main)) return false;
        if (main.getOrDefault(DataComponents.MINIMUM_ATTACK_CHARGE, 0f) > 0f) return false;
        return attackDamage(main, p) > 0 || sharpnessBonus(main, p) > 0;
    }

    /** A PIERCING_WEAPON or ATTACK_RANGE item: its attack and its crosshair work differently (MC Minecraft.java:1646-1656). */
    public static boolean spear(ItemStack s) {
        return !s.isEmpty() && (s.has(DataComponents.PIERCING_WEAPON) || s.has(DataComponents.ATTACK_RANGE));
    }

    /**
     * A hit now would be critical ({@code Player.canCriticalAttack}, MC Player.java:1025-1034, with the charge check of
     * :967): falling, not on the ground, a ladder or in water, no Blindness, not riding, not sprinting, charge above 0.9.
     */
    public static boolean crit(LocalPlayer p) {
        return p.fallDistance > 0 && !p.onGround() && !p.onClimbable() && !p.isInWater() && !p.hasEffect(MobEffects.BLINDNESS)
                && !p.isPassenger() && !p.isSprinting() && p.getAttackStrengthScale(0.5f) > 0.9f;
    }

    /**
     * f of a hit now with the main hand: {@code attackDamage·(0.2 + g²·0.8)·(crit ? 1.5 : 1) + sharpnessBonus·g}, with
     * {@code g = getAttackStrengthScale(0.5f)} (MC Player.java:946-972). Player melee isn't scaled by difficulty.
     *
     * @param smashFall how far you fell for the smash this hit is, 0 when it isn't one
     */
    public static float hitF(LocalPlayer p, boolean crit, double smashFall) {
        ItemStack main = p.getMainHandItem();
        return f(attackDamage(main, p), p.getAttackStrengthScale(0.5f), crit, smashFall,
                level(main, p, Enchantments.DENSITY), sharpnessBonus(main, p));
    }

    /** {@link #hitF} on plain values. The fall's bonus joins before the crit and doesn't care about the charge. */
    static float f(double attackDamage, float charge, boolean crit, double smashFall, int density, double sharpness) {
        return (float) (MaceMath.hit(smashFall, density, crit, charge, attackDamage) + sharpness * charge);
    }

    /** The Wind Burst level of a stack. */
    public static int windBurst(ItemStack main, LocalPlayer p) {
        return level(main, p, Enchantments.WIND_BURST);
    }

    /** The Knockback enchantment level of a stack, for {@link KnockbackPrior.Hit}. */
    public static int knockbackLevel(ItemStack main, LocalPlayer p) {
        return level(main, p, Enchantments.KNOCKBACK);
    }

    private static int level(ItemStack stack, LocalPlayer p, ResourceKey<Enchantment> key) {
        if (stack.isEmpty()) return 0;
        try {
            Holder<Enchantment> h = p.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
            return EnchantmentHelper.getItemEnchantmentLevel(h, stack);
        } catch (Exception e) { // a datapack without it
            return 0;
        }
    }
}
