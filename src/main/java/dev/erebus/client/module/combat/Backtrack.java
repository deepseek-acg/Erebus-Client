package dev.erebus.client.module.combat;

import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.WorldRender;
import dev.erebus.client.module.combat.backtrack.BacktrackLerp;
import dev.erebus.client.module.combat.backtrack.BacktrackMath;
import dev.erebus.client.module.combat.backtrack.BacktrackQueue;
import dev.erebus.client.module.combat.backtrack.BacktrackSession;
import dev.erebus.client.module.combat.backtrack.InterpolationSteps;
import dev.erebus.client.render.Projection;
import dev.erebus.client.render.Visuals;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ColorSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.TextSetting;
import dev.erebus.client.util.Ping;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.VecDeltaCodec;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;

/**
 * Holds the server's position updates about one attacked target so that target stays where it was seen for a moment.
 * This is the client's deliberate packet-stream exception: it holds the original incoming target position packets and
 * replays them, in order, through the game's own client handler. It never builds or changes a packet. Every other
 * incoming packet passes straight through, including the target's motion, its entity data (pose, hitbox, hurt flash)
 * and rotation-only updates; only updates that carry a new position are held. Targets riding a vehicle are skipped,
 * since their movement comes from vehicle packets instead of their own. As in Vape's docs, updates are held only while
 * the target moves away from you: an update that puts its real hitbox closer than the one on screen releases the hold
 * and applies at once, because the older position would then be the harder one to hit.
 *
 * <p><b>Single-Hit</b> opens a window with a valid attack for Hold milliseconds; that attack itself gets no backtrack
 * benefit. The next attack on the same target is the single held hit: the held updates are replayed immediately and
 * Cooldown starts. If the window runs out first, the updates are replayed and Cooldown starts anyway.
 *
 * <p><b>Ping-Adaptive</b> keeps the most recently attacked target active for Combat time. Its updates are held for a
 * rolling delay of {@code Max delay - ping / 2}, clamped between Min delay and Max delay; unknown ping uses Max delay.
 * Half the measured round trip is the one-way latency already delaying the view, so high ping needs less extra hold.
 *
 * <p><b>Only when hittable</b> (on by default) keeps the held target at a position the server will accept a hit on.
 * Strict hit checks such as Intave's Hitbox test every attack against the target's real position on the server, which
 * follows the same entity interpolation the client uses, and cancel and flag hits that reach only the older, held
 * position. The module mirrors that real position from the held packets ({@link BacktrackLerp}), starting from the
 * game's exact interpolation state (position, endpoint and ticks left), and advances it for the current tick before
 * checking a hit. Intave snapshots the target's hitbox when the attack packet arrives, which is that advanced server
 * position, not the older copy from before the tick's interpolation step. The hit test also shrinks the box and
 * shortens reach by small safety margins, and holds and delays are capped at {@link BacktrackMath#MAX_HOLD_MS}. As
 * soon as the player's crosshair no longer hits that real hitbox within reach and line of sight, it replays the hold
 * and snaps the target to its real place. An attack that is still unsafe right before it would be sent is cancelled
 * together with its arm swing, so neither an attack nor a swing packet goes out for a ghost the server would reject.
 * With the option off the hold is kept regardless, which servers without that check may accept.
 *
 * <p>Server position corrections, target removal, your own teleport, death, respawn, login, mode change and disable
 * flush or drop the hold. Flushes happen on client ticks or when a packet arrives, so a hold can last up to about one
 * client tick longer than its configured time. A queue that falls behind is drained at most a few packets per tick,
 * and a batch that is older than 400 ms is released without further delay instead of being held longer.
 *
 * <p>While a hold is active, <b>Show actual location</b> draws a box and label where the server really has the target,
 * using the real position tracked from the held packets. This is visual only and changes no packets or hit logic.
 *
 * <p>Backtrack is hidden until the hidden terminal command <code>unlock</code> unlocks hidden modules for the current
 * session. That command prints a responsibility notice and is not listed by <code>help</code> or Tab completion.
 */
public final class Backtrack extends Module {
    private static Backtrack instance;

    /**
     * Distance kept back from the vanilla entity reach, so a hit that passes is inside the server's check too. Intave
     * measures from the item's raw limit and grows the target hitbox by 0.04 on 1.21.11, so with the shrunk box this
     * leaves about 0.18 blocks spare for rounding and the server's tick timing.
     */
    private static final double HIT_REACH_MARGIN = 0.10;
    /** Most held target updates replayed in one tick, so a stale queue catches up without a large burst. */
    private static final int MAX_REPLAY_PER_TICK = 8;
    /** A queue older than this is released as fast as the batch limit allows instead of being held longer. */
    private static final long MAX_QUEUE_AGE_NANOS = BacktrackMath.msToNanos(400);

