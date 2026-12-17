package dev.erebus.client.module.combat;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.module.combat.legacy.LegacyCombat;
import dev.erebus.client.module.combat.legacy.LegacyHitMemory;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.util.Ping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;

/**
 * Trigger Bot's click decisions, shared with Silent Aura's Trigger mode: which shot the next click is (a hit, an early
 * swing or a miss), when it is due, and whether it may go out on this tick. Both modules use the same code and the same
 * settings ({@link Knobs}); each picks its own target and only asks this whether to click at it.
 *
 * <p>Every click is rolled as one of three shots. On the modern side a <b>hit</b> waits until the weapon is above 90%
 * charge, the game's own sprint-knockback and crit gate. An <b>early</b> shot goes out on its reaction, usually before
 * the charge is full, or at them past your reach. A <b>miss</b> is a swing sent while the crosshair is beside them,
 * inside the Miss cone, with nothing else under it; if the aim stays on them for the Miss wait, the miss is given up
 * rather than landing as a hit. The reaction to a new target, and every click after, is a fresh random time; someone
 * who comes back within {@link #REACQUIRE_TICKS} keeps the click already rolled for them.
 *
 * <p>On the legacy (1.8) side a normal hit into a hurt window you opened is held until the window has no more ticks
 * left than your round trip. With Wait for crit on, a hit or an early swing is held in the air until you are falling
 * and charged, so it lands as a crit, for at most Crit wait, and not while a player is hitting you (Hit back first).
 */
final class TriggerShots {
    private static final Minecraft mc = Minecraft.getInstance();

    /** What the next click is meant to be; rolled before it is due, so every click has the same chances. */
    enum Shot { HIT, EARLY, MISS }

    /**
     * The game's own sprint-knockback and crit gate: a click goes out once the charge is above it (Player.attack tests
     * f > 0.9).
     */
    static final float CHARGED = 0.9f;
    /** Ticks off them that still count as the same engagement: no new reaction when they are picked again. */
    static final int REACQUIRE_TICKS = 8;

    /** Trigger Bot's click settings, made once for each module that clicks this way. */
    static final class Knobs {
        final NumberSetting missChance;
        final NumberSetting earlyChance;
        final NumberSetting missCone;
        final BoolSetting waitForCrit;
        final NumberSetting critWait;
        final BoolSetting hitBackFirst;
        final RangeSetting reaction;
        final NumberSetting missWait;
        final NumberSetting clickGap;

        /** The settings, shown only while {@code shown} says so. */
        Knobs(BooleanSupplier shown) {
            missChance = new NumberSetting("Miss chance", "Chance to roll a click as a miss, swinging beside the "
                    + "target. A miss is skipped if your aim stays on them.", 0, 0, 100, 1).unit("%")
                    .visibleWhen(shown);
            earlyChance = new NumberSetting("Early chance", "Chance to swing early, usually before the weapon is fully "
                    + "charged.", 0, 0, 100, 1).unit("%").visibleWhen(shown);
            missCone = new NumberSetting("Miss cone", "How far off the target's hitbox counts as a miss, in degrees.",
                    8, 2, 40, 1).unit("°").visibleWhen(shown);
            waitForCrit = new BoolSetting("Wait for crit", "Hold a click in the air until you are falling and charged, "
                    + "so it lands as a critical hit.", true).visibleWhen(shown);
            critWait = new NumberSetting("Crit wait", "Maximum time to hold a click for a crit.", 8, 2, 40, 1)
                    .unit(" ticks").visibleWhen(() -> shown.getAsBoolean() && waitForCrit.get());
            hitBackFirst = new BoolSetting("Hit back first", "Never wait for a crit while another player is hitting "
                    + "you.", true).visibleWhen(() -> shown.getAsBoolean() && waitForCrit.get());
            reaction = new RangeSetting("Reaction", "Delay after picking a target or after a click before the next "
                    + "click attempt.", 0, 50, 0, 500, 1).unit(" ms").visibleWhen(shown);
            missWait = new NumberSetting("Miss wait", "How long a miss waits for your aim to leave the target before "
                    + "it is cancelled.", 250, 0, 500, 5).unit(" ms").visibleWhen(shown);
            clickGap = new NumberSetting("Click gap", "Minimum ticks between clicks.", 2, 0, 20, 1).unit(" ticks")
                    .visibleWhen(shown);
        }
    }

    private final Knobs knobs;
    /** The farthest a click can land from your eyes, for the crit hold's reach check. */
    private final java.util.function.DoubleSupplier reach;

