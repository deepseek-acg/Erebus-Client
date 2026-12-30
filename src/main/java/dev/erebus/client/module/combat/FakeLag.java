package dev.erebus.client.module.combat;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.PacketGate;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.fakelag.FakeLagMath;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.util.Ping;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongSupplier;

/**
 * Delays outgoing play packets to simulate lag. Based on Vape's FakeLag docs: Latency adds a constant delay, Dynamic
 * adjusts the connection for combat, Repel tunes the delay to keep an opponent away, and Transmission Offset makes
 * Repel's delay less steady.
 *
 * <p>The docs do not publish Dynamic or Repel's formulas, the offset scale or any defaults, so those are Erebus
 * choices. Dynamic asks for the full Delay while the nearest visible enemy player (or a hostile mob when no player
 * is in range) is outside reach (with a 0.25-block margin) and inside 8 blocks, unless you are moving away from it.
 * Teammates and Friends are skipped, and a player always wins over a closer mob. Repel scales the delay from 0 at 8
 * blocks up to the full Delay just outside reach, drops while you move away, and adds symmetric jitter of up to
 * Transmission Offset milliseconds around that delay. A new jitter target is picked every 300 ms. Latency is
 * constant. FakeLag never reads {@code Ping.ms()} because its own delay changes that measurement; for the hurt
 * window it uses {@code Ping.wireLowMs()}, which leaves the delay out.
 *
 * <p>Dynamic is built for the first hit. While you close in, the opponent sees you where you were Delay ago, farther
 * away. That is only an edge if your attack does not wait in the same queue: the server checks a hit from your
 * server-side position, so a queued attack reaches it exactly when the opponent also sees you in range, and the
 * delay buys nothing. So with <b>Release on attack</b>, your attack first sends the whole queue at once, and the
 * attack follows it: the server sees you step into range and hit in the same moment, about Delay before the opponent
 * sees you arrive. Inside reach the delay is kept, not drained, until that attack; spear stabs release the same way.
 * Attacks on crystals, item frames, armor stands and teammates do not release it, and neither does a hit their hurt
 * window swallows: it does nothing whenever it arrives, and releasing for it would only show them where you are and
 * leave the hit that counts without a delay to use. Such an attack stays in the queue. <b>Release when hit</b>
 * does the same as soon as the server plays your hurt animation and keeps the delay at zero through the next tick,
 * so the opponent sees your knockback at once instead of a target left standing in reach for another hit. Moving
 * away from the target, lag would leave the server with your older, closer position, so Dynamic and Repel add none
 * then, even inside reach. Dynamic's delay rises by up to 50 ms per tick (a longer gap, never a burst), so it is
 * built up before the opponent is in reach. A release sends what was queued in one burst; strict anticheats may
 * notice it.
 *
 * <p>The delay lives in the shared {@link PacketGate} alongside Blink and Block Hit's Lag. Play packets stay in one
 * ordered stream: the delay rises by at most 10 ms (50 ms for Dynamic) and falls by at most 25 ms per client tick, so
 * delivery keeps roughly 50 ms spacing instead of stalling and bursting, and an attack stays in the stream unless
 * Dynamic releases it. Keepalive, pong, cookie and resource-pack replies are delayed with the rest of the stream, so
 * the latency the server measures matches the delay; queued replies are kept when a teleport or respawn clears old
 * gameplay packets. A packet another full hold does not cover (a keepalive reply during Blink, for example) still
 * leaves on its own due time. Login, configuration, teleport acceptance and client commands pass straight through.
 * The gate releases each packet at its exact due time (the client tick is only a fallback), so one tick of spacing
 * stays one tick. When a teleport or respawn resets the gate and drops the queue, the delay restarts from zero and
 * ramps up again, so new movement is not held behind the old delay and no long gap opens.
 *
 * <p>FakeLag is hidden until the hidden terminal command <code>unlock</code> unlocks hidden modules for the current
 * session. That command prints a responsibility notice and is not listed by <code>help</code> or Tab completion.
 */
public final class FakeLag extends Module {
    private static FakeLag instance;
    /** How long one random Transmission Offset target is held before a new one is picked. */
    private static final long JITTER_HOLD_NANOS = 300_000_000L;

    private final ModeSetting mode;
    private final NumberSetting delay;
    private final NumberSetting transmissionOffset;
    private final BoolSetting releaseOnAttack;
    private final BoolSetting releaseWhenHit;

