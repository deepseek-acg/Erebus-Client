package dev.erebus.client.module.combat.crystal;
public record Protection(float armor, float toughness, int epf, int resistanceAmp,
                         @org.jetbrains.annotations.Nullable net.minecraft.world.Difficulty difficulty,
                         boolean immune, boolean totem, float knockbackResistance, boolean shieldUp, float headYaw) {
    public static Protection of(net.minecraft.world.entity.LivingEntity e, int resistanceGuessAmp, boolean treatCreativeAsMortal) { throw new UnsupportedOperationException("stub"); }
    public boolean shieldBlocks(net.minecraft.world.phys.Vec3 center, net.minecraft.world.phys.Vec3 feet) { return false; }
}