    private final ModeSetting mode;
    private final NumberSetting range;
    private final BoolSetting requireHittable;
    private final BoolSetting players;
    private final BoolSetting mobs;
    private final BoolSetting animals;
    private final BoolSetting ignoreInvisible;
    private final TextSetting friends;
    private final BoolSetting ignoreTeam;
    private final BoolSetting ignoreCreative;
    private final BoolSetting ignoreBots;
    private final NumberSetting hold;
    private final NumberSetting cooldown;
    private final NumberSetting minDelay;
    private final NumberSetting maxDelay;
    private final NumberSetting combatTime;
    private final BoolSetting showActual;
    private final ColorSetting actualColor;

    private final BacktrackQueue queue = new BacktrackQueue();
    private final BacktrackSession<LivingEntity> session = new BacktrackSession<>();
    /** Decodes the held packets against their own packet base, for the endpoints they carry. */
    private VecDeltaCodec shadow;
    /** The target's real position as the client and server interpolate it, tracked from the held packets. */
    private final BacktrackLerp real = new BacktrackLerp();
    /** Client game time for which {@link #real} has been advanced one tick; MIN_VALUE when not advanced yet. */
    private long advancedStamp = Long.MIN_VALUE;
    /** Reach limit (reach plus hitbox margin) of the item the game picked with, and the tick its pick belongs to. */
    private double pickReachLimit;
    private long pickStamp = Long.MIN_VALUE;
    /** Target whose ghost-picked attack was cancelled this tick, and the tick stamp of that cancel. */
    private int cancelledTargetId = -1;
    private long cancelledStamp = Long.MIN_VALUE;
    /** Client game time of an attack whose arm swing must be skipped, or MIN_VALUE when none is pending. */
    private long swingSuppressStamp = Long.MIN_VALUE;
    /** Target id of a correction whose game handler is still running, so the snap waits until it has been applied. */
    private int correctionSnapId = -1;
    /** True while replaying held packets through the game's handlers, so they are not held again. */
    private boolean replaying;

    public Backtrack() {
        super("Backtrack", "Holds the server's updates for one attacked target so you can hit where they were a "
                + "moment ago. Single-Hit gives one follow-up hit per window; Ping-Adaptive scales the hold to your "
                + "measured ping.", Category.COMBAT);
        instance = this;
        hide();
        group("General");
        mode = add(new ModeSetting("Mode", "How the hold is started and kept. Single-Hit: an attack opens one window "
                + "for the next hit. Ping-Adaptive: a recently attacked target stays held by a ping-scaled delay.",
                "Single-Hit", "Single-Hit", "Ping-Adaptive"));
        range = add(new NumberSetting("Range", "How far from your eyes to the target's hitbox a hold may start or "
                + "continue.", 4.0, 1.0, 8.0, 0.1).unit(" blocks"));
        requireHittable = add(new BoolSetting("Only when hittable",
                "Hold the target only while a normal hit on its real position would land: on your crosshair, in "
                + "the held item's reach and in line of sight. Strict hit checks such as Intave's flag hits that "
                + "reach only the older position; this releases the hold, snaps the target to its real place and "
                + "cancels an attack that is still unsafe, with its arm swing, so no packet goes out for the ghost.",
                true));

        group("Targets");
        players = add(new BoolSetting("Players", "Treat players as valid targets.", true));
        mobs = add(new BoolSetting("Mobs", "Treat hostile mobs as valid targets.", true));
        animals = add(new BoolSetting("Animals", "Treat peaceful animals as valid targets.", false));
        ignoreInvisible = add(new BoolSetting("Ignore invisible", "Skip invisible targets.", true));
        friends = add(new TextSetting("Friends", "Player names to never backtrack, separated by commas.", "", 256)
                .personal());
        ignoreTeam = add(new BoolSetting("Ignore teammates", "Skip players on your scoreboard team.", true));
        ignoreCreative = add(new BoolSetting("Ignore creative", "Skip players in creative mode.", true));
        ignoreBots = add(new BoolSetting("Ignore bots", "Skip players not shown in the tab list, such as NPCs and bots.",
                true));

        group("Single-Hit");
        hold = add(new NumberSetting("Hold", "How long the attacked target's updates are held for your next hit, "
                + "capped at 300 ms to keep the target's feedback stream short.",
                150, 50, 300, 10).unit(" ms").visibleWhen(() -> mode.is("Single-Hit")));
        cooldown = add(new NumberSetting("Cooldown", "Wait after a Single-Hit window ends before another can start.",
                250, 0, 2000, 25).unit(" ms").visibleWhen(() -> mode.is("Single-Hit")));

        group("Ping-Adaptive");
        minDelay = add(new NumberSetting("Min delay", "Shortest delay Ping-Adaptive uses at high ping.",
                50, 20, 300, 10).unit(" ms").visibleWhen(() -> mode.is("Ping-Adaptive")));
        maxDelay = add(new NumberSetting("Max delay", "Longest delay Ping-Adaptive uses at low or unknown ping, "
                + "capped at 300 ms.", 200, 50, 300, 10).unit(" ms").visibleWhen(() -> mode.is("Ping-Adaptive")));
        combatTime = add(new NumberSetting("Combat time", "How long after your last attack the target stays tracked.",
                1000, 100, 5000, 50).unit(" ms").visibleWhen(() -> mode.is("Ping-Adaptive")));

        group("Visuals");
        showActual = add(new BoolSetting("Show actual location", "Draw a box and label where the target really is on "
                + "the server while a hold is active.", true));
        actualColor = add(new ColorSetting("Actual color", "Color of the actual-location box and label.", 0xFF00E5FF)
                .visibleWhen(showActual::get));
        addTagSize();
    }

