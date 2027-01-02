package dev.erebus.client.module.combat.crystal;

import dev.erebus.client.util.ExplosionDamage;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * What the client can know about how an entity takes a blast (design §2.4). Opponents' effects are never sent to us
 * (MC ServerPlayer.java:1630-1644), so their Resistance is a guess the {@link TargetTrack} makes.
 *
 * @param armor               armour points
 * @param toughness           armour toughness
 * @param epf                 enchantment protection points against explosions (Protection 1/level, Blast Protection 2/level)
 * @param resistanceAmp       Resistance amplifier, −1 for none
 * @param difficulty          the difficulty scaling to apply; null for non-players, which aren't scaled
 * @param immune              creative, spectator or invulnerable: takes nothing
 * @param totem               a totem (DEATH_PROTECTION) in either hand: a lethal blast pops instead of killing
 * @param knockbackResistance 0..1, from the entity type's base value and its armour's modifiers
 * @param shieldUp            a blocking item is raised and past its block delay ({@code getItemBlockingWith() != null})
 * @param headYaw             the yaw the shield faces
 * @param thorns              the worn armour carries Thorns (exact client knowledge)
 */
public record Protection(float armor, float toughness, int epf, int resistanceAmp, @Nullable Difficulty difficulty,
                         boolean immune, boolean totem, float knockbackResistance, boolean shieldUp, float headYaw,
                         boolean thorns) {
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /**
     * Armour, toughness, epf and difficulty from {@link ExplosionDamage#reduction} (reusing its enchantment cache and its
     * glint fallback); resistanceAmp: the local player's own effect, otherwise {@code resistanceGuessAmp} (−1 = none);
     * immune = creative/spectator/invulnerable unless {@code treatCreativeAsMortal}; totem = DEATH_PROTECTION in either
     * hand (MC LivingEntity.java:1366-1395); knockbackResistance from armour modifiers; shieldUp =
     * {@code getItemBlockingWith() != null} (MC LivingEntity.java:3474-3484, which includes the block delay).
     */
    public static Protection of(LivingEntity e, int resistanceGuessAmp, boolean treatCreativeAsMortal) {
        ExplosionDamage.Reduction r = ExplosionDamage.reduction(e);
        int resistance = resistanceGuessAmp;
        if (e == Minecraft.getInstance().player) {
            MobEffectInstance res = e.getEffect(MobEffects.RESISTANCE);
            resistance = res == null ? -1 : res.getAmplifier();
        }
        boolean immune = e.isInvulnerable() || e instanceof Player p && (p.isCreative() || p.isSpectator() || p.getAbilities().invulnerable);
        if (treatCreativeAsMortal) immune = false;
        boolean totem = e.getItemInHand(InteractionHand.MAIN_HAND).has(DataComponents.DEATH_PROTECTION)
                || e.getItemInHand(InteractionHand.OFF_HAND).has(DataComponents.DEATH_PROTECTION);
        return new Protection(r.armor(), r.toughness(), r.protection(), resistance, r.difficulty(), immune, totem,
                (float) knockbackResistance(e), e.getItemBlockingWith() != null, e.getYHeadRot(), r.thorns());
    }

    /**
     * Knockback resistance as the server has it: the attribute isn't synced (MC Attributes.java:51-53), so it is the
     * type's base value plus the ADD_VALUE modifiers of the armour worn (netherite: 0.1 a piece), clamped to 0..1.
     */
    static double knockbackResistance(LivingEntity e) {
        double sum = e.getAttributes().hasAttribute(Attributes.KNOCKBACK_RESISTANCE) ? e.getAttributeBaseValue(Attributes.KNOCKBACK_RESISTANCE) : 0;
        double[] add = {0};
        for (EquipmentSlot slot : ARMOR) {
            ItemStack stack = e.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            stack.forEachModifier(slot, (attr, mod) -> {
                if (attr.equals(Attributes.KNOCKBACK_RESISTANCE) && mod.operation() == AttributeModifier.Operation.ADD_VALUE) add[0] += mod.amount();
            });
        }
        return Math.max(0, Math.min(1, sum + add[0]));
    }

    /** The same protection, rated as if it could be hurt (Target creative). */
    public Protection mortal() {
        return immune ? new Protection(armor, toughness, epf, resistanceAmp, difficulty, false, totem, knockbackResistance, shieldUp, headYaw, thorns) : this;
    }

    /**
     * Whether a raised shield takes the whole blast from {@code center}: shieldUp, and the horizontal angle between the
     * view at headYaw and {@code center − feet} is at most 90° (MC LivingEntity.java:1300-1310, BlocksAttacks.java:165-171;
     * the vanilla shield blocks 100%). A blast straight above or below has no horizontal direction, which vanilla turns into
     * a zero vector, an angle of exactly 90°, and a block.
     */
    public boolean shieldBlocks(Vec3 center, Vec3 feet) {
        return shieldUp && shieldFaces(headYaw, center, feet);
    }

    /** Whether a shield held at {@code headYaw} by someone at {@code feet} faces {@code center}, by that rule. */
    public static boolean shieldFaces(float headYaw, Vec3 center, Vec3 feet) {
        double yaw = Math.toRadians(headYaw);
        double vx = -Math.sin(yaw), vz = Math.cos(yaw);
        double dx = center.x - feet.x, dz = center.z - feet.z;
        double len = Math.sqrt(dx * dx + dz * dz);
        double dot = len < 1.0E-5 ? 0 : (dx * vx + dz * vz) / len;
        return Math.acos(Math.max(-1, Math.min(1, dot))) <= Math.toRadians(90.0) + 1e-9;
    }
}