    /** Delay currently applied to packets, moved toward the target one tick at a time. */
    private volatile double currentDelayMs;
    /** Current delay in nanoseconds, read by the gate's delay source. */
    private volatile long currentDelayNanos;
    /** Random roll in [0, 1) for the current Transmission Offset target. Client thread only. */
    private double jitterRandom01 = 0.5;
    private long jitterPickedAtNanos;
    private boolean jitterPicked;
    /** Last gate reset generation this module saw, to restart from zero after the gate drops the queue. */
    private long lastResetGeneration;
    /** Your hurt animation counter last tick, to notice a new hit on you. Client thread only. */
    private int lastHurtTime;
    /** Your health plus absorption last tick, so a hit that skips the hurt animation (a partly blocked one) counts. */
    private float lastHealth;
    /** Set by a hurt animation packet since the last tick; consumed by onPreTick. Client thread only. */
    private boolean hurtPending;
    /** Set by a release so the next tick stays at zero and the released movement or knockback goes out at once. */
    private boolean justReleased;
    /** Releases since enabling, for the module list. Client thread only. */
    private int releases;

    /** The hurt windows your hits land in. Client thread only. */
    private final HitWindow hits = new HitWindow();

    private final LongSupplier nextDelay = () -> currentDelayNanos;

    public FakeLag() {
        super("FakeLag", "Delays your packets so you appear further back on your opponent's screen, giving you the "
                + "first hit.",
                Category.COMBAT);
        instance = this;
        hide();
        group("General");
        mode = add(new ModeSetting("Mode", "Latency: a constant delay. Dynamic: lags while you walk up to someone and "
                + "lets go as you attack. Repel: lags more the closer they get.",
                "Latency",
                "Latency", "Dynamic", "Repel"));
        delay = add(new NumberSetting("Delay", "How long (in milliseconds) to wait before sending a delayed packet.",
                100, 0, 1000, 10).unit(" ms"));
        transmissionOffset = add(new NumberSetting("Transmission Offset", "How much the delay of Repel drifts up and "
                + "down, in milliseconds.", 20, 0, 200, 5).unit(" ms")
                .visibleWhen(() -> mode.is("Repel")));
        releaseOnAttack = add(new BoolSetting("Release on attack", "Dynamic: send everything as you attack, so your "
                + "hit lands before your opponent sees you coming. Hits that do nothing because they were just hit "
                + "keep the delay. Turning this off gives them the same delay you have.", true)
                .visibleWhen(() -> mode.is("Dynamic")));
        releaseWhenHit = add(new BoolSetting("Release when hit", "Dynamic: send everything when you take damage, so "
                + "you don't stand still in your opponent's reach.", true)
                .visibleWhen(() -> mode.is("Dynamic")));
    }

    /**
     * Called right before your attack packet is sent. With Dynamic and Release on attack, it sends everything FakeLag
     * was delaying and drops the delay to zero, so the attack goes out straight behind your latest position instead
     * of Delay later. Broken blocks and non-combat right clicks never reach this, and attacks on crystals, item
     * frames, armor stands, teammates and Friends keep the delay. Anyone else releases it, also someone the delay is
     * never built for (an invisible player, an iron golem), unless their hurt window swallows the hit. A spear stab
     * has no target argument, so the mixin passes the entity under the crosshair; a stab at nothing keeps the delay
     * too.
     */
    public static void beforeAttack(Player player, Entity target) {
        FakeLag m = instance;
        if (m == null || !m.isEnabled() || player == null || player != m.mc.player) return;
        if (!m.mode.is("Dynamic") || !m.releaseOnAttack.get()) return;
        boolean living = target instanceof LivingEntity && target.isAlive();
        boolean offLimits = target instanceof Player p
                && (p.isCreative() || p.isSpectator() || TriggerBot.spared(p));
        if (!FakeLagMath.attackReleases(living, target instanceof ArmorStand, offLimits)) return;
        // noted first, released or not: this hit may open the window the next one lands in
        boolean swallowed = m.hits.note((LivingEntity) target, LegacyMode.charge(player), Ping.wireLowMs());
        if (!swallowed || smashes(player)) m.releaseQueue();
    }

    /** Whether this hit is a mace smash, whose damage goes past what a hurt window swallows. */
    private static boolean smashes(Player player) {
        return player.getMainHandItem().getItem() instanceof MaceItem && MaceItem.canSmashAttack(player);
    }

    /**
     * Called when the server plays your hurt animation: a hit landed on you. It counts even when hurt time never left
     * its maximum. With Dynamic and Release when hit, the queue goes out at once and the next tick stays at zero so
     * the knockback movement reaches the server undelayed. Client thread only.
     */
    public static void onHurt() {
        FakeLag m = instance;
        if (m == null || !m.isEnabled()) return;
        m.hurtPending = true;
        if (m.mode.is("Dynamic") && m.releaseWhenHit.get()) m.releaseForHit();
    }