    private LivingEntity target;
    /** The last target and the tick it was lost, so a moment off them doesn't re-roll the reaction. */
    private LivingEntity lostTarget;
    private int lostTick;
    private Shot shot = Shot.HIT;
    /** When the rolled click is due, and when a miss that never got its moment is given up. */
    private long dueAt;
    private long rerollAt;
    /** Ticks left before another click: the Click gap. */
    private int gapTicks;
    /** Ticks spent holding a click for a crit this airtime; the hold gives up after Crit wait. */
    private int critWaitTicks;
    /** Crit wait with the sub-tick jitter, rolled again each time the hold starts over. */
    private int critWaitLimit = -1, critWaitBase;

    /** {@code reach} is the farthest a click of this module can land, read when the crit hold checks it. */
    TriggerShots(Knobs knobs, java.util.function.DoubleSupplier reach) {
        this.knobs = knobs;
        this.reach = reach;
    }

    /** Starts over: no target, no rolled click, no gap and no hold. */
    void forget() {
        target = null;
        lostTarget = null;
        shot = Shot.HIT;
        dueAt = 0;
        rerollAt = 0;
        gapTicks = 0;
        resetCritWait();
    }

    /** The opponent the clicks are rolled for, or null. */
    LivingEntity target() {
        return target;
    }

    /**
     * The start of every tick: landing starts the crit hold over, and the click gap counts down. True while the gap is
     * still running, when no click may go out.
     */
    boolean cooling() {
        if (mc.player.onGround()) resetCritWait(); // only landing starts a new hold over
        if (gapTicks <= 0) return false;
        gapTicks--;
        return gapTicks > 0;
    }

    /** The target is gone (nobody to click at): remembered for a moment, so coming back to them is the same fight. */
    void lose() {
        if (target != null) {
            lostTarget = target;
            lostTick = mc.player.tickCount;
        }
        target = null;
    }

    /** The module can't click at all right now: the target is dropped without being remembered. */
    void drop() {
        target = null;
    }

    /**
     * Clicks are for {@code aim} from now on. A new opponent gets a fresh reaction and a fresh shot, or none at all
     * when {@code entered} (someone walking into range under the crosshair is answered at once); one picked again
     * within {@link #REACQUIRE_TICKS} keeps the click already rolled for them, since a fresh reaction after every
     * flicker delayed every hit after it.
     */
    void engage(LivingEntity aim, boolean entered, long now) {
        if (aim == target) return;
        boolean back = aim == lostTarget && mc.player.tickCount - lostTick <= REACQUIRE_TICKS;
        target = aim;
        if (back) return;
        resetCritWait(); // and a fresh crit hold: the last one was for the opponent before them
        if (entered) enter(now);
        else roll(now);
    }

    /**
     * Counts a tick of the crit hold. It only grows while the crosshair is on them, or goes through them just past
     * reach ({@code onThem}): a freed early swing waits for the crit too, so the hold has to expire the same way.
     */
    void countHold(boolean onThem) {
        if (onThem && holdingCrit()) critWaitTicks++;
    }

    /** Whether the rolled click's reaction is over. */
    boolean due(long now) {
        return now >= dueAt;
    }

    /**
     * Whether the rolled shot can go out on this tick at {@code aim}. {@code look} is the game's own crosshair raycast
     * this tick and {@code aimOff} the degrees from the crosshair to their hitbox (0 while it goes through them).
     */
    boolean fire(LivingEntity aim, HitResult look, double aimOff) {
        boolean onAim = look instanceof EntityHitResult e && e.getEntity() == aim;
        boolean freeSwing = look != null && look.getType() == HitResult.Type.MISS;
        return switch (shot) {
            // a full hit: on them, charged (so the game counts the crit), not held for it, and on the 1.8 side not
            // wasted in a hurt window that will still be running when the click arrives
            case HIT -> onAim && charge() > CHARGED && !holdingCrit() && !legacyWindowHeld(aim)
                    && !ShieldBreaker.busyWith(aim) && HitSelect.allows(aim, false);
            // early: on them, held while Wait for crit holds the click or the swing still has to charge, or at them
            // past your reach. Both halves honour the holds: neither may spend a click Wait for crit or Hit Select is
            // holding.
            case EARLY -> (onAim && !holdingCrit()
                    && (mc.player.onGround() || !knobs.waitForCrit.get() || charge() > CHARGED
                            || !critPossible() || critWaitTicks >= critWaitLimit() || comboed())
                    && !ShieldBreaker.busyWith(aim) // the shield would eat it: the axe hit comes first
                    && !legacyWindowHeld(aim) // a weak 1.8 swing into your own window does nothing
                    && HitSelect.allows(aim, false)) // Hit Select holds it: wait rather than spend the click
                    || (freeSwing && aimOff <= 0 && !holdingCrit() && HitSelect.allows(aim, false));
            // a miss: a swing beside their body, with nothing else under the crosshair for it to land on
            case MISS -> freeSwing && aimOff <= knobs.missCone.get();
        };
    }

