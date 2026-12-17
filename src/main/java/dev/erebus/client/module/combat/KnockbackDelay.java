package dev.erebus.client.module.combat;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InboundGate;
import dev.erebus.client.input.InboundPacketTask;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.WorldRender;
import dev.erebus.client.module.combat.knockbackdelay.KnockbackDelayMath;
import dev.erebus.client.module.combat.knockbackdelay.KnockbackDelaySettings;
import dev.erebus.client.render.Visuals;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ColorSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.util.Ping;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.VecDeltaCodec;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Vape's KnockbackDelay: holds everything the server sends for a few seconds after your hit lands, so the opponent
 * stays frozen on your screen where you hit them and you can crit them out while the server takes those hits on where
 * they really are.
 *
 * <p><b>Why the hits land.</b> The server checks an attack against the attacker's weapon range plus its hitbox margin
 * plus 3 blocks ({@code ServerGamePacketListenerImpl.handleInteract}, {@code AttackRange.isInRange}), so a hit on the
 * frozen copy counts while the real, knocked-back opponent is still within about 6 blocks of you. The hold freezes
 * the latency probes too, so an anticheat that matches entity positions to them (Grim) judges your reach by the
 * frozen positions you see. In 6-second crit fights on a Paper + Grim 2.3.75 test server, every crit made during the
 * default 3-second holds landed and Grim flagged nothing; a hit lands only once the target's 10-tick hurt immunity is
 * over, as always.
 *
 * <p><b>Knockback</b> picks what starts a hold. <b>Opponent's</b> (the default): the server's damage event for your
 * hit on the target you just attacked ({@code ClientboundDamageEventPacket} naming you as the attacker), if the target
 * is still near your crosshair. It goes to everyone tracking the target on every hit that lands (not on a shield
 * block, and not on a hit inside the immunity that deals no extra damage), ahead of the target's knockback movement,
 * which then waits behind it. The damage event must arrive within 1000 ms of your attack. <b>Yours</b>: your own
 * non-zero velocity ({@code ClientboundSetEntityMotionPacket} for your id, alone or in a bundle) while a visible valid
 * target is in view; you keep your place, and with <b>Release on hit</b> (on by default) a hold starts only if your
 * attack is charged before it must end, and it ends at your next hit: the knockback is replayed at the head of the
 * attack, so vanilla's sprint-hit slowdown (horizontal speed times 0.6) applies to it, and the rest of the queue once
 * the attack has gone out.
 *
 * <p>Either way the trigger and every packet behind it wait in {@link InboundGate} and are replayed in arrival order
 * when the hold ends, so it looks like a lag spike. A hold lasts Air Delay or Ground Delay (up to 10 seconds), picked
 * by whether the one taking the knockback had been on the ground for 3 ticks, and ends on the next client tick or
 * incoming packet after that, so up to about one tick late. A task that waited in a hold never starts another when it
 * is replayed, so the world always catches up between holds; a new hold starts on the next live trigger. Holds also
 * need the Chance roll and 475 ms since the last one started; Water Check stops them in liquids.
 *
 * <p><b>The release rules.</b> The opponent's hits still land on the server during a hold; only your view of them
 * waits. So the hold goes on through them, which is what keeps the opponent frozen, but reads what is queued:
 * <ul>
 * <li><b>Release below health</b> (8 hp by default): the server's health for you ({@code ClientboundSetHealthPacket})
 * at or below it ends the hold, and no hold starts there. Without it you could die without seeing it.</li>
 * <li><b>Knockback limit</b> (5 by default): that many non-zero velocity packets for you queued ends the hold; on the
 * test server each hit on you sent two. Some anticheats flag a client that leaves several unconfirmed ("is queueing up
 * velocity packets (pending:6)").</li>
 * <li><b>Release out of range</b> (on by default): the target's real position, followed through its queued movement
 * updates from the last position the server sent, too far for the server to take your hits ends the hold, checked
 * each tick from your eyes to its box, 0.5 blocks short of the server's limit because the updates trail it.</li>
 * <li>The target dying (entity event 3) or being removed ends the hold.</li>
 * </ul>
 * <b>Show real position</b> draws that followed position during a hold, so you can see how close the real opponent
 * is to reaching you.
 *
 * <p><b>Hit effects</b> (on by default): the server's answer to your hit (attack and hurt sounds, the hurt flash)
 * waits in the queue during a hold, so a hit would show only the crit particles the client draws itself. With it on,
 * a hit during a hold is shown at once: when it probably counts (500 ms since your last counted hit on that target,
 * estimated from your own attack times) the hurt flash and sound and your crit, strong or weak attack sound,
 * otherwise the no-damage sound. A hit made just before a hold whose answer is in the queue is shown when it starts.
 *
 * <p>The Vape docs do not define the target geometry, the cooldown, the attack window, the grounded tick count or the
 * slider bounds. The 90-degree field of view, 5-block range and 475 ms cooldown follow Vape's reference behavior; the
 * rest are Erebus choices.
 *
 * <p>KnockbackDelay is hidden until the hidden terminal command <code>unlock</code>, given the owner's passphrase,
 * unlocks hidden modules for the current session.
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
    private final NumberSetting releaseBelowHealth;
    private final NumberSetting knockbackLimit;
    private final BoolSetting releaseOutOfRange;
    private final BoolSetting showReal;
    private final ColorSetting realColor;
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
    /**
     * The target of the running hold (the one you hit in Opponent's mode, the one in view in Yours) and its real
     * position, followed through the movement updates queued behind the hold, which the game has not applied yet.
     */
    private int holdTargetId;
    private boolean hasHoldTarget;
    private VecDeltaCodec holdTargetPosition;
    /** Knockbacks on you queued in the running hold, the one that started a Yours hold included. */
    private int queuedKnockbacks;

    public KnockbackDelay() {
        super("KnockbackDelay", "Freezes the opponent on your screen after your hit lands, so you can crit them "
                + "out while the server takes your hits on where they really are, up to 3 blocks past your reach "
                + "(Vape's KnockbackDelay). Opponent's: starts when your hit lands. Yours: starts when you are hit. "
                + "Everything the server sends waits and is replayed in order when the hold ends, like a lag spike.",
                Category.COMBAT);
        instance = this;
        hide();
        group("General");
        knockback = add(new ModeSetting("Knockback", "What starts a hold. Opponent's: the server confirming your hit "
                + "on the target, so the knockback you dealt waits and the opponent stays frozen where you hit them. "
                + "Yours: your own knockback arriving while a target is in view, so you keep your place.",
                "Opponent's", "Opponent's", "Yours"));
        chance = add(new NumberSetting("Chance", "Percentage chance that the knockback of a hit is delayed.",
                100, 0, 100, 1).unit(" %"));
        airDelay = add(new NumberSetting("Air Delay", "How long a hold lasts when the one taking the knockback (the "
                + "target, or you in Yours mode) had not been on the ground for 3 ticks. Everything you see waits "
                + "that long unless a release below ends it sooner.",
                KnockbackDelaySettings.DEFAULT_DELAY_MS, 0, KnockbackDelayMath.MAX_DELAY_MS, 50).unit(" ms"));
        groundDelay = add(new NumberSetting("Ground Delay", "How long a hold lasts when the one taking the knockback "
                + "(the target, or you in Yours mode) had been on the ground for at least 3 ticks. Everything you see "
                + "waits that long unless a release below ends it sooner.",
                KnockbackDelaySettings.DEFAULT_DELAY_MS, 0, KnockbackDelayMath.MAX_DELAY_MS, 50).unit(" ms"));
        hitEffects = add(new BoolSetting("Hit effects", "Show your hits during a hold at once: the target's hurt flash "
                + "and sound and your attack sound (crit, strong or weak) when the hit probably counts, the no-damage "
                + "sound when it falls inside the target's half-second hurt immunity. The server's own effects wait "
                + "in the queue and play again when the hold ends. A hit that ends the hold shows the usual way.",
                true));
        waterCheck = add(new BoolSetting("Water Check", "Do not delay knockback while you or the target are in water "
                + "or another liquid. An active hold ends when you enter one.", true));
        group("Release");
        releaseOnHit = add(new BoolSetting("Release on hit", "Hold only if your attack is charged in time to hit "
                + "back, and end the hold at your next hit: your knockback lands in the same tick just before it, so a "
                + "charged sprint hit's slowdown takes 40% off it, and it carries you away right after hitting, while "
                + "your attack recharges, instead of while you could still hit back. Off: the hold lasts the full "
                + "delay.", true)
                .visibleWhen(() -> knockback.is("Yours")));
        releaseBelowHealth = add(new NumberSetting("Release below health", "End the hold once the server says your "
                + "health is at or below this. The opponent's hits still land on the server during a hold, but your "
                + "health bar waits with everything else, so without this you could die without seeing it. No hold "
                + "starts at or below it. 0: off.", 8, 0, 20, 0.5).unit(" hp"));
        knockbackLimit = add(new NumberSetting("Knockback limit", "End the hold once this many knockback packets "
                + "for you are waiting in it; a hit on you usually sends two. Some anticheats flag a client that "
                + "leaves several unconfirmed at once (\"is queueing up velocity packets (pending:6)\"), so the "
                + "default stops at 5.", 5, 1, 12, 1));
        releaseOutOfRange = add(new BoolSetting("Release out of range", "End the hold once the target's real "
                + "position, read from the movement updates waiting in the hold, is too far for the server to take "
                + "your hits (your reach plus about 2.5 blocks), so you see where they went instead of hitting a "
                + "frozen copy for nothing.", true));
        group("Display");
        showReal = add(new BoolSetting("Show real position", "During a hold, draw a box where the target really "
                + "is, from the movement updates waiting in the hold. The frozen copy is where your hits aim; the box "
                + "shows how close the real opponent is to reaching you.", true));
        realColor = add(new ColorSetting("Real position color", "Color of the real-position box.", 0xFF00E5FF)
                .visibleWhen(showReal::get));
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
     * Asked by {@link InboundGate} about a task queued into a hold of this module that was already running. The hold
     * goes on through the opponent's hits on you, as the whole point is to keep them frozen while you hit them, but
     * it ends now and the queue replays, this task included, when the task says your health reached Release below
     * health, that the queue now holds Knockback limit knockbacks on you, or that the target died or is gone. Movement
     * updates for the target move its real position, which {@link #onPreTick} checks against your reach.
     */
    public static void queuedDuringHold(InboundPacketTask task) {
        KnockbackDelay m = instance;
        if (m == null || mc.player == null || task == null || !InboundGate.holding(m)) return;
        Packet<?> packet = task.erebus$packet();
        if (packet != null && m.endsHold(packet, mc.player.getId())) {
            InboundGate.release(m);
        }
    }

    /** Reads one queued packet (each packet of a bundle in turn); returns whether it ends the running hold. */
    private boolean endsHold(Packet<?> packet, int yourId) {
        if (packet instanceof ClientboundBundlePacket bundle) {
            boolean ends = false;
            for (Packet<?> sub : bundle.subPackets()) ends |= endsHold(sub, yourId);
            return ends;
        }
        if (packet instanceof ClientboundSetHealthPacket health) {
            return KnockbackDelayMath.atHealthFloor(health.getHealth(), releaseBelowHealth.get());
        }
        if (packet instanceof ClientboundSetEntityMotionPacket motion && isOwnKnockback(motion, yourId)) {
            queuedKnockbacks++;
            return KnockbackDelayMath.atKnockbackLimit(queuedKnockbacks, knockbackLimit.get());
        }
        if (!hasHoldTarget) return false;
        if (packet instanceof ClientboundRemoveEntitiesPacket removed) {
            return removed.getEntityIds().contains(holdTargetId);
        }
        if (packet instanceof ClientboundEntityEventPacket event) {
            // Event 3 is a living entity's death: the frozen copy is no longer worth hitting.
            return event.getEventId() == 3 && event.getEntity(mc.level) instanceof LivingEntity le
                    && le.getId() == holdTargetId;
        }
        followTarget(packet);
        return false;
    }

    /** Moves the target's real position by a queued movement update, as the game will when it is replayed. */
    private void followTarget(Packet<?> packet) {
        if (holdTargetPosition == null) return;
        if (packet instanceof ClientboundMoveEntityPacket move) {
            if (!move.hasPosition() || mc.level == null) return;
            Entity e = move.getEntity(mc.level);
            if (e == null || e.getId() != holdTargetId) return;
            holdTargetPosition.setBase(holdTargetPosition.decode(move.getXa(), move.getYa(), move.getZa()));
        } else if (packet instanceof ClientboundEntityPositionSyncPacket sync) {
            if (sync.id() == holdTargetId) holdTargetPosition.setBase(sync.values().position());
        } else if (packet instanceof ClientboundTeleportEntityPacket teleport) {
            if (teleport.id() != holdTargetId) return;
            Vec3 base = holdTargetPosition.getBase();
            Vec3 to = teleport.change().position();
            var rel = teleport.relatives();
            holdTargetPosition.setBase(new Vec3(rel.contains(Relative.X) ? base.x + to.x : to.x,
                    rel.contains(Relative.Y) ? base.y + to.y : to.y, rel.contains(Relative.Z) ? base.z + to.z : to.z));
        }
    }

    /** Starts following {@code target}'s real position from the last position the server sent for it. */
    private void startFollowing(LivingEntity target) {
        holdTargetId = target.getId();
        hasHoldTarget = true;
        Vec3 base = target.getPositionCodec().getBase();
        // An entity that has had no position update yet has a zero base; it is where it is drawn.
        if (base == null || base.lengthSqr() < 1e-12) base = target.position();
        holdTargetPosition = new VecDeltaCodec();
        holdTargetPosition.setBase(base);
    }

    @Override
    public void onRenderWorld(WorldRender ctx) {
        AABB box = realTargetBox();
        if (box == null || !showReal.get()) return;
        int color = realColor.get();
        Gizmos.cuboid(box, GizmoStyle.strokeAndFill(color, 2f, Visuals.alpha(color, 0x30))).setAlwaysOnTop();
    }

    /** The target's hitbox at its real position followed through the queue, or null when no hold follows one. */
    private AABB realTargetBox() {
        if (!hasHoldTarget || holdTargetPosition == null || mc.level == null || !InboundGate.holding(this)) {
            return null;
        }
        if (!(mc.level.getEntity(holdTargetId) instanceof LivingEntity target)) return null;
        return target.getBoundingBox().move(holdTargetPosition.getBase().subtract(target.position()));
    }

    /**
     * Whether the target's real position is too far for the server to take your hits: from your eyes, where your
     * client says you are, to its box at the position followed through the queue.
     */
    private boolean targetOutOfServerReach() {
        AABB box = realTargetBox();
        if (box == null) return false;
        double distance = Math.sqrt(box.distanceToSqr(mc.player.getEyePosition()));
        AttackRange range = mc.player.entityAttackRange();
        return KnockbackDelayMath.outOfServerReach(distance, range.effectiveMaxRange(mc.player), range.hitboxMargin());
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
        // A task that waited in a hold runs when it is replayed: a hold it started would keep the rest of that queue
        // waiting, so the world would never catch up between holds.
        if (InboundGate.replaying()) return false;
        if (KnockbackDelayMath.atHealthFloor(mc.player.getHealth(), m.releaseBelowHealth.get())) return false;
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
        double delayMs = KnockbackDelayMath.selectDelayMs(m.groundedTicks.get(target.getId()), m.airDelay.get(),
                m.groundDelay.get());
        if (!(delayMs > 0)) return false;
        InboundGate.hold(m, now + KnockbackDelayMath.msToNanos(delayMs));
        if (!InboundGate.holding(m)) return false;
        m.startFollowing(target);
        m.queuedKnockbacks = 0;
        m.delayedHits++;
        m.showUnansweredHit(now, true); // the trigger is the answer to that hit
        return true;
    }

    /**
     * Yours mode: your own knockback starts a hold when a valid target is in view, so you keep your place, and the
     * opponent freezes on your screen as in Opponent's mode. The server takes your position from your client, so while
     * the knockback waits you really are where you stand. The target followed for the release rules is the one in
     * view.
     */
    private boolean startsOwnHold(InboundPacketTask task, long now) {
        Packet<?> packet = task.erebus$packet();
        if (packet == null || !isOwnKnockback(packet, mc.player.getId())) return false;
        if (!KnockbackDelayMath.cooldownElapsed(now, lastDelayedAtNanos, hasDelayed)) return false;
        if (KnockbackDelayMath.waterBlocked(waterCheck.get(), mc.player.isInLiquid())) return false;
        LivingEntity target = targetInView();
        if (target == null) return false;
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
        startFollowing(target);
        queuedKnockbacks = 1; // the knockback that started it waits at the front of the queue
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
        forgetHoldTarget();
    }

    private void forgetHoldTarget() {
        hasHoldTarget = false;
        holdTargetPosition = null;
        queuedKnockbacks = 0;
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
        if (!InboundGate.holding(this)) {
            forgetHoldTarget();
            return;
        }
        if (waterCheck.get() && mc.player.isInLiquid()) {
            InboundGate.release(this);
        } else if (releaseOutOfRange.get() && targetOutOfServerReach()) {
            InboundGate.release(this);
        }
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

    /**
     * A visible valid target under the crosshair, or else the one nearest the crosshair inside the 90-degree field of
     * view and 5 blocks; null when there is none.
     */
    private static LivingEntity targetInView() {
        HitResult hit = Crosshair.current();
        if (hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof LivingEntity le
                && validTarget(le) && nearCrosshair(le)) {
            return le;
        }
        LivingEntity best = null;
        double bestAngle = Double.MAX_VALUE;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof LivingEntity le && validTarget(le) && nearCrosshair(le) && Targets.visible(le)) {
                double angle = Targets.angleTo(le);
                if (angle < bestAngle) {
                    bestAngle = angle;
                    best = le;
                }
            }
        }
        return best;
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
