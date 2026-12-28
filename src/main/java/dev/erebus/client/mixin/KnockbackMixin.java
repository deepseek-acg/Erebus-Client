package dev.erebus.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.erebus.client.module.combat.AutoPCrit;
import dev.erebus.client.module.combat.Velocity;
import dev.erebus.client.util.CrystalEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets {@link Velocity} take its share off the player's knockback, then passes on what was applied: a hit's to
 * {@link AutoPCrit}, Velocity, Auto MLG, Block Clutch and Anti Void, an explosion's push to Auto MLG, Block Clutch and
 * Anti Void. The player's damage goes to Auto MLG, Block Clutch and Velocity, which tell a hit's knockback
 * from the motion the server also sends after fall damage, and to Crystal Aura, which remembers a target whose Thorns
 * hurt the player.
 *
 * <p>Since 26.4 an explosion's push comes in its own packet ({@code ClientboundAddEntityMotionPacket}), sent before
 * the explosion packet that says what blew up. The push is kept here until that packet arrives, and Velocity's share
 * is taken off then: the game does not tick the player between the two packets.
 */
@Mixin(ClientPacketListener.class)
public abstract class KnockbackMixin {
    /** The push of an explosion that just came in for the player, waiting for its explosion packet. */
    @Unique private static Vec3 erebus$blastPush;
    /** The player's own motion before that push. */
    @Unique private static Vec3 erebus$blastBefore = Vec3.ZERO;
    /** Whether the explosion packet now being handled pushed the player. */
    @Unique private static boolean erebus$blastPushed;

    /** Velocity's Packet mode: only its share of the player's own knockback is applied. */
    @WrapOperation(method = "handleSetEntityMotion", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;lerpMotion(Lnet/minecraft/world/phys/Vec3;)V"))
    private void erebus$velocity(Entity entity, Vec3 motion, Operation<Void> original) {
        original.call(entity, entity == Minecraft.getInstance().player ? Velocity.knock(motion) : motion);
    }

    /** Keeps an explosion push on the player until its explosion packet tells a wind charge from a blast. */
    @WrapOperation(method = "handleAddEntityMotion", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;lerpMotion(Lnet/minecraft/world/phys/Vec3;)V"))
    private void erebus$recordBlast(Entity entity, Vec3 motion, Operation<Void> original,
                                    @Local(argsOnly = true) ClientboundAddEntityMotionPacket packet) {
        if (entity == Minecraft.getInstance().player) {
            erebus$blastPush = packet.impulse();
            erebus$blastBefore = entity.getDeltaMovement();
        }
        original.call(entity, motion);
    }

    /** Takes Velocity's share off the blast that pushed the player; a wind charge's burst is a jump, not a hit. */
    @Inject(method = "handleExplosion", at = @At("HEAD"))
    private void erebus$blast(ClientboundExplodePacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 push = erebus$blastPush;
        erebus$blastPush = null;
        erebus$blastPushed = false;
        if (push == null || mc.player == null) return;
        erebus$blastPushed = true;
        boolean wind = packet.explosionSound().map(h -> h.value() == SoundEvents.WIND_CHARGE_BURST.value()).orElse(false);
        Vec3 left = Velocity.blast(push, wind);
        if (left != push) mc.player.setDeltaMovement(erebus$blastBefore.add(left));
    }

    @Inject(method = "handleSetEntityMotion", at = @At("RETURN"))
    private void erebus$motion(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Entity e = mc.level.getEntity(packet.id());
        if (e == mc.player && !Velocity.dropped()) {
            Vec3 motion = mc.player.getDeltaMovement(); // what was applied, which Velocity may have made less
            AutoPCrit.knockedUp(motion);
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
        boolean pushed = erebus$blastPushed;
        erebus$blastPushed = false;
        dev.erebus.client.module.movement.AutoClutch.exploded(packet, pushed);
        if (pushed && !Velocity.dropped()) {
            dev.erebus.client.module.movement.BlockClutch.blasted(packet);
            dev.erebus.client.module.movement.AntiVoid.knocked();
        }
    }
}
