package dev.erebus.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.erebus.client.module.combat.AutoPCrit;
import dev.erebus.client.module.combat.Velocity;
import dev.erebus.client.util.CrystalEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;

/**
 * Lets {@link Velocity} take its share off the player's knockback, then passes on what was applied: a hit's to
 * {@link AutoPCrit}, Jump Reset, Velocity, Auto MLG, Block Clutch and Anti Void, an explosion's push to Auto MLG, Block
 * Clutch and Anti Void. The player's damage goes to Auto MLG, Block Clutch and Velocity, which tell a hit's knockback
 * from the motion the server also sends after fall damage, and to Crystal Aura, which remembers a target whose Thorns
 * hurt the player.
 */
@Mixin(ClientPacketListener.class)
public abstract class KnockbackMixin {
    /** Velocity's Packet mode: only its share of the player's own knockback is applied. */
    @WrapOperation(method = "handleSetEntityMotion", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;lerpMotion(Lnet/minecraft/world/phys/Vec3;)V"))
    private void erebus$velocity(Entity entity, Vec3 motion, Operation<Void> original) {
        original.call(entity, entity == Minecraft.getInstance().player ? Velocity.knock(motion) : motion);
    }

    /** The same for an explosion's push. */
    @ModifyExpressionValue(method = "handleExplosion", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundExplodePacket;playerKnockback()Ljava/util/Optional;"))
    private Optional<Vec3> erebus$blast(Optional<Vec3> push, @Local(argsOnly = true) ClientboundExplodePacket packet) {
        boolean wind = packet.explosionSound().value() == SoundEvents.WIND_CHARGE_BURST.value();
        return push.map(p -> Velocity.blast(p, wind));
    }

    @Inject(method = "handleSetEntityMotion", at = @At("RETURN"))
    private void erebus$motion(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Entity e = mc.level.getEntity(packet.getId());
        if (e == mc.player && !Velocity.dropped()) {
            Vec3 motion = mc.player.getDeltaMovement(); // what was applied, which Velocity may have made less
            AutoPCrit.knockedUp(motion);
            dev.erebus.client.module.combat.JumpReset.knocked(motion);
            Velocity.knocked(motion);
            dev.erebus.client.module.movement.AutoClutch.motion(motion);
            dev.erebus.client.module.movement.BlockClutch.moved();
            dev.erebus.client.module.movement.AntiVoid.knocked();
        }
    }

    @Inject(method = "handleDamageEvent", at = @At("RETURN"))
    private void erebus$damage(ClientboundDamageEventPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || packet.entityId() != mc.player.getId()) return;
        var source = packet.getSource(mc.level);
        dev.erebus.client.module.movement.BlockClutch.hurt(source);
        dev.erebus.client.module.movement.AutoClutch.hurt(source);
        Velocity.hurt(source);
        CrystalEvents.damaged(source);
    }

    @Inject(method = "handleExplosion", at = @At("RETURN"))
    private void erebus$explosion(ClientboundExplodePacket packet, CallbackInfo ci) {
        dev.erebus.client.module.movement.AutoClutch.exploded(packet);
        if (packet.playerKnockback().isPresent() && !Velocity.dropped()) {
            dev.erebus.client.module.movement.BlockClutch.blasted(packet);
            dev.erebus.client.module.movement.AntiVoid.knocked();
        }
    }
}