    /**
     * After a tick the shot did not go out on: a miss whose aim stayed on them for the whole Miss wait never got the
     * moment it was rolled for, so the click is given up rather than landed, and the next one rolled.
     */
    void notFired(long now) {
        if (shot == Shot.MISS && now >= rerollAt) roll(now);
    }

    /** A click went out: the Click gap starts, and the next click is rolled. */
    void clicked(long now) {
        gapTicks = Jitter.ticks(knobs.clickGap.intValue());
        roll(now);
    }

    /** Starts the crit hold over, with a fresh roll of Crit wait's sub-tick jitter. */
    private void resetCritWait() {
        // on the ground this is asked every tick: one roll per hold, not one per tick
        if (critWaitTicks == 0 && critWaitLimit >= 0 && critWaitBase == knobs.critWait.intValue()) return;
        critWaitTicks = 0;
        critWaitBase = knobs.critWait.intValue();
        critWaitLimit = Jitter.ticks(critWaitBase);
    }

    /** Crit wait as rolled for this hold (the setting itself before the first roll). */
    private int critWaitLimit() {
        return critWaitLimit < 0 ? knobs.critWait.intValue() : critWaitLimit;
    }

    /** Rolls the next click's kind and its reaction time. */
    private void roll(long now) {
        double miss = Math.max(0, knobs.missChance.get()), early = Math.max(0, knobs.earlyChance.get());
        double x = ThreadLocalRandom.current().nextDouble() * 100;
        shot = x < miss ? Shot.MISS : x < miss + early ? Shot.EARLY : Shot.HIT;
        double lo = knobs.reaction.low(), hi = knobs.reaction.high();
        double ms = lo + ThreadLocalRandom.current().nextDouble() * (hi - lo);
        dueAt = now + (long) (Jitter.ms(ms) * 1_000_000L);
        rerollAt = dueAt + (long) (Jitter.ms(Math.max(0, knobs.missWait.get())) * 1_000_000L);
    }

    /**
     * The attempt for someone coming into range under the crosshair: due at once, with no reaction time. It is a hit,
     * like every attempt with the crosshair on them, so it still waits for the weapon to charge.
     */
    private void enter(long now) {
        shot = Shot.HIT;
        dueAt = now;
    }

    private static float charge() {
        return LegacyMode.charge(mc.player); // full on the legacy side, where the server has no attack cooldown
    }

    /**
     * Whether a normal hit is held for the target's own 1.8 hurt window; a stronger crit goes out. A window that has
     * not reached you yet counts too: a second click before the answer lands does nothing. Also arms the click for the
     * window's first legal tick, so the window and not the reaction time sets it.
     */
    private boolean legacyWindowHeld(LivingEntity aim) {
        if (!LegacyMode.active()) return false;
        int ping = LegacyCombat.pingTicks(Ping.lowMs());
        LegacyHitMemory.Last own = LegacyHitMemory.ownWindow(aim);
        boolean held = own != null
                ? LegacyCombat.holdsNormalHit(true, aim.hurtTime, ping, critNow(), true, own.crit())
                // fire or someone else: a full hit can land. But the answer to your own hit may still be on its way,
                // and a click now would land inside the window it opened
                : !critNow() && LegacyHitMemory.windowOnTheWay(aim);
        if (!held) return false;
        dueAt = 0;
        return true;
    }

    /**
     * Whether a click that could land is being held for a crit still to come: a hit or an early swing in the air, with
     * the game still able to count one. It waits for the falling part of the jump and, in {@code fire}, for the charge.
     */
    boolean holdingCrit() {
        if (AutoPCrit.waiting()) return true; // Auto P Crit has this fall's click: don't spend the charge on the way up
        return knobs.waitForCrit.get() && shot != Shot.MISS && !mc.player.onGround() && !comboed()
                && critWaitTicks < critWaitLimit() && critPossible() && !critNow() && stillInReachAtFall();
    }

    /** Whether a held click is also waiting for the weapon to charge, so it lands as a crit rather than a weak hit. */
    boolean waitingForCharge() {
        return knobs.waitForCrit.get() && shot != Shot.MISS && !mc.player.onGround() && critPossible() && !comboed()
                && charge() <= CHARGED && !holdingCrit();
    }

