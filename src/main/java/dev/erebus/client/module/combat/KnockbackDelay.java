package dev.erebus.client.module.combat;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InboundGate;
import dev.erebus.client.input.InboundPacketTask;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.knockbackdelay.KnockbackDelayMath;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Delays your own incoming knockback so it applies later instead of immediately reducing its strength. Based on Vape's
 * KnockbackDelay docs: a hold starts only when the server sends your player a non-zero velocity packet while a valid
 * target is near your crosshair and the Chance check passes, and the selected Air Delay or Ground Delay is applied.
 *
 * <p>As in Vape, the velocity packet and every packet that arrives behind it wait, through {@link InboundGate}, and are
 * replayed in their arrival order when the delay ends. Holding only the velocity would let the latency probes behind
 * it through: an anticheat that brackets your knockback with those probes would then see you answer the later probe
 * without having taken the knockback, which is exactly what it checks. Holding the whole stream makes the hold look
 * like a short lag spike instead. Teleports, deaths and the like that arrive during the hold are replayed after it in
 * order, so nothing is applied on top of a stale state. A hold ends at its deadline on the next client tick or the next
 * incoming packet, whichever comes first, so it can finish up to about one tick late.
 *
 * <p>A knockback within 475 ms of the start of the previous delayed knockback passes straight through, which stops
 * chained holds. Explosion knockback ({@code ClientboundExplodePacket}) is a different packet and is not delayed.
 *
 * <p>The Vape docs do not define the target geometry, the cooldown, the grounded tick count or the slider bounds. The
 * 90-degree field of view (45-degree half-angle), 5-block range and 475 ms cooldown follow Vape's reference behavior;
 * the eye-to-box distance, the 3 grounded ticks before Ground Delay applies, and the 0..1000 ms slider bounds are
 * Erebus choices. Water Check stops new holds and ends an active hold on the next client tick after you enter water or
 * another liquid.
 *
 * <p>KnockbackDelay is hidden until the hidden terminal command <code>unlock</code> unlocks hidden modules for the
 * current session. That command prints a responsibility notice and is not listed by <code>help</code> or Tab
 * completion.
 */
public final class KnockbackDelay extends Module {
    private static KnockbackDelay instance;

    private final NumberSetting chance;
    private final NumberSetting airDelay;
    private final NumberSetting groundDelay;
    private final BoolSetting waterCheck;

    private ClientPacketListener lastConnection;
    private LocalPlayer lastPlayer;
    private int groundedTicks;
    /** Start time of the last delayed knockback, for the 475 ms cooldown. */
    private long lastDelayedAtNanos;
    private boolean hasDelayed;

    public KnockbackDelay() {
        super("KnockbackDelay", "Delays your own incoming knockback packet after you are hit, so knockback arrives "
                + "later instead of immediately reducing its strength. Starts only when a valid target is in view, "
                + "the cooldown has passed and the chance check passes. The packets that arrive behind it wait too and "
                + "are replayed in order, so the hold looks like a short lag spike.", Category.COMBAT);
        instance = this;
        hide();
        group("General");
        chance = add(new NumberSetting("Chance", "Percentage chance that an incoming knockback packet is delayed.",
                100, 0, 100, 1).unit(" %"));
        airDelay = add(new NumberSetting("Air Delay", "Delay when you have not been on the ground long enough "
                + "before receiving knockback.", 100, 0, 1000, 10).unit(" ms"));
        groundDelay = add(new NumberSetting("Ground Delay", "Delay when you have been on the ground for at least "
                + "3 ticks before receiving knockback.", 100, 0, 1000, 10).unit(" ms"));
        waterCheck = add(new BoolSetting("Water Check", "Do not delay knockback while you are in water or another "
                + "liquid. An active hold ends on the next check.", true));
    }