    // =====================================================================================================
    // Hooks used by the game and the packet mixin
    // =====================================================================================================

    /** Called after an attack packet has gone out. */
    public static void attacked(Player player, Entity hit) {
        Backtrack m = instance;
        if (m == null || !m.isEnabled() || player != mc.player || mc.player == null || mc.level == null) return;
        if (!(hit instanceof LivingEntity le) || !m.validTarget(le) || !m.inRange(le)) return;
        m.handleAttack(le, System.nanoTime());
    }

    /**
     * Called before an attack packet is sent. Re-checking the guard here, after every module's tick work and right
     * before the hit goes out, keeps a held hit from being sent when the view or the target changed since the tick
     * check. When the real position is no longer safely hittable, the hold is released and the target snapped; if the
     * click could have picked the older, held position the attack is cancelled, together with the arm swing the game
     * sends right after an attack, so no packet goes out. Every later attack on that target in the same tick is
     * cancelled too, because the game picked once at the start of the tick and a second click still uses that stale
     * pick. Returns false when the attack must be cancelled.
     */
    public static boolean beforeAttack(Player player, Entity hit) {
        Backtrack m = instance;
        if (m == null || !m.isEnabled() || player != mc.player || mc.player == null || mc.level == null) return true;
        ClientPacketListener listener = mc.getConnection();
        if (listener == null || !m.requireHittable.get()) return true;
        if (m.isCancelledPick(hit)) {
            m.suppressNextSwing();
            return false;
        }
        long now = System.nanoTime();
        LivingEntity held = hit instanceof LivingEntity le && m.session.target() == le && m.shadow != null ? le : null;
        boolean ghosted = false;
        if (held != null) {
            m.ensureAdvanced();
            ghosted = m.isGhost(held);
        }
        m.normalize(now, listener);
        LivingEntity current = m.session.target();
        if (current != null && current == hit && m.shadow != null) {
            m.ensureAdvanced();
            if (!m.aimSafe(current)) {
                m.cancelPick(hit);
                m.suppressNextSwing();
                m.handleUnsafe(listener, now);
                return false;
            }
            return true;
        }
        // The hold ended in normalize (for example its time ran out); the click may still have picked its ghost.
        if (ghosted && held != null) {
            m.ensureAdvanced();
            if (!m.aimSafe(held)) {
                m.cancelPick(hit);
                m.suppressNextSwing();
                return false;
            }
        }
        return true;
    }

    /**
     * Called at the head of the player's swing. Returns true when this main-hand swing follows an attack Backtrack
     * just cancelled, so the swing is cancelled too: a swing at the target without an attack packet is what strict
     * checks such as Intave's Killaura "missed attack packet" flag.
     */
    public static boolean suppressSwing(InteractionHand hand) {
        Backtrack m = instance;
        if (m == null || hand != InteractionHand.MAIN_HAND || mc.player == null || mc.level == null) return false;
        long stamp = m.tickStamp();
        if (stamp == Long.MIN_VALUE || m.swingSuppressStamp != stamp) {
            m.swingSuppressStamp = Long.MIN_VALUE;
            return false;
        }
        m.swingSuppressStamp = Long.MIN_VALUE;
        return true;
    }

    /** Called at the head of the game's crosshair pick, before the held slot can change for this tick's attack. */
    public static void onPick() {
        Backtrack m = instance;
        if (m == null || mc.player == null) return;
        m.pickReachLimit = m.reachLimit();
        m.pickStamp = m.tickStamp();
    }

