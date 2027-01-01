package dev.erebus.client.mixin;

import dev.erebus.client.bot.OurHit;
import dev.erebus.client.module.combat.AnchorAura;
import dev.erebus.client.module.combat.WTap;
import dev.erebus.client.util.CrystalEvents;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Passes every entity attack (and every spear stab) on to FakeLag (which may release its queue), KnockbackDelay
 * (which notes the charge and crit, and may apply a held knockback), {@link WTap}, the 1.8 modules, Hit Select, Crystal Aura and
 * {@link AnchorAura} before the game sends its attack packet, and to Crystal Aura, Auto Stun Slam, Auto Pot, Block
 * Hit, Hit Flick, Backtrack and KnockbackDelay on the way out; KnockbackDelay ends a hold last of all. A spear stab
 * sends its own packet through {@code piercingAttack} without calling {@code attack}, so FakeLag and the listeners
 * that a stab matters to have hooks of their own there. The others are left out on purpose: W Tap (a stab knocks back
 * just as far without a sprint), Hit Select (a stab is no full hit that would waste the next one), the 1.8 modules (no
 * spears there), Crystal Aura (it stands down for a spear), and Backtrack and KnockbackDelay (built around a plain
 * attack's packet, charge and crit).
 * Backtrack runs first: when a held hit is no longer safe for the server's hit check, it releases the hold and this
 * cancels the attack before anything is sent, and {@link SwingMixin} drops the arm swing that follows, so
 * none of the other callbacks run and no swing packet goes out alone. The way out is reached only once
 * the vanilla attack path has finished, send included, so it means the attack really was sent. The converse doesn't
 * hold: a Fabric {@code AttackEntityCallback} from another mod can cancel the method at the send (sending the packet
 * itself first on SUCCESS), and then the way out never runs.
 * The bot's {@link OurHit} only notes the attack, before and after.
 */
@Mixin(MultiPlayerGameMode.class)
public abstract class AttackMixin {
    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void erebus$attack(Player player, Entity target, CallbackInfo ci) {
        if (!dev.erebus.client.module.combat.Backtrack.beforeAttack(player, target)) {
            ci.cancel();
            return;
        }
        // Before the attack packet: Dynamic FakeLag sends its queue first so the hit isn't delayed behind it.
        dev.erebus.client.module.combat.FakeLag.beforeAttack(player, target);
        dev.erebus.client.module.combat.KnockbackDelay.beforeAttack(player, target);
        WTap.attacked(player, target);
        if (player == net.minecraft.client.Minecraft.getInstance().player) {
            // before Hit Select, which records the hit: the 1.8 modules ask whether it lands in a window already open
            dev.erebus.client.module.combat.LegacyModule.attacked(target);
            dev.erebus.client.module.combat.HitSelect.attacked(target);
        }
        AnchorAura.playerAttacked(player, target);
        dev.erebus.client.module.player.AutoTool.attacked(player);
        CrystalEvents.attackStart(player, target);
        OurHit.before(player, target);
    }

    @Inject(method = "piercingAttack", at = @At("HEAD"))
    private void erebus$piercingAttack(SwingAnimation animation, PiercingWeapon weapon, CallbackInfo ci) {
        // A spear stab never calls attack(): release FakeLag's queue for the entity under the crosshair instead.
        Entity target = net.minecraft.client.Minecraft.getInstance().hitResult instanceof EntityHitResult hit
                ? hit.getEntity() : null;
        dev.erebus.client.module.combat.FakeLag.beforeAttack(
                net.minecraft.client.Minecraft.getInstance().player, target);
    }

    @Inject(method = "piercingAttack", at = @At("TAIL"))
    private void erebus$pierced(SwingAnimation animation, PiercingWeapon weapon, CallbackInfo ci) {
        Player player = net.minecraft.client.Minecraft.getInstance().player;
        if (player == null) return;
        Entity target = dev.erebus.client.module.combat.SpearHits.target(player);
        if (target == null) return; // a stab at nothing, or a Lunge: no hit
        AnchorAura.playerAttacked(player, target);
        dev.erebus.client.module.player.AutoTool.attacked(player);
        dev.erebus.client.module.combat.AutoPot.attacked(player, target);
        dev.erebus.client.module.combat.trap.FightLog.attacked(player, target);
        dev.erebus.client.module.combat.BlockHit.attackedSent(player, target);
        dev.erebus.client.module.combat.HitFlick.attacked(player, target);
        dev.erebus.client.module.combat.SilentAura.attacked(player, target);
        dev.erebus.client.module.combat.cpvptweaks.CPvPTweaks.attacked(player, target);
        dev.erebus.client.util.Attacks.hit(target);
        dev.erebus.client.macro.Macros.attacked(target);
    }

    @Inject(method = "attack", at = @At("TAIL"))
    private void erebus$attacked(Player player, Entity target, CallbackInfo ci) {
        CrystalEvents.attackSent(player, target);
        OurHit.sent(player);
        dev.erebus.client.module.combat.AutoStunSlam.attackSent(player, target);
        dev.erebus.client.module.combat.AutoPot.attacked(player, target);
        dev.erebus.client.module.combat.trap.FightLog.attacked(player, target);
        dev.erebus.client.module.combat.BlockHit.attackedSent(player, target);
        dev.erebus.client.module.combat.HitFlick.attacked(player, target);
        dev.erebus.client.module.combat.Backtrack.attacked(player, target);
        dev.erebus.client.module.combat.KnockbackDelay.attacked(player, target);
        dev.erebus.client.module.combat.SilentAura.attacked(player, target);
        dev.erebus.client.module.combat.cpvptweaks.CPvPTweaks.attacked(player, target);
        // the attack has gone out: macros triggered by your hits run on the next tick
        if (player == net.minecraft.client.Minecraft.getInstance().player) {
            dev.erebus.client.util.Attacks.hit(target);
            dev.erebus.client.macro.Macros.attacked(target);
        }
        // last, so every hook above sees the world as it was when you attacked: a held knockback hold ends here
        dev.erebus.client.module.combat.KnockbackDelay.afterAttack();
    }
}