    /** Releases the queue for a hit and keeps the delay at zero through the next tick. Client thread only. */
    private void releaseForHit() {
        releaseQueue();
        justReleased = true;
    }

    /** Sends the delayed stream at once and restarts Dynamic's delay from zero. Client thread only. */
    private void releaseQueue() {
        boolean wasDelaying = currentDelayNanos > 0;
        currentDelayMs = 0;
        currentDelayNanos = 0;
        if (PacketGate.pending() > 0) {
            PacketGate.releaseDelayed();
            justReleased = true;
        }
        if (wasDelaying) {
            releases++;
            justReleased = true;
        }
    }

    @Override
    protected void onEnable() {
        jitterPicked = false;
        hurtPending = false;
        justReleased = false;
        releases = 0;
        lastHurtTime = mc.player == null ? 0 : mc.player.hurtTime;
        lastHealth = mc.player == null ? 0 : mc.player.getHealth() + mc.player.getAbsorptionAmount();
        // Start from zero so enabling never holds new movement behind a delay left from an earlier run.
        currentDelayMs = 0;
        currentDelayNanos = 0;
        lastResetGeneration = PacketGate.resetGeneration();
        PacketGate.setDelay(this, nextDelay);
    }

    @Override
    protected void onDisable() {
        jitterPicked = false;
        hurtPending = false;
        justReleased = false;
        long generation = PacketGate.resetGeneration();
        if (generation != lastResetGeneration) {
            // The gate already dropped our delay source and queue; never register the old delay again.
            lastResetGeneration = generation;
            currentDelayMs = 0;
            currentDelayNanos = 0;
        }
        if (currentDelayMs <= 0) {
            currentDelayMs = 0;
            currentDelayNanos = 0;
            if (PacketGate.pending() == 0) PacketGate.clearDelay(this);
            return;
        }
        // Keep stepping down in tickRetiring() instead of clearing or flushing the queue.
        PacketGate.setDelay(this, nextDelay);
    }