    /**
     * Called at the head of the incoming target packet handlers, on the client thread. Returns true when the packet
     * was queued and the vanilla handler must be cancelled.
     */
    public static boolean tryHold(Packet<?> packet, ClientPacketListener listener) {
        Backtrack m = instance;
        if (m == null || !m.isEnabled() || m.replaying || mc.player == null || mc.level == null || listener == null) {
            return false;
        }
        return m.holdPacket(packet, listener, System.nanoTime());
    }

    /** A server position correction for an entity was applied by the game. */
    public static void onTargetCorrectionApplied(int entityId) {
        Backtrack m = instance;
        if (m == null || !m.isEnabled()) return;
        m.afterTargetCorrection(entityId);
    }

    /** A server packet removed entities, after vanilla applied it. */
    public static void onRemoveEntities(IntList ids) {
        Backtrack m = instance;
        if (m == null || !m.isEnabled()) return;
        LivingEntity target = m.session.target();
        if (target == null || ids == null || !ids.contains(target.getId())) return;
        m.queue.clear();
        m.resetAll();
    }

    /** The server teleported or corrected your own player. */
    public static void onLocalTeleport() {
        Backtrack m = instance;
        if (m == null || !m.isEnabled()) return;
        m.flushAndReset();
    }

    /** The client respawned or changed world: held packets describe the old one. */
    public static void onRespawn() {
        Backtrack m = instance;
        if (m == null) return;
        m.queue.clear();
        m.resetAll();
    }

    /** A new world/login started: held packets describe the old one. */
    public static void onLogin() {
        Backtrack m = instance;
        if (m == null) return;
        m.queue.clear();
        m.resetAll();
    }

    /** Your health was updated by the server. */
    public static void onHealth(float health) {
        Backtrack m = instance;
        if (m == null || health > 0) return;
        m.flushAndReset();
    }

    // =====================================================================================================
    // Module lifecycle
    // =====================================================================================================

    @Override
    protected void onEnable() {
        resetAll();
    }

    @Override
    protected void onDisable() {
        try {
            ClientPacketListener listener = mc.getConnection();
            if (mc.isSameThread() && !replaying && mc.player != null && mc.level != null && listener != null) {
                flushQueue(listener);
                snap(session.target());
            } else {
                queue.clear();
            }
        } finally {
            resetAll();
        }
    }

    @Override
    public String suffix() {
        double ms = currentMode() == BacktrackSession.Mode.SINGLE_HIT
                ? effectiveHoldMs()
                : BacktrackMath.adaptiveDelayMs(Ping.ms(), minDelay.get(), effectiveMaxDelayMs());
        return String.format(Locale.ROOT, "%s %.0f ms", mode.get(), ms);
    }

    /** Configured Single-Hit hold, clamped to the safe window. */
    private double effectiveHoldMs() {
        return BacktrackMath.clampHoldMs(hold.get());
    }

