package dev.erebus.client.module.combat;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InboundGate;
import dev.erebus.client.input.InboundPacketTask;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.knockbackdelay.KnockbackDelayMath;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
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
 * Delays the knockback your hits deal to the opponent, so they stay where they were for a moment instead of flying
 * away at once. After you attack a valid target, the server's next velocity packet for that target
 * ({@code ClientboundSetEntityMotionPacket}, which vanilla sends to everyone tracking the target when it is hurt) starts
 * a hold of Air Delay or Ground Delay, if the target is still near your crosshair, the cooldown has passed and the Chance
 * check passes.
 *
 * <p>Like Vape's KnockbackDelay, the velocity packet and every packet that arrives behind it wait, through
 * {@link InboundGate}, and are replayed in their arrival order when the delay ends. Holding only the target's velocity
 * would let its later position updates through first and the replayed knockback would then be applied on top of a
 * position the server has already moved past; holding the whole stream keeps every entity consistent and looks like a
 * short lag spike. The cost is that, for the delay, everything you see (your own knockback included) is that far behind
 * the server, and the server judges your hits against where the opponent really is. A hold ends at its deadline on the
 * next client tick or the next incoming packet, whichever comes first, so it can finish up to about one tick late.
 *
 * <p>The velocity packet must arrive within 1000 ms of your attack, and each attack starts at most one hold. Someone
 * else's hit on the same target in that window looks the same and is delayed too. A knockback within 475 ms of the
 * start of the previous delayed knockback passes straight through, which stops chained holds.
 *
 * <p>The Vape docs do not define the target geometry, the cooldown, the attack window, the grounded tick count or the
 * slider bounds. The 90-degree field of view (45-degree half-angle), 5-block range and 475 ms cooldown follow Vape's
 * reference behavior; the eye-to-box distance, the 1000 ms attack window, the 3 grounded ticks of the target before
 * Ground Delay applies, and the 0..1000 ms slider bounds are Erebus choices. Water Check stops new holds while you or
 * the target are in water or another liquid, and ends an active hold on the next client tick after you enter one.
 *
 * <p>KnockbackDelay is hidden until the hidden terminal command <code>unlock</code> unlocks hidden modules for the
 * current session. That command prints a responsibility notice and is not listed by <code>help</code> or Tab
 * completion.
 */
public final class KnockbackDelay extends Module {
    /** Entities farther than this from you are not tracked for Air / Ground Delay: you cannot hit them anyway. */
    private static final double TRACK_RANGE = 8.0;

    private static KnockbackDelay instance;

    private final NumberSetting chance;
    private final NumberSetting airDelay;
    private final NumberSetting groundDelay;
    private final BoolSetting waterCheck;

    private ClientPacketListener lastConnection;
    private LocalPlayer lastPlayer;
    /** Consecutive grounded client ticks of each living entity near you, by entity id. */
    private final Int2IntOpenHashMap groundedTicks = new Int2IntOpenHashMap();
    private final IntOpenHashSet seen = new IntOpenHashSet();
    /** Entity id and send time of your last attack that has not yet started a hold. */
    private int attackedId;
    private long attackedAtNanos;
    private boolean hasAttack;
    /** Start time of the last delayed knockback, for the 475 ms cooldown. */
    private long lastDelayedAtNanos;
    private boolean hasDelayed;

    public KnockbackDelay() {
        super("KnockbackDelay", "Delays the knockback your hits deal to the opponent, so they stay in place for a "
                + "moment instead of flying away at once. Starts when the server's velocity packet for the target you "
                + "just hit arrives, the target is in view, the cooldown has passed and the chance check passes. The "
                + "packets that arrive behind it wait too and are replayed in order, so the hold looks like a short "
                + "lag spike.", Category.COMBAT);
        instance = this;
        hide();
        group("General");
        chance = add(new NumberSetting("Chance", "Percentage chance that the knockback of a hit is delayed.",
                100, 0, 100, 1).unit(" %"));
        airDelay = add(new NumberSetting("Air Delay", "Delay when the target had not been on the ground for 3 ticks "
                + "when its knockback arrived.", 100, 0, 1000, 10).unit(" ms"));
        groundDelay = add(new NumberSetting("Ground Delay", "Delay when the target had been on the ground for at "
                + "least 3 ticks when its knockback arrived.", 100, 0, 1000, 10).unit(" ms"));
        waterCheck = add(new BoolSetting("Water Check", "Do not delay knockback while you or the target are in water "
                + "or another liquid. An active hold ends when you enter one.", true));
    }

    /** Called after your attack on {@code target} has been sent; remembers it so its knockback can be delayed. */
    public static void attacked(Player player, Entity target) {
        KnockbackDelay m = instance;
        if (m == null || !m.isEnabled() || player == null || player != mc.player || target == null) return;
        if (!(target instanceof LivingEntity le) || !validTarget(le)) return;
        m.attackedId = target.getId();
        m.attackedAtNanos = System.nanoTime();
        m.hasAttack = true;
    }

