package dev.erebus.client.module.combat;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InboundGate;
import dev.erebus.client.input.InboundPacketTask;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.knockbackdelay.KnockbackDelayMath;
import dev.erebus.client.module.combat.knockbackdelay.KnockbackDelaySettings;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.util.Ping;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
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
 * <p><b>Yours</b> (the default) is Vape's KnockbackDelay: your own non-zero velocity packet
 * ({@code ClientboundSetEntityMotionPacket} for your id, alone or in a bundle) starts a hold of Air Delay or Ground
 * Delay, picked by your own grounded ticks, if a visible valid target is in view, the cooldown has passed, you are not
 * in a liquid (with Water Check) and the Chance check passes. Vanilla sends a hit player its knockback in that packet.
 * While it waits you keep your place, and the server takes your position from your client, so you really are still in
 * range and hits you make in that time land.
 * Anticheats that match velocity to their latency probes see the probes wait too, so they do not expect the knockback
 * yet. Explosion knockback travels inside the explosion packet and is not delayed. A knockback that is itself being
 * replayed (it waited behind Blink, or it ended a hold early) never starts a hold, so holds cannot chain.
 *
 * <p>Why Yours wins trades: once a hit lands on you, the opponent cannot hurt you again for 10 ticks (your hurt
 * immunity, 500 ms), and their attack is recharging. Standing still in that window costs nothing, and being knocked
 * away during it only takes you out of your own reach. So with <b>Release on hit</b> (on by default) a hold starts
 * only if your attack will be charged before it must end, and it ends at your next hit on a valid target: the
 * knockback velocity is replayed at the head of the attack, in the same tick and just before it, and the rest of the
 * queue right after the attack has gone out. Vanilla's attack then slows you as it always does after a charged sprint
 * hit on a player (horizontal speed times 0.6), and the knockback you just took is part of that speed, as when a
 * knockback and your hit fall in the same tick by chance; a crit is not a sprint hit and keeps the full knockback.
 * Either way the knockback now carries you away right after your hit, while your attack recharges, instead of when
 * the opponent hit you, while you could still hit back. Until then the server's world stands still on your screen,
 * and the anticheat judges your hit by what you saw, because the latency probe behind the knockback is still
 * queued; so the hit lands on the opponent you see even if your earlier hit has already knocked them away. The
 * anticheat sees the velocity taken between the two latency probes that bracket it, as it would from a client that
 * lagged. A Yours hold is not cut at your hurt immunity: when you both swing at once, your attack recharges about
 * 450 ms after their knockback reaches you, so a hold that ended sooner would end before you could hit back.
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
 * <p>In both modes another hit on you ends a hold at once: a damage event caused by another entity, or your own
 * knockback, queued while the hold runs. The queue replays then, that hit included. Holding on would hide the damage
 * you take, and your health with it, until the hold ends (you could die with no warning), and leave a second
 * knockback waiting behind the first, which anticheats that count pending velocities (Grim) flag. Damage with no
 * causing entity, such as fire or a fall, does not end a hold.
 *
 * <p><b>Hit effects</b> (on by default): the server's answer to your hit (the attack sound, the target's hurt sound
 * and its damage event, the hurt flash) waits in the queue during a hold, so a hit then would show only the crit
 * particles the client draws itself, even when it lands. With it on, a hit during a hold is shown at once: when it
 * probably counts (the target's 500 ms hurt immunity from your last counted hit has passed, an estimate from your own
 * attack times), the hurt flash and sound and your crit, strong or weak attack sound; otherwise the no-damage sound.
 * A hit made just before a hold whose answer is in the queue is shown when the hold starts. The server's own effects
 * still play when the hold ends.
 *
 * <p>The damage event must arrive within 1000 ms of your attack, and each attack starts at most one hold. A hit within
 * 475 ms of the start of the previous delayed hit, or of a hold that another hit ended early, passes straight
 * through, which stops chained holds: the damage event that ends a hold early arrives just ahead of the knockback of
 * the same hit, which would otherwise start a new hold at once.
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
    private final BoolSetting releaseOnHit;
    private final BoolSetting releaseWhenHittable;
    private final BoolSetting hitEffects;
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
    /** Send time of your last hit on each target that probably counted, by entity id, for the hurt immunity. */
    private final Int2LongOpenHashMap lastCountedHit = new Int2LongOpenHashMap();
    /** Your attack charge and crit at the head of the attack, before vanilla resets them; read once it was sent. */
    private float attackCharge;
    private boolean attackCrit;
    /** Set at the head of an attack that ends a Yours hold (Release on hit); the hold ends once it has gone out. */
    private boolean releaseAfterAttack;
    /**
     * Your last hit made while nothing was held, for Hit effects: when a hold starts before the server's answer to
     * it has arrived, that answer waits in the queue too, so the hit is shown when the hold starts.
     */
    private int unansweredId;
    private long unansweredAtNanos;
    private boolean unansweredCounts;
    private boolean hasUnanswered;
    private float unansweredCharge;
    private boolean unansweredCrit;

    public KnockbackDelay() {
        super("KnockbackDelay", "Delays knockback. Yours: the knockback you take, so you stay in range and can hit "
                + "back before it applies (Vape's KnockbackDelay). Opponent's: the knockback your hits deal, so the "
                + "opponent stays in place on your screen for a moment. The packets that arrive behind it wait too and "
                + "are replayed in order, so the hold looks like a short lag spike; another hit on you ends it.",
                Category.COMBAT);
        instance = this;
        hide();
        group("General");
        knockback = add(new ModeSetting("Knockback", "Whose knockback is delayed. Yours: starts when your own "
                + "knockback arrives while a target is in view; you stay where you are until the delay ends, so hits "
                + "you make in the meantime really land. Opponent's: starts when the server confirms your hit on the "
                + "target; the opponent looks frozen, but hits on that frozen copy count only while the real, "
                + "knocked-back target is still in reach.", "Yours", "Yours", "Opponent's"));
        chance = add(new NumberSetting("Chance", "Percentage chance that the knockback of a hit is delayed.",
                100, 0, 100, 1).unit(" %"));
        airDelay = add(new NumberSetting("Air Delay", "How long to hold when the one taking the knockback (the target, "
                + "or you in Yours mode) had not been on the ground for 3 ticks; with Release on hit (Yours) or "
                + "Release when hittable (Opponent's), the longest a hold lasts. Everything you see waits that long.",
                KnockbackDelaySettings.DEFAULT_DELAY_MS, 0, 3000, 10).unit(" ms"));
        groundDelay = add(new NumberSetting("Ground Delay", "How long to hold when the one taking the knockback (the "
                + "target, or you in Yours mode) had been on the ground for at least 3 ticks; with Release on hit "
                + "(Yours) or Release when hittable (Opponent's), the longest a hold lasts. Everything you see waits "
                + "that long.",
                KnockbackDelaySettings.DEFAULT_DELAY_MS, 0, 3000, 10).unit(" ms"));
        releaseOnHit = add(new BoolSetting("Release on hit", "Hold only if your attack is charged in time to hit "
                + "back, and end the hold at your next hit: your knockback lands in the same tick just before it, so a "
                + "charged sprint hit's slowdown takes 40% off it, and it carries you away right after hitting, while "
                + "your attack recharges, instead of while you could still hit back. Off: the hold lasts the full "
                + "delay.", true)
                .visibleWhen(() -> knockback.is("Yours")));
        releaseWhenHittable = add(new BoolSetting("Release when hittable", "End the hold once the target can be hurt "
                + "again (10 ticks after your hit, less your ping), so your next hit goes at where it really is. For "
                + "those 10 ticks the target ignores hits anyway; after them it has been knocked away on the server, "
                + "and a hit counts only if that real position is still in reach, which the frozen copy on your "
                + "screen hides. Off: the full delay is used.", true)
                .visibleWhen(() -> knockback.is("Opponent's")));
        hitEffects = add(new BoolSetting("Hit effects", "Show your hits during a hold at once: the target's hurt flash "
                + "and sound and your attack sound (crit, strong or weak) when the hit probably counts, the no-damage "
                + "sound when it falls inside the target's half-second hurt immunity. The server's own effects wait "
                + "in the queue and play again when the hold ends. A hit that ends the hold shows the usual way.",
                true));
        waterCheck = add(new BoolSetting("Water Check", "Do not delay knockback while you or the target are in water "
                + "or another liquid. An active hold ends when you enter one.", true));
    }

    @Override
    public void migrateSettings(com.google.gson.JsonObject saved) {
        KnockbackDelaySettings.migrate(saved);
    }

    /**
     * Called before your attack goes out: notes its charge and whether it is a critical hit, which vanilla's own
     * attack resets before {@link #attacked} runs. With Release on hit, an attack on a valid target during a Yours hold
     * ends it: your knockback is applied now, so vanilla's attack slowdown that follows applies to it, and the rest of
     * the queue once the attack has gone out ({@link #afterAttack}).
     */
    public static void beforeAttack(Player player, Entity target) {
        KnockbackDelay m = instance;
        if (m == null || !m.isEnabled() || player == null || player != mc.player) return;
        m.attackCharge = player.getAttackStrengthScale(0.5f);
        m.attackCrit = m.attackCharge > KnockbackDelayMath.FULL_CHARGE && canCriticalAttack(player, target);
        if (m.knockback.is("Yours") && m.releaseOnHit.get() && InboundGate.holding(m)
                && target instanceof LivingEntity le && validTarget(le)) {
            m.releaseAfterAttack = true;
            // Only the knockback, the oldest task waiting: the latency probe behind it stays queued, so the
            // anticheat still judges this attack by what you saw, as the server's world did not move on your screen.
            InboundGate.replayTrigger(m);
        }
    }

    /**
     * Called once your attack has gone out and every other attack hook has run: ends the Yours hold the attack was
     * marked to end at its head, replaying the rest of the queue in order.
     */
    public static void afterAttack() {
        KnockbackDelay m = instance;
        if (m == null || !m.releaseAfterAttack) return;
        m.releaseAfterAttack = false;
        InboundGate.release(m);
    }

    /**
     * Called after your attack on {@code target} has been sent. Opponent's: remembers it so its knockback can be
     * delayed. Both modes: during a hold, shows the hit at once with Hit effects.
     */
    public static void attacked(Player player, Entity target) {
        KnockbackDelay m = instance;
        if (m == null || !m.isEnabled() || player == null || player != mc.player || target == null) return;
        if (!(target instanceof LivingEntity le) || !validTarget(le)) return;
        long now = System.nanoTime();
        int id = target.getId();
        boolean counts = KnockbackDelayMath.hitCounts(now, m.lastCountedHit.get(id), m.lastCountedHit.containsKey(id));
        if (counts) {
            if (m.lastCountedHit.size() > 64) m.lastCountedHit.clear();
            m.lastCountedHit.put(id, now);
        }
        if (InboundGate.holding(m)) {
            // A hit that ends the hold needs no stand-in: the server's answer to it arrives after the hold.
            if (m.hitEffects.get() && !m.releaseAfterAttack) m.showHit(le, counts, m.attackCharge, m.attackCrit);
        } else {
            m.unansweredId = id;
            m.unansweredAtNanos = now;
            m.unansweredCounts = counts;
            m.unansweredCharge = m.attackCharge;
            m.unansweredCrit = m.attackCrit;
            m.hasUnanswered = true;
        }
        if (!m.knockback.is("Opponent's")) return;
        m.attackedId = id;
        m.attackedAtNanos = now;
        m.hasAttack = true;
    }

    /**
     * Plays the effects of your hit locally, as vanilla would once the server's answer arrives: the server sends the
     * attack sounds, the hurt sound and the damage event (the hurt flash), and during a hold all of them wait in the
     * queue. Crit particles on a player already show from the client's own attack, so they are added for mobs only.
     */
    private void showHit(LivingEntity target, boolean counts, float charge, boolean crit) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        if (!counts) {
            playAt(p, SoundEvents.PLAYER_ATTACK_NODAMAGE, 1.0f, 1.0f);
            return;
        }
        boolean full = charge > KnockbackDelayMath.FULL_CHARGE;
        if (crit) {
            playAt(p, SoundEvents.PLAYER_ATTACK_CRIT, 1.0f, 1.0f);
            if (!(target instanceof RemotePlayer)) p.crit(target);
        } else {
            playAt(p, full ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_WEAK, 1.0f, 1.0f);
        }
        DamageSource source = p.damageSources().playerAttack(p);
        target.handleDamageEvent(source); // the hurt flash; on the client its own hurt sound is silent
        if (target.isSilent()) return;
        var sounds = (dev.erebus.client.mixin.LivingEntitySoundInvoker) target;
        SoundEvent hurt = sounds.erebus$hurtSound(source);
        if (hurt != null) {
            float pitch = (target.getRandom().nextFloat() - target.getRandom().nextFloat()) * 0.2f + 1.0f;
            playAt(target, hurt, sounds.erebus$soundVolume(), pitch);
        }
    }

    /**
     * When a hold starts: shows your last hit if the server's answer to it is now in the queue. In Opponent's mode the
     * damage event that starts the hold is that answer. In Yours mode it is when the hit was too recent for the answer
     * to have arrived (about one round trip) and the target shows no hurt flash yet.
     */
    private void showUnansweredHit(long now, boolean answerIsTrigger) {
        if (!hasUnanswered) return;
        hasUnanswered = false;
        if (!hitEffects.get() || mc.level == null) return;
        if (!answerIsTrigger && !KnockbackDelayMath.answerPending(now, unansweredAtNanos, Ping.ms())) return;
        if (!(mc.level.getEntity(unansweredId) instanceof LivingEntity target) || !validTarget(target)) return;
        if (target.hurtTime > 0) return; // the answer did arrive: vanilla already showed it
        showHit(target, unansweredCounts, unansweredCharge, unansweredCrit);
    }

    private static void playAt(Entity at, SoundEvent sound, float volume, float pitch) {
        mc.level.playLocalSound(at.getX(), at.getY(), at.getZ(), sound, at.getSoundSource(), volume, pitch, false);
    }

    /** Vanilla's critical hit rule ({@code Player.canCriticalAttack}), which is private, less the charge check. */
    private static boolean canCriticalAttack(Player p, Entity target) {
        return p.fallDistance > 0 && !p.onGround() && !p.onClimbable() && !p.isInWater() && !p.isMobilityRestricted()
                && !p.isPassenger() && target instanceof LivingEntity && !p.isSprinting();
    }

    /** Whether this module holds and its deadline has not passed: asked by {@link InboundGate} before an offer. */
    public static boolean holdsBefore(long now) {
        KnockbackDelay m = instance;
        return m != null && InboundGate.holdingUntilAfter(m, now);
    }

    /**
     * Asked by {@link InboundGate} about a task queued into a hold of this module that was already running. When it
     * is another hit on you (a damage event caused by another entity, or your own knockback), the hold ends now and
     * the queue replays, this task included: holding on would hide the damage you take, and your health with it,
     * until the hold ends, and leave a second knockback waiting, which anticheats that count pending velocities flag.
     */
    public static void queuedDuringHold(InboundPacketTask task) {
        KnockbackDelay m = instance;
        if (m == null || mc.player == null || task == null) return;
        Packet<?> packet = task.erebus$packet();
        if (packet == null || !isHitOnYou(packet, mc.player.getId())) return;
        // The cooldown starts again now. The damage event arrives first and the knockback of the same hit right
        // behind it, after the queue has drained: without this, that knockback would start a new hold at once.
        m.lastDelayedAtNanos = System.nanoTime();
        m.hasDelayed = true;
        InboundGate.release(m);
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
        m.showUnansweredHit(now, true); // the trigger is the answer to that hit
        return true;
    }

    /**
     * Yours mode, as Vape describes it: your own knockback starts a hold when a valid target is in view, so you keep
     * your place and can trade hits until the delay ends. The server takes your position from your client, so while
     * the knockback waits you really are still in range, unlike the frozen opponent of Opponent's mode.
     */
    private boolean startsOwnHold(InboundPacketTask task, long now) {
        // A knockback that waited (behind Blink, or the one that ended a hold early) runs when it is replayed: holding
        // it again would chain holds with velocities still waiting behind them.
        if (InboundGate.replaying()) return false;
        Packet<?> packet = task.erebus$packet();
        if (packet == null || !isOwnKnockback(packet, mc.player.getId())) return false;
        if (!KnockbackDelayMath.cooldownElapsed(now, lastDelayedAtNanos, hasDelayed)) return false;
        if (KnockbackDelayMath.waterBlocked(waterCheck.get(), mc.player.isInLiquid())) return false;
        if (!targetInView()) return false;
        if (!KnockbackDelayMath.chancePasses(chance.get(), ThreadLocalRandom.current().nextDouble())) return false;
        // Not cut at your hurt immunity: in a trade, where you both swing at once, your attack recharges about
        // 450 ms after their knockback reaches you, and a hold that ended sooner would end before you could hit back.
        double delayMs = KnockbackDelayMath.selectDelayMs(ownGroundedTicks, airDelay.get(), groundDelay.get());
        // A hold you cannot hit back in only keeps you in the opponent's reach for longer: take the knockback now.
        if (releaseOnHit.get() && KnockbackDelayMath.msUntilCharged(mc.player.getAttackStrengthScale(0f),
                mc.player.getCurrentItemAttackStrengthDelay()) > delayMs) {
            return false;
        }
        lastDelayedAtNanos = now;
        hasDelayed = true;
        if (!(delayMs > 0)) return false;
        InboundGate.hold(this, now + KnockbackDelayMath.msToNanos(delayMs));
        if (!InboundGate.holding(this)) return false;
        delayedHits++;
        showUnansweredHit(now, false);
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
        lastCountedHit.clear();
        hasUnanswered = false;
        releaseAfterAttack = false;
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

        // An attack marked at its head that never reached its end (another mod cancelled it): its knockback has
        // already been applied, so the rest of the hold has nothing left to wait for.
        if (releaseAfterAttack) afterAttack();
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

    /** Whether the packet, or a packet inside a bundle, is another entity hurting you or your own knockback. */
    private static boolean isHitOnYou(Packet<?> packet, int yourId) {
        if (packet instanceof ClientboundBundlePacket bundle) {
            for (Packet<?> sub : bundle.subPackets()) {
                if (isHitOnYou(sub, yourId)) return true;
            }
            return false;
        }
        if (packet instanceof ClientboundDamageEventPacket damage) {
            return KnockbackDelayMath.isHitOnYou(damage.entityId(), damage.sourceCauseId(), yourId);
        }
        return packet instanceof ClientboundSetEntityMotionPacket motion && isOwnKnockback(motion, yourId);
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
