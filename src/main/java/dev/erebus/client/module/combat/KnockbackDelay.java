package dev.erebus.client.module.combat;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InboundGate;
import dev.erebus.client.input.InboundPacketTask;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.knockbackdelay.KnockbackDelayMath;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.util.Ping;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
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
 * Delays knockback, whose is picked by the Knockback setting.
 *
 * <p><b>Yours</b> is Vape's KnockbackDelay: your own non-zero velocity packet ({@code ClientboundSetEntityMotionPacket}
 * for your id, alone or in a bundle) starts a hold of Air Delay or Ground Delay, picked by your own grounded ticks, if
 * a visible valid target is in view, the cooldown has passed, you are not in a liquid (with Water Check) and the Chance
 * check passes. Vanilla sends a hit player its knockback in that packet. While it waits you keep your place, and the
 * server takes your position from your client, so you really are still in range and hits you make in that time land.
 * Anticheats that match velocity to their latency probes see the probes wait too, so they do not expect the knockback
 * yet. Explosion knockback travels inside the explosion packet and is not delayed.
 *
 * <p><b>Opponent's</b> delays the knockback your hits deal to the opponent, so they stay where they were for a moment
 * instead of flying away at once. After you attack a valid target, the server's damage event for that target naming you
 * as the attacker ({@code ClientboundDamageEventPacket}) starts a hold of Air Delay or Ground Delay, if the target is
 * still near your crosshair, the cooldown has passed and the Chance check passes.
 *
 * <p>Why the damage event and not the target's velocity packet: when a player is hit, vanilla sends the knockback
 * velocity only to that player ({@code Player.causeExtraKnockback}) and resets its server-side velocity, so you never
 * receive it; you get at most an incidental velocity update, and only when that value changed since the last one. What
 * moves the opponent on your screen is their position updates, which arrive after their own client has taken the
 * knockback. The damage event goes to everyone tracking the target on every hit that lands (not on a shield block, and
 * not on a hit inside the invulnerability ticks that deals no extra damage), and it arrives before those positions.
 *
 * <p>Like Vape's KnockbackDelay, the trigger and every packet that arrives behind it wait, through {@link InboundGate},
 * and are replayed in their arrival order when the delay ends, so the hold looks like a short lag spike and the target's
 * knockback movement never lands before the hit. The hold counts from the damage event, and the knockback movement
 * reaches you about the opponent's own latency after it, so a delay shorter than that shows little. The cost is that,
 * for the delay, everything you see (your own knockback included) is that far behind the server, and the server judges
 * your hits against where the opponent really is. A hold ends at its deadline on the next client tick or the next
 * incoming packet, whichever comes first, so it can finish up to about one tick late.
 *
 * <p>Hits early in a hold cannot count: for 10 ticks after a hit the target ignores further hits unless they are
 * stronger. Once those ticks are over it has already flown off with the knockback on the server, which checks your
 * reach against that real position, so a hit counts only while that position is still in reach; the copy frozen on your
 * screen does not show where it is. Hits that do land during a hold show nothing until it ends, because their damage
 * events wait in the queue too. So with <b>Release when hittable</b> (on by default) a hold lasts at most until the
 * target can be hurt again: the immunity less your round trip, since the damage event was half a round trip old when it
 * arrived and your next attack takes another half to reach the server. Your next hit is then aimed at where the target
 * really is.
 *
 * <p>The damage event must arrive within 1000 ms of your attack, and each attack starts at most one hold. A hit within
 * 475 ms of the start of the previous delayed hit passes straight through, which stops chained holds.
 *
 * <p>The Vape docs do not define the target geometry, the cooldown, the attack window, the grounded tick count or the
 * slider bounds. The 90-degree field of view (45-degree half-angle), 5-block range and 475 ms cooldown follow Vape's
 * reference behavior; the eye-to-box distance, the 1000 ms attack window, the 3 grounded ticks of the target before
 * Ground Delay applies, and the 0..3000 ms slider bounds are Erebus choices. Water Check stops new holds while you or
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

    private final ModeSetting knockback;
    private final NumberSetting chance;
    private final NumberSetting airDelay;
    private final NumberSetting groundDelay;
    private final BoolSetting releaseWhenHittable;
    private final BoolSetting waterCheck;

    private ClientPacketListener lastConnection;
    private LocalPlayer lastPlayer;
    /** Consecutive grounded client ticks of each living entity near you, by entity id. */
    private final Int2IntOpenHashMap groundedTicks = new Int2IntOpenHashMap();
    /** Your own consecutive grounded client ticks, for Air / Ground Delay in Yours mode. */
    private int ownGroundedTicks;
    private final IntOpenHashSet seen = new IntOpenHashSet();
    /** Entity id and send time of your last attack that has not yet started a hold. */
    private int attackedId;
    private long attackedAtNanos;
    private boolean hasAttack;
    /** Hits delayed since the module was turned on, shown in the module list so you can see it working. */
    private int delayedHits;
    /** Start time of the last delayed knockback, for the 475 ms cooldown. */
    private long lastDelayedAtNanos;
    private boolean hasDelayed;

    public KnockbackDelay() {
        super("KnockbackDelay", "Delays knockback. Opponent's: the knockback your hits deal, so the opponent stays in "
                + "place on your screen for a moment. Yours: the knockback you take, so you stay in range and can hit "
                + "back before it applies (Vape's KnockbackDelay). The packets that arrive behind it wait too and are "
                + "replayed in order, so the hold looks like a short lag spike.",
                Category.COMBAT);
        instance = this;
        hide();
        group("General");
        knockback = add(new ModeSetting("Knockback", "Whose knockback is delayed. Opponent's: starts when the server "
                + "confirms your hit on the target; the opponent looks frozen, but hits on that frozen copy count only "
                + "while the real, knocked-back target is still in reach. Yours: starts when your own knockback "
                + "arrives while a target is in view; you stay where you are until the delay ends, so hits you make "
                + "in the meantime really land.", "Opponent's", "Opponent's", "Yours"));
        chance = add(new NumberSetting("Chance", "Percentage chance that the knockback of a hit is delayed.",
                100, 0, 100, 1).unit(" %"));
        airDelay = add(new NumberSetting("Air Delay", "How long to hold when the one taking the knockback (the target, "
                + "or you in Yours mode) had not been on the ground for 3 ticks. Everything you see waits this long.",
                250, 0, 3000, 10).unit(" ms"));
        groundDelay = add(new NumberSetting("Ground Delay", "How long to hold when the one taking the knockback (the "
                + "target, or you in Yours mode) had been on the ground for at least 3 ticks. Everything you see waits "
                + "this long.", 250, 0, 3000, 10).unit(" ms"));
        releaseWhenHittable = add(new BoolSetting("Release when hittable", "End the hold once the target can be hurt "
                + "again (10 ticks after your hit, less your ping), so your next hit goes at where it really is. For "
                + "those 10 ticks the target ignores hits anyway; after them it has been knocked away on the server, "
                + "and a hit counts only if that real position is still in reach, which the frozen copy on your "
                + "screen hides. Off: the full delay is used.", true)
                .visibleWhen(() -> knockback.is("Opponent's")));
        waterCheck = add(new BoolSetting("Water Check", "Do not delay knockback while you or the target are in water "
                + "or another liquid. An active hold ends when you enter one.", true));
    }

    /** Called after your attack on {@code target} has been sent; remembers it so its knockback can be delayed. */
    public static void attacked(Player player, Entity target) {
        KnockbackDelay m = instance;
        if (m == null || !m.isEnabled() || player == null || player != mc.player || target == null) return;
        if (!m.knockback.is("Opponent's")) return;
        if (!(target instanceof LivingEntity le) || !validTarget(le)) return;
        m.attackedId = target.getId();
        m.attackedAtNanos = System.nanoTime();
        m.hasAttack = true;
    }

    /**
     * Asked by {@link InboundGate} about an incoming task that nothing holds, on the client thread. Starts a hold and
     * returns true when every condition passes and the task is the trigger: the server's damage event for your hit
     * on the target you just attacked (Opponent's), or your own non-zero velocity (Yours). The gate then queues it
     * and everything behind it until the delay ends.
     */
    public static boolean startsHold(InboundPacketTask task, long now) {
        KnockbackDelay m = instance;
        if (m == null || !m.isEnabled() || task == null || mc.player == null || mc.level == null) return false;
        if (m.knockback.is("Yours")) return m.startsOwnHold(task, now);
        if (!m.hasAttack) return false;
        if (!KnockbackDelayMath.withinAttackWindow(now, m.attackedAtNanos, true)) {
            m.hasAttack = false;
            return false;
        }
        Packet<?> packet = task.erebus$packet();
        if (packet == null || !isYourHitOn(packet, m.attackedId, mc.player.getId())) return false;
        // This is that hit landing: whatever is decided now, the attack has had its chance.
        m.hasAttack = false;
        if (!KnockbackDelayMath.cooldownElapsed(now, m.lastDelayedAtNanos, m.hasDelayed)) return false;
        if (!(mc.level.getEntity(m.attackedId) instanceof LivingEntity target) || !validTarget(target)) return false;
        if (m.waterBlocked(target)) return false;
        if (!nearCrosshair(target)) return false;
        if (!KnockbackDelayMath.chancePasses(m.chance.get(), ThreadLocalRandom.current().nextDouble())) return false;
        // Like Vape, the cooldown starts when a qualifying knockback arrives, even if the selected delay is zero.
        m.lastDelayedAtNanos = now;
        m.hasDelayed = true;
        double delayMs = KnockbackDelayMath.effectiveDelayMs(KnockbackDelayMath.selectDelayMs(
                m.groundedTicks.get(target.getId()), m.airDelay.get(), m.groundDelay.get()),
                m.releaseWhenHittable.get(), Ping.ms());
        if (!(delayMs > 0)) return false;
        InboundGate.hold(m, now + KnockbackDelayMath.msToNanos(delayMs));
        if (!InboundGate.holding(m)) return false;
        m.delayedHits++;
        return true;
    }

    /**
     * Yours mode, as Vape describes it: your own knockback starts a hold when a valid target is in view, so you keep
     * your place and can trade hits until the delay ends. The server takes your position from your client, so while
     * the knockback waits you really are still in range, unlike the frozen opponent of Opponent's mode.
     */
    private boolean startsOwnHold(InboundPacketTask task, long now) {
        Packet<?> packet = task.erebus$packet();
        if (packet == null || !isOwnKnockback(packet, mc.player.getId())) return false;
        if (!KnockbackDelayMath.cooldownElapsed(now, lastDelayedAtNanos, hasDelayed)) return false;
        if (KnockbackDelayMath.waterBlocked(waterCheck.get(), mc.player.isInLiquid())) return false;
        if (!targetInView()) return false;
        if (!KnockbackDelayMath.chancePasses(chance.get(), ThreadLocalRandom.current().nextDouble())) return false;
        lastDelayedAtNanos = now;
        hasDelayed = true;
        double delayMs = KnockbackDelayMath.selectDelayMs(ownGroundedTicks, airDelay.get(), groundDelay.get());
        if (!(delayMs > 0)) return false;
        InboundGate.hold(this, now + KnockbackDelayMath.msToNanos(delayMs));
        if (!InboundGate.holding(this)) return false;
        delayedHits++;
        return true;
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
        ownGroundedTicks = 0;
        delayedHits = 0;
        hasAttack = false;
        hasDelayed = false;
        lastDelayedAtNanos = 0;
    }

    @Override
    public String suffix() {
        if (InboundGate.holding(this)) return "holding";
        return delayedHits == 1 ? "1 hit" : delayedHits + " hits";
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
        ownGroundedTicks = mc.player.onGround() ? Math.min(ownGroundedTicks + 1, 1000) : 0;
    }

    private boolean waterBlocked(LivingEntity target) {
        if (mc.player == null) return false;
        return KnockbackDelayMath.waterBlocked(waterCheck.get(), mc.player.isInLiquid() || target.isInLiquid());
    }

    /** Whether the packet, or a packet inside a bundle, is the server's damage event for your hit on the target. */
    private static boolean isYourHitOn(Packet<?> packet, int targetId, int yourId) {
        if (packet instanceof ClientboundDamageEventPacket damage) return isYourHitOn(damage, targetId, yourId);
        if (packet instanceof ClientboundBundlePacket bundle) {
            for (Packet<?> sub : bundle.subPackets()) {
                if (sub instanceof ClientboundDamageEventPacket damage && isYourHitOn(damage, targetId, yourId)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Whether the packet, or a packet inside a bundle, sets your own velocity to something non-zero. */
    private static boolean isOwnKnockback(Packet<?> packet, int yourId) {
        if (packet instanceof ClientboundSetEntityMotionPacket motion) return isOwnKnockback(motion, yourId);
        if (packet instanceof ClientboundBundlePacket bundle) {
            for (Packet<?> sub : bundle.subPackets()) {
                if (sub instanceof ClientboundSetEntityMotionPacket motion && isOwnKnockback(motion, yourId)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isOwnKnockback(ClientboundSetEntityMotionPacket motion, int yourId) {
        return motion.getId() == yourId && KnockbackDelayMath.nonZeroMotion(motion.getMovement().lengthSqr());
    }

    /** Whether a visible valid target is under the crosshair, or inside the 90-degree field of view and 5 blocks. */
    private static boolean targetInView() {
        HitResult hit = Crosshair.current();
        if (hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof LivingEntity le
                && validTarget(le) && nearCrosshair(le)) {
            return true;
        }
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof LivingEntity le && validTarget(le) && nearCrosshair(le) && Targets.visible(le)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isYourHitOn(ClientboundDamageEventPacket damage, int targetId, int yourId) {
        return KnockbackDelayMath.isYourHit(damage.entityId(), damage.sourceCauseId(), targetId, yourId);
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