    /**
     * Asked by {@link InboundGate} about an incoming task that nothing holds, on the client thread. Starts a hold and
     * returns true when it is the knockback of the target you just hit and every condition passes; the gate then
     * queues it and everything behind it until the delay ends.
     */
    public static boolean startsHold(InboundPacketTask task, long now) {
        KnockbackDelay m = instance;
        if (m == null || !m.isEnabled() || !m.hasAttack || task == null || mc.player == null || mc.level == null) {
            return false;
        }
        if (!KnockbackDelayMath.withinAttackWindow(now, m.attackedAtNanos, true)) {
            m.hasAttack = false;
            return false;
        }
        Packet<?> packet = task.erebus$packet();
        if (packet == null || !isTargetKnockback(packet, m.attackedId)) return false;
        // This is the knockback of that hit: whatever is decided now, the attack has had its chance.
        m.hasAttack = false;
        if (!KnockbackDelayMath.cooldownElapsed(now, m.lastDelayedAtNanos, m.hasDelayed)) return false;
        if (!(mc.level.getEntity(m.attackedId) instanceof LivingEntity target) || !validTarget(target)) return false;
        if (m.waterBlocked(target)) return false;
        if (!nearCrosshair(target)) return false;
        if (!KnockbackDelayMath.chancePasses(m.chance.get(), ThreadLocalRandom.current().nextDouble())) return false;
        // Like Vape, the cooldown starts when a qualifying knockback arrives, even if the selected delay is zero.
        m.lastDelayedAtNanos = now;
        m.hasDelayed = true;
        double delayMs = KnockbackDelayMath.selectDelayMs(m.groundedTicks.get(target.getId()),
                m.airDelay.get(), m.groundDelay.get());
        if (!(delayMs > 0)) return false;
        InboundGate.hold(m, now + KnockbackDelayMath.msToNanos(delayMs));
        return InboundGate.holding(m);
    }

    @Override
    protected void onEnable() {
        InboundGate.release(this);
        reset();
        lastConnection = mc.getConnection();
        lastPlayer = mc.player;
    }

    @Override
    protected void onDisable() {
        // Replays what this hold kept, in order, if nothing else still holds.
        InboundGate.release(this);
        reset();
        lastConnection = null;
        lastPlayer = null;
    }

    private void reset() {
        groundedTicks.clear();
        hasAttack = false;
        hasDelayed = false;
        lastDelayedAtNanos = 0;
    }

    @Override
    public String suffix() {
        return InboundGate.holding(this) ? "holding" : null;
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null || mc.getConnection() == null) {
            reset();
            lastConnection = null;
            lastPlayer = null;
            return;
        }
        ClientPacketListener conn = mc.getConnection();
        if (conn != lastConnection || mc.player != lastPlayer) {
            reset();
            lastConnection = conn;
            lastPlayer = mc.player;
        }
        trackGrounded();

        if (InboundGate.holding(this) && waterCheck.get() && mc.player.isInLiquid()) InboundGate.release(this);
    }

    /** Counts each nearby living entity's grounded streak; entities that left range are forgotten. */
    private void trackGrounded() {
        seen.clear();
        double rangeSq = TRACK_RANGE * TRACK_RANGE;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity le) || le == mc.player || le.distanceToSqr(mc.player) > rangeSq) {
                continue;
            }
            int id = le.getId();
            seen.add(id);
            groundedTicks.put(id, le.onGround() ? Math.min(groundedTicks.get(id) + 1, 1000) : 0);
        }
        groundedTicks.keySet().removeIf(id -> !seen.contains(id));
    }

    private boolean waterBlocked(LivingEntity target) {
        if (mc.player == null) return false;
        return KnockbackDelayMath.waterBlocked(waterCheck.get(), mc.player.isInLiquid() || target.isInLiquid());
    }

    /** Whether the packet, or a packet inside a bundle, gives the attacked entity non-zero velocity. */
    private static boolean isTargetKnockback(Packet<?> packet, int targetId) {
        if (packet instanceof ClientboundSetEntityMotionPacket motion) return isVelocityOf(motion, targetId);
        if (packet instanceof ClientboundBundlePacket bundle) {
            for (Packet<?> sub : bundle.subPackets()) {
                if (sub instanceof ClientboundSetEntityMotionPacket motion && isVelocityOf(motion, targetId)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isVelocityOf(ClientboundSetEntityMotionPacket motion, int targetId) {
        return motion.getId() == targetId && KnockbackDelayMath.nonZeroMotion(motion.getMovement().lengthSqr());
    }

    /** Whether the target is under the crosshair, or inside the 90-degree field of view and 5-block range. */
    private static boolean nearCrosshair(LivingEntity target) {
        Vec3 eye = mc.player.getEyePosition();
        double distance = Math.sqrt(Math.max(0, target.getBoundingBox().distanceToSqr(eye)));
        HitResult hit = Crosshair.current();
        if (hit instanceof EntityHitResult entityHit && entityHit.getEntity() == target) {
            return KnockbackDelayMath.nearCrosshair(0, distance);
        }
        return KnockbackDelayMath.nearCrosshair(Targets.angleTo(target), distance);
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
