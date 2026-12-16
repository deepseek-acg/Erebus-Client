package dev.erebus.client.module.combat;

import dev.erebus.client.input.PacketGate;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.fakelag.FakeLagMath;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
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
 * choices: Dynamic asks for the full Delay while a visible player or hostile mob is outside reach (with a 0.25-block
 * margin) and inside 8 blocks; Repel scales the delay from 0 at 8 blocks up to the full Delay just outside reach and
 * adds symmetric jitter of up to Transmission Offset milliseconds around that delay. A new jitter target is picked
 * every 300 ms. Latency is constant. FakeLag never reads {@code Ping.ms()} because its own delay changes that
 * measurement.
 *
 * <p>The delay lives in the shared {@link PacketGate} alongside Blink and Block Hit's Lag. Play packets stay in one
 * ordered stream: the delay rises by at most 10 ms and falls by at most 25 ms per client tick, so delivery keeps
 * roughly 50 ms spacing instead of stalling and bursting, and an attack stays in the stream. Keepalive, pong, cookie
 * and resource-pack replies are delayed with the rest of the stream, so the latency the server measures matches the
 * delay; queued replies are kept when a teleport or respawn clears old gameplay packets. Login, configuration,
 * teleport acceptance and client commands pass straight through. The gate releases each packet at its exact due time
 * (the client tick is only a fallback), so one tick of spacing stays one tick. When a teleport or respawn resets the
 * gate and drops the queue, the delay restarts from zero and ramps up again, so new movement is not held behind the
 * old delay and no long gap opens.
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

    private final LongSupplier nextDelay = () -> currentDelayNanos;

    public FakeLag() {
        super("FakeLag", "Simulates lag by adding a smooth delay to outgoing play packets and latency replies. "
                + "Latency adds a constant delay; Dynamic delays while a target is in combat outside reach; Repel "
                + "scales the delay to keep an opponent away and adds slowly drifting Transmission Offset jitter.",
                Category.COMBAT);
        instance = this;
        hide();
        group("General");
        mode = add(new ModeSetting("Mode", "How packets are delayed. Latency: a constant delay. Dynamic: the full "
                + "delay while a target is in combat outside your reach. Repel: delay grows as a target gets closer "
                + "outside your reach, with slowly drifting Transmission Offset jitter.", "Latency",
                "Latency", "Dynamic", "Repel"));
        delay = add(new NumberSetting("Delay", "How long (in milliseconds) to wait before sending a delayed packet.",
                100, 0, 1000, 10).unit(" ms"));
        transmissionOffset = add(new NumberSetting("Transmission Offset", "Jitter range around Repel's delay, in "
                + "milliseconds. A new random target is picked every 300 ms and the delay drifts toward it slowly, "
                + "so timing varies without bursts. The Vape docs list this under Repel and give no unit; "
                + "milliseconds is an Erebus choice.", 20, 0, 200, 5).unit(" ms")
                .visibleWhen(() -> mode.is("Repel")));
    }

    @Override
    protected void onEnable() {
        jitterPicked = false;
        // Start from zero so enabling never holds new movement behind a delay left from an earlier run.
        currentDelayMs = 0;
        currentDelayNanos = 0;
        lastResetGeneration = PacketGate.resetGeneration();
        PacketGate.setDelay(this, nextDelay);
    }

    @Override
    protected void onDisable() {
        jitterPicked = false;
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
        return currentDelayMs >= 1.0 ? String.format(Locale.ROOT, "%s %.0f ms", mode.get(), currentDelayMs)
                : mode.get() + " off";
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null || mc.getConnection() == null) {
            jitterPicked = false;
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
        }
        double base = 0;
        if (mode.is("Latency")) {
            base = delay.get();
        } else {
            double distance = nearestTargetDistance();
            if (distance >= 0) {
                double reach = mc.player.entityInteractionRange();
                if (mode.is("Dynamic")) {
                    if (FakeLagMath.dynamicActive(distance, reach)) base = delay.get();
                } else if (mode.is("Repel")) {
                    base = FakeLagMath.repelBaseMs(distance, reach, delay.get());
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
        double next = FakeLagMath.slewDelayMs(currentDelayMs, target);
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

    /** Eye-to-box distance of the nearest visible valid target in combat range, or -1 when there is none. */
    private double nearestTargetDistance() {
        if (mc.player == null || mc.level == null) return -1;
        Vec3 eye = mc.player.getEyePosition();
        double best = Double.MAX_VALUE;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity le) || !validTarget(le)) continue;
            double distance = Math.sqrt(Math.max(0, le.getBoundingBox().distanceToSqr(eye)));
            if (distance > FakeLagMath.COMBAT_RANGE || distance >= best) continue;
            if (!Targets.visible(le)) continue;
            best = distance;
        }
        return best == Double.MAX_VALUE ? -1 : best;
    }

    private boolean validTarget(LivingEntity le) {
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