    @Override
    public String suffix() {
        if (mode.is("Latency")) return String.format(Locale.ROOT, "Latency %.0f ms", delay.get());
        if (mode.is("Dynamic") && currentDelayMs < 1.0 && releases > 0) {
            return String.format(Locale.ROOT, "Dynamic off, %d released", releases);
        }
        return currentDelayMs >= 1.0 ? String.format(Locale.ROOT, "%s %.0f ms", mode.get(), currentDelayMs)
                : mode.get() + " off";
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null || mc.getConnection() == null) {
            jitterPicked = false;
            hurtPending = false;
            justReleased = false;
            lastHurtTime = 0;
            lastHealth = 0;
            currentDelayMs = 0;
            currentDelayNanos = 0;
            lastResetGeneration = PacketGate.resetGeneration();
            PacketGate.clearDelay(this);
            return;
        }
        long generation = PacketGate.resetGeneration();
        if (generation != lastResetGeneration) {
            // The gate dropped our delay source and queue on a teleport, respawn or large move. Ramp from zero so
            // the first new packets go out at once and the delay rises smoothly again instead of opening a gap.
            lastResetGeneration = generation;
            currentDelayMs = 0;
            currentDelayNanos = 0;
            jitterPicked = false;
            hurtPending = false;
            justReleased = false;
        }
        int hurtTime = mc.player.hurtTime;
        float health = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        // A hit a shield partly blocked skips the hurt animation on the server, but the health packet still drops.
        boolean newHit = hurtPending || hurtTime > lastHurtTime || health < lastHealth - 1e-4f;
        hurtPending = false;
        lastHurtTime = hurtTime;
        lastHealth = health;
        boolean dynamic = mode.is("Dynamic");
        if (dynamic && releaseWhenHit.get() && newHit) releaseForHit();
        if (justReleased) {
            // A release just sent the queue: keep this tick at zero so the attack or knockback movement goes out
            // undelayed, then let the delay build again from zero.
            justReleased = false;
            currentDelayMs = 0;
            currentDelayNanos = 0;
            PacketGate.setDelay(this, nextDelay);
            return;
        }
        double base = 0;
        if (mode.is("Latency")) {
            base = delay.get();
        } else if (!mc.player.isDeadOrDying() && !mc.player.isSpectator()) {
            LivingEntity target = nearestTarget();
            if (target != null) {
                Vec3 eye = mc.player.getEyePosition();
                double distance = Math.sqrt(Math.max(0, target.getBoundingBox().distanceToSqr(eye)));
                double reach = mc.player.entityInteractionRange();
                Vec3 velocity = mc.player.getDeltaMovement();
                double closing = FakeLagMath.closingSpeed(target.getX() - mc.player.getX(),
                        target.getZ() - mc.player.getZ(), velocity.x, velocity.z);
                if (dynamic) {
                    base = FakeLagMath.dynamicTargetMs(distance, reach, closing, currentDelayMs, delay.get(),
                            releaseOnAttack.get());
                } else if (mode.is("Repel")) {
                    base = FakeLagMath.repelBaseMs(distance, reach, delay.get(), closing);
                }
            }
        }
        double target = base;
        if (mode.is("Repel") && base > 0 && transmissionOffset.get() > 0) {
            long now = System.nanoTime();
            if (!jitterPicked || now - jitterPickedAtNanos >= JITTER_HOLD_NANOS) {
                jitterPickedAtNanos = now;
                jitterRandom01 = ThreadLocalRandom.current().nextDouble();
                jitterPicked = true;
            }
            target = FakeLagMath.withOffset(base, transmissionOffset.get(), jitterRandom01);
        } else {
            jitterPicked = false;
        }
        double next = dynamic
                ? FakeLagMath.slewDelayMs(currentDelayMs, target, FakeLagMath.DYNAMIC_RISE_MS_PER_TICK)
                : FakeLagMath.slewDelayMs(currentDelayMs, target);
        currentDelayMs = next;
        currentDelayNanos = FakeLagMath.msToNanos(next);
        // Re-register every tick: PacketGate reset drops delay sources on a teleport or respawn.
        PacketGate.setDelay(this, nextDelay);
    }

    /**
     * Called every client tick while FakeLag is disabled. It steps any delay still registered down to zero, so
     * turning the module off never drains the queue in a burst, then removes the delay source.
     */
    public static void tickRetiring() {
        FakeLag m = instance;
        if (m != null && !m.isEnabled()) m.stepRetiring();
    }

    private void stepRetiring() {
        long generation = PacketGate.resetGeneration();
        if (generation != lastResetGeneration) {
            // The gate already dropped the delay source and queue; nothing is left to retire.
            lastResetGeneration = generation;
            currentDelayMs = 0;
            currentDelayNanos = 0;
            PacketGate.clearDelay(this);
            return;
        }
        if (currentDelayNanos == 0) {
            if (PacketGate.pending() == 0) PacketGate.clearDelay(this);
            return;
        }
        double next = FakeLagMath.slewDelayMs(currentDelayMs, 0);
        currentDelayMs = next;
        currentDelayNanos = FakeLagMath.msToNanos(next);
        if (currentDelayNanos == 0) {
            currentDelayMs = 0;
            if (PacketGate.pending() == 0) PacketGate.clearDelay(this);
        }
    }

    /**
     * The nearest visible valid target by eye-to-box distance within combat range: an enemy player whenever one is in
     * range, and a hostile mob only when no player is. A closer mob therefore never stops the lag building for a
     * player, and a teammate or friend never shadows an enemy.
     */
    private LivingEntity nearestTarget() {
        if (mc.player == null || mc.level == null) return null;
        Vec3 eye = mc.player.getEyePosition();
        double bestPlayer = Double.MAX_VALUE;
        double bestMob = Double.MAX_VALUE;
        LivingEntity player = null;
        LivingEntity mob = null;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity le) || !validTarget(le)) continue;
            double distance = Math.sqrt(Math.max(0, le.getBoundingBox().distanceToSqr(eye)));
            if (distance > FakeLagMath.COMBAT_RANGE) continue;
            boolean isPlayer = le instanceof Player;
            if (distance >= (isPlayer ? bestPlayer : bestMob)) continue;
            if (!Targets.visible(le)) continue;
            if (isPlayer) {
                bestPlayer = distance;
                player = le;
            } else {
                bestMob = distance;
                mob = le;
            }
        }
        return player != null ? player : mob;
    }

    private boolean validTarget(LivingEntity le) {
        if (mc.player == null || mc.level == null || le == mc.player || !le.isAlive() || le.isDeadOrDying()
                || le.isRemoved() || le.isSpectator() || le.level() != mc.level) {
            return false;
        }
        if (le instanceof Player p) {
            if (p.isCreative() || p.isSpectator() || TriggerBot.spared(p)) return false;
        } else if (!(le instanceof Enemy)) {
            return false;
        }
        return !le.isInvisibleTo(mc.player);
    }
}