    /** Configured Ping-Adaptive upper delay, clamped to the safe window. */
    private double effectiveMaxDelayMs() {
        return BacktrackMath.clampHoldMs(maxDelay.get());
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null || mc.getConnection() == null) {
            queue.clear();
            resetAll();
            return;
        }
        long now = System.nanoTime();
        ClientPacketListener listener = mc.getConnection();
        normalize(now, listener);
        if (!session.active()) return;
        ensureAdvanced();
        LivingEntity target = session.target();
        if (target != null && shadow != null && requireHittable.get() && !aimSafe(target)) {
            handleUnsafe(listener, now);
        }
    }

    @Override
    public void onRenderWorld(WorldRender ctx) {
        AABB actualBox = actualBox();
        if (actualBox == null) return;
        int color = actualColor.get();
        Gizmos.cuboid(actualBox, GizmoStyle.strokeAndFill(color, 2f, Visuals.alpha(color, 0x30))).setAlwaysOnTop();
    }

    @Override
    public void onRenderOverlay(dev.erebus.client.gui.Ui ui) {
        if (mc.options.hideGui || mc.player == null || mc.level == null) return;
        AABB actualBox = actualBox();
        LivingEntity target = session.target();
        if (actualBox == null || target == null) return;
        Vec3 labelAt = new Vec3(actualBox.getCenter().x, actualBox.maxY + 0.35, actualBox.getCenter().z);
        float[] screen = Projection.toScreen(labelAt);
        if (screen == null) return;
        double distance = mc.player.position().distanceTo(actualBox.getBottomCenter());
        String detail = String.format(Locale.ROOT, "%.1f m", distance);
        ui.worldLabel(Icon.TARGET, "Actual: " + target.getName().getString(), detail, actualColor.get(),
                screen[0], screen[1] - 16);
    }

    /** Hitbox at the real server position tracked from the held packets, or null when no hold is active. */
    private AABB actualBox() {
        if (!showActual.get() || mc.player == null || mc.level == null || !session.active() || shadow == null) {
            return null;
        }
        LivingEntity target = session.target();
        if (target == null || target.isRemoved() || target.level() != mc.level) return null;
        return BacktrackMath.boxAt(target.getBbWidth(), target.getBbHeight(), real.position());
    }

    // =====================================================================================================
    // State changes
    // =====================================================================================================

    private BacktrackSession.Mode currentMode() {
        return mode.is("Ping-Adaptive") ? BacktrackSession.Mode.PING_ADAPTIVE : BacktrackSession.Mode.SINGLE_HIT;
    }

    private boolean validTarget(LivingEntity le) {
        if (le == null || le == mc.player || mc.player == null || mc.level == null) return false;
        if (!le.isAlive() || le.isDeadOrDying() || le.isRemoved() || le.isSpectator() || le.level() != mc.level) {
            return false;
        }
        // Vehicle movement arrives in vehicle packets, so holding the rider's own packets cannot keep it in place.
        if (le.isPassenger() || le.getVehicle() != null) return false;
        if (le instanceof Player p) {
            if (!players.get()) return false;
            if (Targets.named(friends.get(), p)) return false;
            if (ignoreTeam.get() && mc.player.isAlliedTo(p)) return false;
            if (ignoreCreative.get() && p.isCreative()) return false;
            if (ignoreBots.get() && mc.getConnection() != null && mc.getConnection().getPlayerInfo(p.getUUID()) == null) {
                return false;
            }
        } else if (le instanceof Enemy) {
            if (!mobs.get()) return false;
        } else if (le instanceof Animal) {
            if (!animals.get()) return false;
        } else {
            return false;
        }
        return !(ignoreInvisible.get() && le.isInvisibleTo(mc.player));
    }

    private boolean inRange(LivingEntity le) {
        return mc.player != null && BacktrackMath.inRange(mc.player.getEyePosition(), le.getBoundingBox(), range.get());
    }

    private void handleAttack(LivingEntity le, long now) {
        ClientPacketListener listener = mc.getConnection();
        if (listener == null || mc.player == null || mc.level == null) return;
        normalize(now, listener);
        LivingEntity previous = session.target();
        BacktrackSession.AttackResult result = session.attack(le, currentMode(), now, effectiveHoldMs(), cooldown.get());
        if (result.flushOld()) release(listener, previous);
        if (result.started()) {
            resetShadow(le);
            resetReal(le);
            if (requireHittable.get() && !aimSafe(le)) {
                // The real position is not on the crosshair or in reach: a hold could only show a ghost the server
                // will reject, so do not open a window on it.
                queue.clear();
                session.clearActive(false, now, cooldown.get());
                shadow = null;
            }
        } else if (result.flushOld()) {
            shadow = null;
        }
    }

    /** Applies mode switches, deadlines, validity and expired-packet flushes before packets are judged. */
    private void normalize(long now, ClientPacketListener listener) {
        LivingEntity current = session.target();
        boolean valid = current != null && validTarget(current);
        boolean inRange = current != null && inRange(current);
        BacktrackSession.Normalize outcome = session.normalize(currentMode(), now, valid, inRange,
                cooldown.get(), combatTime.get());
        if (outcome != BacktrackSession.Normalize.NONE) {
            catchUpOrDrop(listener, current);
            shadow = null;
            return;
        }
        current = session.target();
        if (current == null || session.activeMode() != BacktrackSession.Mode.PING_ADAPTIVE) return;
        double delayMs = BacktrackMath.adaptiveDelayMs(Ping.ms(), minDelay.get(), effectiveMaxDelayMs());
        // If the queue fell well behind the delay, release it as fast as the batch limit allows so no packet stays
        // held longer than the safe window; never replay a large stale batch in a single tick.
        if (queue.oldestAgeNanos(now) > MAX_QUEUE_AGE_NANOS) delayMs = 0;
        replay(listener, queue.takeExpired(now, BacktrackMath.msToNanos(delayMs), MAX_REPLAY_PER_TICK));
        LivingEntity after = session.target();
        if (after != null && (!validTarget(after) || !inRange(after))) {
            catchUpOrDrop(listener, after);
            session.clearActive(false, now, cooldown.get());
            shadow = null;
        }
    }

    /** Replays the queue and snaps the target to its real place; drops the queue when not on the client thread. */
    private void catchUpOrDrop(ClientPacketListener listener, LivingEntity target) {
        if (listener != null && mc.level != null && !replaying) {
            flushQueue(listener);
            snap(target);
        } else {
            queue.clear();
        }
    }

    private boolean holdPacket(Packet<?> packet, ClientPacketListener listener, long now) {
        normalize(now, listener);
        LivingEntity target = session.target();
        if (target == null) return false;

        if (packet instanceof ClientboundMoveEntityPacket move) {
            // Only updates that carry a new position move or freeze the hitbox; rotation-only ones pass at once.
            if (!move.hasPosition() || move.getEntity(mc.level) != target) return false;
            if (shadow == null) resetShadow(target);
            Vec3 endpoint = shadow.decode(move.getXa(), move.getYa(), move.getZa());
            // Where the game shows the target: the last position it applied, before anything held.
            Vec3 shown = shownPosition(target);
            shadow.setBase(endpoint);
            real.moveTo(endpoint);
            if (requireHittable.get() && !aimSafe(target)) {
                handleUnsafe(listener, now);
                return false;
            }
            if (BacktrackMath.realIsCloser(mc.player.getEyePosition(), target.getBbWidth(), target.getBbHeight(),
                    shown, endpoint)) {
                // As in Vape, hold only while the target moves away. Coming closer, the held position is the farther
                // one: catch up now and let this update apply, so the target is shown where it really is.
                release(listener, target);
                return false;
            }
            return enqueue(packet, listener, now);
        }
        if (packet instanceof ClientboundEntityPositionSyncPacket sync) {
            if (sync.id() != target.getId()) return false;
            handleCorrection(listener, now, sync.values().position());
            return false;
        }
        if (packet instanceof ClientboundTeleportEntityPacket teleport) {
            if (teleport.id() != target.getId()) return false;
            handleTeleportCorrection(listener, now, teleport);
            return false;
        }
        return false;
    }

    /**
     * The held view is no longer one the server will accept a hit on: replay the queue, snap the displayed target to
     * its real place, and in Single-Hit end the window and start Cooldown. Ping-Adaptive keeps tracking the target.
     */
    private void handleUnsafe(ClientPacketListener listener, long now) {
        release(listener, session.target());
        if (session.onUnsafe(now, cooldown.get()) || !session.active()) shadow = null;
    }

    /** Replays the queue, then snaps {@code target} to its real place when the guard is on. */
    private void release(ClientPacketListener listener, LivingEntity target) {
        flushQueue(listener);
        snap(target);
    }

    /**
     * Teleport-entity corrections can be relative, so compute the absolute position after the held queue has been
     * replayed. Computing before the flush would use the delayed ghost position as the relative base.
     */
    private void handleTeleportCorrection(ClientPacketListener listener, long now,
                                          ClientboundTeleportEntityPacket teleport) {
        flushQueue(listener);
        LivingEntity target = session.target();
        if (target == null) return;
        Vec3 corrected = PositionMoveRotation.calculateAbsolute(PositionMoveRotation.of(target),
                teleport.change(), teleport.relatives()).position();
        correctionSnapId = teleport.id();
        applyCorrection(now, corrected);
    }

    /**
     * An absolute server correction for the target ends the current hold and passes straight through. Ping-Adaptive
     * keeps a shadow at the corrected position: the teleport handler does not update the entity's own delta codec, so
     * reading that later would leave the shadow on the old base.
     */
    private void handleCorrection(ClientPacketListener listener, long now, Vec3 corrected) {
        flushQueue(listener);
        LivingEntity target = session.target();
        correctionSnapId = target == null ? -1 : target.getId();
        applyCorrection(now, corrected);
    }

    private void applyCorrection(long now, Vec3 corrected) {
        // Update the real tracker first so the snap after the game applies the correction lands on the correction,
        // even in Single-Hit where the correction ends the hold.
        if (real.position().distanceToSqr(corrected) > 4096) real.reset(corrected);
        else real.moveTo(corrected);
        boolean ended = session.onCorrection(now, cooldown.get());
        if (ended || session.target() == null) {
            shadow = null;
            return;
        }
        VecDeltaCodec codec = new VecDeltaCodec();
        codec.setBase(corrected);
        shadow = codec;
    }

    private boolean enqueue(Packet<?> packet, ClientPacketListener listener, long now) {
        if (queue.offer(packet, now)) return true;
        flushQueue(listener);
        return queue.offer(packet, now);
    }

    private void resetAll() {
        queue.clear();
        session.reset();
        shadow = null;
        real.reset(Vec3.ZERO);
        advancedStamp = Long.MIN_VALUE;
        pickReachLimit = 0;
        pickStamp = Long.MIN_VALUE;
        cancelledTargetId = -1;
        cancelledStamp = Long.MIN_VALUE;
        swingSuppressStamp = Long.MIN_VALUE;
        correctionSnapId = -1;
    }

    private void flushAndReset() {
        ClientPacketListener listener = mc.getConnection();
        LivingEntity target = session.target();
        if (mc.isSameThread() && !replaying && mc.player != null && mc.level != null && listener != null) {
            release(listener, target);
        } else {
            queue.clear();
        }
        resetAll();
    }

    /** The target's last applied server position (its own delta base), or where it is drawn when that is unset. */
    private static Vec3 shownPosition(LivingEntity le) {
        Vec3 base = le.getPositionCodec().getBase();
        if (base == null || (base.x == 0 && base.y == 0 && base.z == 0 && le.position().lengthSqr() > 1e-9)) {
            return le.position();
        }
        return base;
    }

    private void resetShadow(LivingEntity le) {
        VecDeltaCodec codec = new VecDeltaCodec();
        Vec3 base = le.getPositionCodec().getBase();
        if (base == null || (base.x == 0 && base.y == 0 && base.z == 0 && le.position().lengthSqr() > 1e-9)) {
            base = le.position();
        }
        codec.setBase(base);
        shadow = codec;
    }

    /**
     * Starts the real-position tracker from the game's exact interpolation state: where the target is now, where it is
     * heading and how many steps the handler has left before its next tick. The step for the current tick is applied
     * right away, so {@link #real} holds the position the server's hitbox snapshot has when an attack packet sent this
     * tick arrives, not the older position from before the step.
     */
    private void resetReal(LivingEntity le) {
        Vec3 at = le.position();
        Vec3 endpoint = at;
        int steps = 0;
        InterpolationHandler interpolation = le.getInterpolation();
        if (interpolation != null && interpolation.hasActiveInterpolation()) {
            endpoint = interpolation.position();
            steps = interpolation instanceof InterpolationSteps remaining
                    ? remaining.erebus$remainingSteps()
                    : BacktrackLerp.STEPS;
        }
        real.reset(at, endpoint, steps);
        if (real.steps() > 0) real.tick();
        advancedStamp = tickStamp();
    }

    /** Client game time, which changes once per client tick after the input step and entity interpolation. */
    private long tickStamp() {
        return mc.level == null ? Long.MIN_VALUE : mc.level.getGameTime();
    }

    /** Advances the real-position mirror once for this client tick, if it has not been advanced for it yet. */
    private void ensureAdvanced() {
        long stamp = tickStamp();
        if (advancedStamp == stamp) return;
        real.tick();
        advancedStamp = stamp;
    }

    /** Whether the target on screen is the older, held position rather than the tracked real position. */
    private boolean isGhost(LivingEntity target) {
        return target != null && target.position().distanceToSqr(real.position()) > 1e-8;
    }

    /** Cancels every further attack on this target for the rest of the tick: the game's pick is still the old one. */
    private void cancelPick(Entity hit) {
        if (hit == null) return;
        cancelledTargetId = hit.getId();
        cancelledStamp = tickStamp();
    }

    private boolean isCancelledPick(Entity hit) {
        return hit != null && hit.getId() == cancelledTargetId && cancelledStamp == tickStamp();
    }

    /** Marks the arm swing of the current cancelled attack as skipped; the game's swing consumes it. */
    private void suppressNextSwing() {
        swingSuppressStamp = tickStamp();
    }

    /**
     * Whether a hit from where the player looks now would land on the target's real position where strict checks such
     * as Intave's test it: the hitbox the server snapshots when the attack packet arrives, which is the server-tracked
     * position after the current tick's interpolation step. Holding packets does not change that position, so an
     * attack that fails here would be flagged or dropped. When the mirror is still interpolating, the ray must also
     * hit the next step's box, so a tick-phase difference between client and server cannot leave the hit on the edge.
     */
    private boolean aimSafe(LivingEntity target) {
        if (target == null) return false;
        ensureAdvanced();
        Vec3 at = real.position();
        if (!aimSafeAt(target, at)) return false;
        if (real.steps() <= 0) return true;
        Vec3 next = at.add(real.target().subtract(at).scale(1.0 / real.steps()));
        return aimSafeAt(target, next);
    }

    /**
     * Whether a normal hit from the player's current view would land inside the target's real box at {@code feet}:
     * on the look ray with a box and reach margin, inside the held item's reach and with no block in front of it.
     */
    private boolean aimSafeAt(LivingEntity target, Vec3 feet) {
        if (mc.player == null || mc.level == null || target == null || feet == null) return false;
        if (target.isRemoved() || target.level() != mc.level || !target.isAlive() || target.isDeadOrDying()
                || target.isSpectator()) {
            return false;
        }
        double reach = safeReach();
        if (!(reach > 0)) return false;
        AABB box = BacktrackMath.boxAt(target.getBbWidth(), target.getBbHeight(), feet);
        Vec3 eye = mc.player.getEyePosition();
        Vec3 dir = Vec3.directionFromRotation(mc.player.getXRot(), mc.player.getYRot());
        Vec3 end = eye.add(dir.scale(reach));
        BlockHitResult block = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, mc.player));
        double blockDistanceSqr = block.getType() == HitResult.Type.MISS
                ? -1
                : block.getLocation().distanceToSqr(eye);
        return BacktrackMath.hitLandsSafe(eye, dir, box, reach, blockDistanceSqr, BacktrackMath.HIT_BOX_MARGIN);
    }

    /**
     * Safe reach for the item in hand (or the item the game picked with this tick, such as a spear swapped back to a
     * weapon), less {@link #HIT_REACH_MARGIN}. Intave adds the item's hitbox margin to its limit and grows the box by
     * at least 0.04; testing the shrunk raw box against this reach stays inside that limit with room for rounding and
     * a one-tick difference in the server's position snapshot.
     */
    private double safeReach() {
        if (mc.player == null) return 0;
        double limit = reachLimit();
        if (pickStamp == tickStamp()) limit = Math.max(limit, pickReachLimit);
        return limit - HIT_REACH_MARGIN;
    }

    /** Reach limit of the active item: vanilla entity reach, or the item's attack range plus its hitbox margin. */
    private double reachLimit() {
        if (mc.player == null) return 0;
        double base = mc.player.entityInteractionRange();
        double margin = 0;
        ItemStack item = mc.player.getMainHandItem();
        AttackRange range = item == null ? null : item.get(DataComponents.ATTACK_RANGE);
        if (range != null) {
            base = mc.player.isCreative() ? range.maxCreativeRange() : range.maxRange();
            margin = range.hitboxMargin();
        }
        return base + margin;
    }

    /**
     * Puts the displayed target where the server really has it, when the "Only when hittable" option is on, and
     * restarts its interpolation so the game's next tick lands exactly where the real interpolation is.
     */
    private void snap(LivingEntity target) {
        if (!requireHittable.get() || target == null || mc.level == null
                || target.level() != mc.level || target.isRemoved()) {
            return;
        }
        ensureAdvanced();
        Vec3 at = real.position();
        float yRot = target.getYRot();
        float xRot = target.getXRot();
        target.snapTo(at.x, at.y, at.z, yRot, xRot);
        InterpolationHandler interpolation = target.getInterpolation();
        if (interpolation == null) return;
        // snapTo moves the entity but leaves a running interpolation aimed at its old target; on its next tick the
        // handler would add the snap jump to that target. Restart it from the snapped real position toward the real
        // endpoint with exactly the steps left in the mirror, so the next tick lands on the real interpolation.
        interpolation.cancel();
        int steps = real.steps();
        if (steps > 0) {
            interpolation.setInterpolationLength(steps);
            interpolation.interpolateTo(real.target(), yRot, xRot);
            interpolation.setInterpolationLength(BacktrackLerp.STEPS);
        }
    }

    /**
     * After the game applied a correction to the target, snaps the display to the tracked real position so it does
     * not interpolate from the old ghost position to the correction.
     */
    private void afterTargetCorrection(int entityId) {
        if (correctionSnapId == -1 || entityId != correctionSnapId) return;
        correctionSnapId = -1;
        if (mc.level == null || mc.player == null) return;
        Entity entity = mc.level.getEntity(entityId);
        if (entity instanceof LivingEntity le) snap(le);
    }

    // =====================================================================================================
    // Replay
    // =====================================================================================================

    private void flushQueue(ClientPacketListener listener) {
        if (queue.isEmpty()) return;
        replay(listener, queue.drainAll());
    }

    private void replay(ClientPacketListener listener, List<Packet<?>> packets) {
        if (packets.isEmpty()) return;
        if (listener == null || mc.level == null) return;
        replaying = true;
        try {
            for (Packet<?> packet : packets) {
                if (packet instanceof ClientboundMoveEntityPacket move) {
                    listener.handleMoveEntity(move);
                }
            }
        } catch (RuntimeException e) {
            // A failed handler must not leave an active hold or a half-drained queue behind.
            resetAll();
            throw e;
        } finally {
            replaying = false;
        }
    }
}