    /**
     * Whether the target will still be in reach when the crit comes: the ticks left until you're falling, with them
     * moving as they are relative to you. Holding a hit for a crit while they back out of reach loses the hit
     * altogether, which is worse than a hit without the crit.
     */
    private boolean stillInReachAtFall() {
        LivingEntity t = target;
        if (t == null) return true;
        double vy = mc.player.getDeltaMovement().y;
        int ticks = vy > 0 ? (int) Math.ceil(vy / 0.08) + 1 : 1; // gravity 0.08 a tick: until the rise is used up
        double rx = (t.getX() - t.xo) - (mc.player.getX() - mc.player.xo);
        double rz = (t.getZ() - t.zo) - (mc.player.getZ() - mc.player.zo);
        AABB later = t.getBoundingBox().move(rx * ticks, 0, rz * ticks);
        double r = Math.min(reach.getAsDouble(), mc.player.entityInteractionRange());
        return later.distanceToSqr(mc.player.getEyePosition()) <= r * r;
    }

    /** Whether a player is hitting you right now (hurt within the last half second), with Hit back first on. */
    private boolean comboed() {
        if (!knobs.hitBackFirst.get() || mc.player.hurtTime <= 0) return false;
        var src = mc.player.getLastDamageSource();
        return src != null && src.getEntity() instanceof Player p && p != mc.player;
    }

    /**
     * The game's own critical-hit rule, exactly as {@code Player.attack} checks it before the 1.5x damage
     * (MC Player.java canCriticalAttack). A 1.8 server's rule has no sprint condition (1.8's
     * EntityPlayer.attackTargetEntityWithCurrentItem: falling, not on a ladder, not in water, not blind, not riding),
     * so on the legacy side a sprint-jump crits too and the hold waits for it. With {@code falling} false it drops the
     * fall itself, which leaves whether a crit is still possible this airtime.
     */
    private static boolean crit(boolean falling) {
        Player p = mc.player;
        return (!falling || p.fallDistance > 0) && !p.onClimbable() && !p.isInWater()
                && !p.isMobilityRestricted() && !p.isPassenger() && (!p.isSprinting() || LegacyMode.active());
    }

    private static boolean critNow() {
        return !mc.player.onGround() && crit(true);
    }

    /**
     * Whether this airtime can still give a crit, so a click is never held for one that cannot happen. Creative flight
     * is the one state the game clears the fall in, so a crit cannot happen there; an elytra descent can still crit.
     */
    private static boolean critPossible() {
        return crit(false) && !mc.player.getAbilities().flying;
    }

    /**
     * Degrees from your crosshair to the nearest point of their hitbox: 0 while the crosshair goes through them, and
     * the angle outside their body otherwise, searched out to {@code reach} blocks. The distance from the crosshair ray
     * to the hitbox is convex along the ray, so a short ternary search finds the nearest point exactly; a miss can then
     * be swung just beside them at any range.
     */
    static double offAngle(LivingEntity le, double reach) {
        AABB box = le.getBoundingBox().inflate(le.getPickRadius());
        Vec3 eye = mc.player.getEyePosition();
        Vec3 view = mc.player.getViewVector(1f);
        double ex = eye.x, ey = eye.y, ez = eye.z, vx = view.x, vy = view.y, vz = view.z;
        double lo = 0, hi = reach;
        for (int i = 0; i < 40; i++) { // plain numbers: this runs for everyone in range, every tick
            double a = lo + (hi - lo) / 3, b = hi - (hi - lo) / 3;
            double da = boxDistSq(box, ex + vx * a, ey + vy * a, ez + vz * a);
            if (da <= boxDistSq(box, ex + vx * b, ey + vy * b, ez + vz * b)) hi = b;
            else lo = a;
        }
        double t = Math.max(1e-6, (lo + hi) / 2);
        double gap = Math.sqrt(boxDistSq(box, ex + vx * t, ey + vy * t, ez + vz * t));
        return gap < 1e-4 ? 0 : Math.toDegrees(Math.atan2(gap, t));
    }

    private static double boxDistSq(AABB b, double x, double y, double z) {
        double dx = Math.max(Math.max(b.minX - x, x - b.maxX), 0);
        double dy = Math.max(Math.max(b.minY - y, y - b.maxY), 0);
        double dz = Math.max(Math.max(b.minZ - z, z - b.maxZ), 0);
        return dx * dx + dy * dy + dz * dz;
    }
}
