package dev.erebus.client.module.combat;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.knockbackdelay.InboundHold;
import dev.erebus.client.module.combat.knockbackdelay.InboundPacketTask;
import dev.erebus.client.module.combat.knockbackdelay.KnockbackDelayMath;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Delays your own incoming knockback so it applies later instead of immediately reducing its strength. Based on Vape's
 * KnockbackDelay docs: a hold starts only when the server sends your player a non-zero velocity packet while a valid
 * target is in view and the Chance check passes, and the selected Air Delay or Ground Delay is then applied to that
 * knockback.
 *
 * <p>Only the player's own knockback task, {@link ClientboundSetEntityMotionPacket}, is held. Every other incoming
 * gameplay task (other entities' movement, health, damage, latency probes, cookies, teleports, inventory and so on)
 * runs immediately, so target positions, feedback packets and position corrections stay current during a hold; this
 * avoids the frozen entities, missed follow-up hits, desync and unfair-advantage kicks that holding every packet
 * caused. If the own velocity arrives inside a {@link ClientboundBundlePacket}, that one bundle task is held as a
 * unit. Packets are replayed through the vanilla {@code PacketProcessor} task, so {@code shouldHandleMessage} and
 * normal error handling run as usual. A hold releases on its due time at the next client tick or arriving inbound
 * task, whichever comes first, so it can finish up to about one tick late.
 *
 * <p>A knockback within 475 ms of the start of the previous delayed knockback passes straight through; this follows
 * Vape's guard and stops chained holds and bursts. If another own knockback packet arrives while a hold is active,
 * it replaces the held task without moving the deadline, so the newer absolute motion is the one that applies. A teleport (position or rotation), login, respawn, configuration
 * switch, disconnect, death (combat kill or zero health) or a connection or player change drops the held task without
 * replaying it. A player teleport is never held. Explosion knockback in {@code ClientboundExplodePacket} is a
 * different packet and is not delayed.
 *
 * <p>The Vape docs do not define the target geometry, the cooldown, the grounded tick count or the slider bounds. The
 * 90-degree field of view (45-degree half-angle), 5-block range and 475 ms cooldown follow Vape's reference behavior;
 * the eye-to-box distance, the 3 grounded ticks before Ground Delay applies, and the 0..1000 ms slider bounds are
 * Erebus choices. Water Check stops new holds and ends an active hold on the next inbound task or client tick check
 * after you enter water or another liquid.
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

    /** Holds only the player's own knockback velocity task. */
    private final InboundHold<InboundPacketTask> hold = new InboundHold<>();
    private ClientPacketListener heldConnection;
    private LocalPlayer heldPlayer;
    private ClientPacketListener lastConnection;
    private LocalPlayer lastPlayer;
    private int groundedTicks;
    /** Start time of the last delayed knockback, for the 475 ms cooldown. */
    private long lastDelayedAtNanos;
    private boolean hasDelayed;
    /** True while a held task is being replayed through the vanilla task handler. */
    private static boolean replaying;

    public KnockbackDelay() {
        super("KnockbackDelay", "Delays your own incoming knockback packet after you are hit, so knockback arrives "
                + "later instead of immediately reducing its strength. Starts only when a valid target is in view, "
                + "the cooldown has passed and the chance check passes. Only your velocity packet waits; other "
                + "incoming packets keep flowing normally.", Category.COMBAT);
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
     * Called by the inbound task mixin at the head of {@code PacketProcessor$ListenerAndPacket.handle()} on the
     * client thread. Returns true only when the task is the player's own knockback velocity and was queued; every
     * other task runs immediately.
     */
    public static boolean tryHold(InboundPacketTask task) {
        KnockbackDelay m = instance;
        if (m == null || !m.isEnabled() || replaying || task == null) return false;
        if (!mc.isSameThread() || mc.player == null || mc.level == null) return false;
        ClientPacketListener conn = mc.getConnection();
        if (conn == null || task.erebus$listener() != conn) return false;
        Packet<?> packet = task.erebus$packet();
        if (packet == null) return false;
        return m.intercept(task, packet, conn, System.nanoTime());
    }

    /** Handles one incoming game task on the client thread. */
    private boolean intercept(InboundPacketTask task, Packet<?> packet, ClientPacketListener conn, long now) {
        if (hold.holding()) {
            if (heldConnection != conn || heldPlayer != mc.player) {
                dropHold();
            } else if (endsHold(packet)) {
                dropHold();
                return false;
            } else if (hold.due(now)) {
                flushHold();
                now = System.nanoTime();
            } else if (waterBlockedNow()) {
                flushHold();
                now = System.nanoTime();
            }
            // A newer own knockback replaces the held one without extending the deadline, so an older motion packet
            // cannot apply after it. Every other task passes immediately while the trigger waits.
            if (hold.holding()) {
                if (isKnockbackTrigger(packet) && hold.replace(task, hold.releaseAtNanos())) {
                    heldConnection = conn;
                    heldPlayer = mc.player;
                    return true;
                }
                return false;
            }
        }
        if (!isKnockbackTrigger(packet)) return false;
        // A bundle that also carries a teleport, respawn, configuration switch or death must never wait.
        if (endsHold(packet)) return false;
        if (!KnockbackDelayMath.cooldownElapsed(now, lastDelayedAtNanos, hasDelayed)) return false;
        if (waterBlockedNow()) return false;
        if (!validTargetNearCrosshair()) return false;
        if (!KnockbackDelayMath.chancePasses(chance.get(), ThreadLocalRandom.current().nextDouble())) return false;
        // Like Vape, the cooldown starts when a qualifying knockback arrives, even if the selected delay is zero.
        lastDelayedAtNanos = now;
        hasDelayed = true;
        double delayMs = KnockbackDelayMath.selectDelayMs(groundedTicks, airDelay.get(), groundDelay.get());
        if (!(delayMs > 0)) return false;
        if (!hold.start(task, now + KnockbackDelayMath.msToNanos(delayMs))) return false;
        heldConnection = conn;
        heldPlayer = mc.player;
        return true;
    }

    @Override
    protected void onEnable() {
        dropHold();
        groundedTicks = 0;
        hasDelayed = false;
        lastDelayedAtNanos = 0;
        lastConnection = mc.getConnection();
        lastPlayer = mc.player;
    }

    @Override
    protected void onDisable() {
        if (hold.holding()) {
            boolean same = mc.isSameThread() && heldConnection == mc.getConnection() && heldPlayer == mc.player;
            if (same) flushHold();
            else dropHold();
        }
        dropHold();
        groundedTicks = 0;
        hasDelayed = false;
        lastDelayedAtNanos = 0;
        lastConnection = null;
        lastPlayer = null;
    }

    @Override
    public String suffix() {
        if (hold.holding()) return "holding";
        return KnockbackDelayMath.groundDelay(groundedTicks) ? "ground" : "air";
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null || mc.getConnection() == null) {
            dropHold();
            groundedTicks = 0;
            hasDelayed = false;
            lastDelayedAtNanos = 0;
            lastConnection = null;
            lastPlayer = null;
            return;
        }
        ClientPacketListener conn = mc.getConnection();
        if (conn != lastConnection || mc.player != lastPlayer) {
            if (hold.holding() && (heldConnection != conn || heldPlayer != mc.player)) dropHold();
            groundedTicks = 0;
            hasDelayed = false;
            lastDelayedAtNanos = 0;
            lastConnection = conn;
            lastPlayer = mc.player;
        }
        if (mc.player.onGround()) groundedTicks = Math.min(groundedTicks + 1, 1000);
        else groundedTicks = 0;

        if (hold.holding()) {
            if (heldConnection != conn || heldPlayer != mc.player) {
                dropHold();
            } else if (mc.player.isDeadOrDying() || mc.player.isRemoved()) {
                dropHold();
            } else if (waterBlockedNow()) {
                flushHold();
            } else if (hold.due(System.nanoTime())) {
                flushHold();
            }
        }
    }

    /** Replays the held velocity task if the same connection, player and world are still live. */
    private void flushHold() {
        ClientPacketListener conn = heldConnection;
        LocalPlayer player = heldPlayer;
        InboundPacketTask task = hold.take();
        heldConnection = null;
        heldPlayer = null;
        if (task == null) return;
        if (!mc.isSameThread() || conn == null || player == null || mc.getConnection() != conn
                || mc.player != player || mc.level == null || task.erebus$listener() != conn) {
            return;
        }
        replaying = true;
        try {
            task.erebus$replay();
        } finally {
            replaying = false;
        }
    }

    private void dropHold() {
        hold.drop();
        heldConnection = null;
        heldPlayer = null;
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

    /**
     * Packets after which a held velocity would be stale or unsafe: teleports, respawn or login, configuration
     * switches, disconnect and death. Bundles are checked one sub-packet at a time; a small budget stops a deeply
     * nested bundle from costing much.
     */
    private static boolean endsHold(Packet<?> packet) {
        Deque<Packet<?>> pending = new ArrayDeque<>();
        pending.add(packet);
        for (int budget = 256; !pending.isEmpty() && budget > 0; budget--) {
            Packet<?> p = pending.removeFirst();
            if (p instanceof ClientboundBundlePacket bundle) {
                for (Packet<?> sub : bundle.subPackets()) pending.addLast(sub);
                continue;
            }
            if (p instanceof ClientboundStartConfigurationPacket
                    || p instanceof ClientboundLoginPacket
                    || p instanceof ClientboundRespawnPacket
                    || p instanceof ClientboundDisconnectPacket
                    || p instanceof ClientboundPlayerPositionPacket
                    || p instanceof ClientboundPlayerRotationPacket
                    || p instanceof ClientboundPlayerCombatKillPacket) {
                return true;
            }
            if (p instanceof ClientboundSetHealthPacket health && health.getHealth() <= 0.0f) return true;
        }
        return false;
    }
}