    /**
     * Asked by {@link InboundGate} about an incoming task that nothing holds, on the client thread. Starts a hold and
     * returns true when it is your own knockback and every condition passes; the gate then queues it and everything
     * behind it until the delay ends.
     */
    public static boolean startsHold(InboundPacketTask task, long now) {
        KnockbackDelay m = instance;
        if (m == null || !m.isEnabled() || task == null || mc.player == null || mc.level == null) return false;
        Packet<?> packet = task.erebus$packet();
        if (packet == null || !isKnockbackTrigger(packet)) return false;
        if (!KnockbackDelayMath.cooldownElapsed(now, m.lastDelayedAtNanos, m.hasDelayed)) return false;
        if (m.waterBlockedNow()) return false;
        if (!validTargetNearCrosshair()) return false;
        if (!KnockbackDelayMath.chancePasses(m.chance.get(), ThreadLocalRandom.current().nextDouble())) return false;
        // Like Vape, the cooldown starts when a qualifying knockback arrives, even if the selected delay is zero.
        m.lastDelayedAtNanos = now;
        m.hasDelayed = true;
        double delayMs = KnockbackDelayMath.selectDelayMs(m.groundedTicks, m.airDelay.get(), m.groundDelay.get());
        if (!(delayMs > 0)) return false;
        InboundGate.hold(m, now + KnockbackDelayMath.msToNanos(delayMs));
        return InboundGate.holding(m);
    }

    @Override
    protected void onEnable() {
        InboundGate.release(this);
        groundedTicks = 0;
        hasDelayed = false;
        lastDelayedAtNanos = 0;
        lastConnection = mc.getConnection();
        lastPlayer = mc.player;
    }

    @Override
    protected void onDisable() {
        // Replays what this hold kept, in order, if nothing else still holds.
        InboundGate.release(this);
        groundedTicks = 0;
        hasDelayed = false;
        lastDelayedAtNanos = 0;
        lastConnection = null;
        lastPlayer = null;
    }

    @Override
    public String suffix() {
        if (InboundGate.holding(this)) return "holding";
        return KnockbackDelayMath.groundDelay(groundedTicks) ? "ground" : "air";
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null || mc.getConnection() == null) {
            groundedTicks = 0;
            hasDelayed = false;
            lastDelayedAtNanos = 0;
            lastConnection = null;
            lastPlayer = null;
            return;
        }
        ClientPacketListener conn = mc.getConnection();
        if (conn != lastConnection || mc.player != lastPlayer) {
            groundedTicks = 0;
            hasDelayed = false;
            lastDelayedAtNanos = 0;
            lastConnection = conn;
            lastPlayer = mc.player;
        }
        if (mc.player.onGround()) groundedTicks = Math.min(groundedTicks + 1, 1000);
        else groundedTicks = 0;

        if (InboundGate.holding(this) && waterBlockedNow()) InboundGate.release(this);
    }

    private boolean waterBlockedNow() {
        return mc.player != null && KnockbackDelayMath.waterBlocked(waterCheck.get(), mc.player.isInLiquid());
    }

    private static boolean isKnockbackTrigger(Packet<?> packet) {
        if (mc.player == null) return false;
        if (packet instanceof ClientboundSetEntityMotionPacket motion) return isOwnVelocity(motion);
        if (packet instanceof ClientboundBundlePacket bundle) {
            for (Packet<?> sub : bundle.subPackets()) {
                if (sub instanceof ClientboundSetEntityMotionPacket motion && isOwnVelocity(motion)) return true;
            }
        }
        return false;
    }

    private static boolean isOwnVelocity(ClientboundSetEntityMotionPacket motion) {
        return motion.getId() == mc.player.getId()
                && KnockbackDelayMath.nonZeroMotion(motion.getMovement().lengthSqr());
    }

    /** Whether a valid target is under the crosshair or inside the 90-degree field of view and 5-block range. */
    private static boolean validTargetNearCrosshair() {
        if (mc.player == null || mc.level == null) return false;
        Vec3 eye = mc.player.getEyePosition();
        HitResult hit = Crosshair.current();
        if (hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof LivingEntity le
                && validTarget(le)) {
            double distance = Math.sqrt(Math.max(0, le.getBoundingBox().distanceToSqr(eye)));
            if (KnockbackDelayMath.nearCrosshair(0, distance)) return true;
        }
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity le) || !validTarget(le)) continue;
            double distance = Math.sqrt(Math.max(0, le.getBoundingBox().distanceToSqr(eye)));
            if (!KnockbackDelayMath.nearCrosshair(Targets.angleTo(le), distance)) continue;
            if (Targets.visible(le)) return true;
        }
        return false;
    }

    private static boolean validTarget(LivingEntity le) {
        if (mc.player == null || mc.level == null || le == mc.player || !le.isAlive() || le.isDeadOrDying()
                || le.isRemoved() || le.isSpectator() || le.level() != mc.level) {
            return false;
        }
        if (le instanceof Player p) {
            if (p.isCreative() || p.isSpectator()) return false;
        } else if (!(le instanceof Enemy)) {
            return false;
        }
        return !le.isInvisibleTo(mc.player);
    }
}
