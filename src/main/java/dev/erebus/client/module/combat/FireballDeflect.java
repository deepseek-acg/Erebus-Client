package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.fireball.DeflectMath;
import dev.erebus.client.module.combat.fireball.DeflectStages;
import dev.erebus.client.module.combat.fireball.DeflectStages.Stage;
import dev.erebus.client.module.combat.fireball.FireballFlight;
import dev.erebus.client.module.movement.BlockClutch;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Hits incoming fireballs back. Every tick each fireball near you is forecast from its own observed motion (servers
 * such as BedWars1058 launch them faster than vanilla), and one whose path hits you, or blows up close enough to
 * knock you about, is met: the camera turns onto the line from the fireball towards whoever threw it, and the attack
 * key is clicked once the fireball is in reach under the crosshair and the view the server applies the hit with
 * (the one sent at the end of the previous tick) is on that line. A player's hit sends a fireball along their look,
 * so that line is where it goes.
 *
 * <p>The camera is only taken when the turn has to start for the fireball to be met in reach; one still far off,
 * or one that misses you, leaves it alone. A screen, Block Clutch or another module's hands drop the turn at once.
 * Real input only: {@link MouseSim} for the camera, the game's attack key, the hands held with {@link InputLock}. The
 * stages themselves are {@link DeflectStages}.
 */
public final class FireballDeflect extends Module {
    /** Fireballs further away than this are not followed: none of them reaches you within the lookahead. */
    private static final double TRACK_RANGE = 64;
    /** Observed velocities kept per fireball for the fit. */
    private static final int HISTORY = 10;
    /** A server correction moves a fireball by more than its own speed plus this many blocks in one tick. */
    private static final double CORRECTION_JUMP = 2;
    /** Half a fireball's height: the game moves it by its feet, the maths works on its centre. */
    private static final double HALF_SIZE = 0.5;

    private static FireballDeflect instance;

    private final NumberSetting dangerRadius;
    private final NumberSetting lookahead;
    private final BoolSetting aimAtThrower;
    private final NumberSetting tolerance;
    private final RangeSetting turnSpeed;
    private final BoolSetting returnView;

    private Stage stage = Stage.IDLE;
    private int ticks;
    private int stageTick;
    private ClientLevel level;
    private final Map<Integer, Track> tracks = new HashMap<>();
    /** The fireball being handled, -1 for none. */
    private int targetId = -1;
    /** The clicked fireball's velocity when the click went out: a turn of more than 90 degrees from it is the hit. */
    private Vec3 clickVel;
    /** Whether the clicked fireball already counted you as its owner at the click, so the owner tells nothing. */
    private boolean clickOwned;
    /** The view sent with the end of the previous tick: the server applies a click with this rotation. */
    private float sentYaw;
    private float sentPitch;
    private boolean sentValid;
    /** Where the player looked before the turn, for Return view. */
    private float startYaw;
    private float startPitch;
    /** Any fireball, near or far, is on course to hurt you. */
    private boolean anyThreat;
    /** Why a threat is being left alone while idle ("hands busy", "screen open"), or null. */
    private String idleReason;
    private boolean warnedUnbound;

    /** What the client has seen of one fireball: its last centre and the per-tick moves before it, oldest first. */
    private static final class Track {
        AbstractHurtingProjectile entity;
        Vec3 last;
        int seenTick;
        /** The first velocity seen for it: your own fireball counts only once it has turned round from this. */
        Vec3 firstVel;
        boolean turnedBack;
        final ArrayDeque<Vec3> vels = new ArrayDeque<>();
    }

    /** One fireball forecast this tick, with its threat and reach window (both null when it misses you). */
    private record Seen(AbstractHurtingProjectile entity, Vec3 vel, Vec3[] path, DeflectMath.Threat threat,
                        DeflectMath.Window window) {
    }

    public FireballDeflect() {
        super("Fireball Deflect", "Hits incoming fireballs back before they reach you, sent towards whoever threw "
                + "them, with a real camera turn and attack click.", Category.COMBAT);
        instance = this;
        group("Trigger");
        dangerRadius = add(new NumberSetting("Danger radius", "How close a fireball's explosion must be to you to "
                + "count, in blocks. BedWars1058's default explosion box is 3.", 3.0, 0.5, 8, 0.5).unit(" blocks"));
        lookahead = add(new NumberSetting("Max lookahead", "How many ticks ahead each fireball's flight is "
                + "forecast.", 30, 10, 60, 1).unit(" ticks"));

        group("Hit");
        aimAtThrower = add(new BoolSetting("Aim at thrower", "Send it back towards whoever threw it; off: back the "
                + "way it came.", true));
        tolerance = add(new NumberSetting("On-line tolerance", "How far off the deflect line the view the server "
                + "uses may be when the click goes out.", 8, 2, 30, 1).unit("°"));

        group("Camera");
        turnSpeed = add(new RangeSetting("Turn speed", "Camera turn speed in degrees per second. Starts at the high "
                + "end and eases to the low end as it lines up.", 600, 900, 50, 3000, 10).unit("°/s").logScale());
        returnView = add(new BoolSetting("Return view", "Turn back to your original view afterwards. Moving the "
                + "mouse cancels it.", true));
    }

    /** Whether it holds the hands now, turning onto or hitting a fireball: the Bedwars Intel sheet closes for it. */
    public static boolean acting() {
        FireballDeflect m = instance;
        return m != null && m.isEnabled() && m.stage != Stage.IDLE && !InputLock.lost(m);
    }

    /** Whether a fireball on course to hurt you is being tracked, whether or not the camera has been taken for it. */
    public static boolean threatened() {
        FireballDeflect m = instance;
        return m != null && m.isEnabled() && m.anyThreat;
    }

    @Override
    protected void onEnable() {
        ticks = 0;
        tracks.clear();
        level = mc.level;
        sentValid = false;
        warnedUnbound = false;
        resetIdle();
    }

    @Override
    protected void onDisable() {
        // turned off mid-turn: the camera stops where it is, unless another module has the hands by now
        if (stage != Stage.IDLE && !InputLock.heldByOther(this)) stopOwnTurn();
        InputLock.release(this);
        resetIdle();
        tracks.clear();
        anyThreat = false;
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            abort();
            return;
        }
        if (level != mc.level) { // entity ids are reused from world to world
            tracks.clear();
            level = mc.level;
            abort();
        }
        ticks++;
        observe();
        if (mc.player.isDeadOrDying() || mc.player.isSpectator()) {
            abort();
            return;
        }
        List<Seen> seen = assess();
        Seen target = choose(seen);
        String blockedWhy = blockedReason();
        boolean blocked = blockedWhy != null;
        idleReason = null;
        if (stage == Stage.IDLE) {
            if (DeflectStages.step(Stage.IDLE, tick(target, blocked)).next() != Stage.TURN
                    || !InputLock.tryClaim(this)) {
                idleReason = anyThreat ? blockedWhy : null;
                return;
            }
            if (!MouseSim.returningFor(this)) { // a look back of ours still running keeps the view it goes back to
                startYaw = mc.player.getYRot();
                startPitch = mc.player.getXRot();
            }
            // the turn starts now; whatever the hands can already do this tick, they do in this tick too
            enter(Stage.TURN);
        }
        targetId = target == null ? -1 : target.entity().getId();
        run(target, blocked);
    }

    /** Records the view sent with this tick's movement packet: the server applies next tick's click with it. */
    @Override
    public void onTick() {
        if (mc.player == null) {
            sentValid = false;
            return;
        }
        sentYaw = mc.player.getYRot();
        sentPitch = mc.player.getXRot();
        sentValid = true;
    }

    // =====================================================================================================
    // Stages
    // =====================================================================================================

    private void run(Seen target, boolean blocked) {
        DeflectStages.Tick t = tick(target, blocked);
        DeflectStages.Step s = DeflectStages.step(stage, t);
        if (s.click() && !handsReady()) {
            s = new DeflectStages.Step(stage, false, false); // the game would drop the click: try again next tick
        }
        if (s.click()) {
            if (!InputSim.click(mc.options.keyAttack)) {
                if (!warnedUnbound) chat("the attack key has no bind");
                warnedUnbound = true;
                s = new DeflectStages.Step(Stage.BACK, false, true);
            } else if (stage == Stage.TURN) {
                clickVel = target.vel();
                clickOwned = target.entity().getOwner() == mc.player;
            }
        }
        if (s.next() == Stage.TURN || s.next() == Stage.HIT) aimFor(target);
        if (s.next() != stage) {
            if (s.next() == Stage.BACK) handBack(blocked);
            enter(s.next());
        }
        if (s.release()) InputLock.release(this);
        if (stage == Stage.IDLE) resetIdle();
    }

    private DeflectStages.Tick tick(Seen target, boolean blocked) {
        int inStage = ticks - stageTick;
        boolean threat = target != null && target.window() != null;
        if (!threat) return new DeflectStages.Tick(false, false, false, false, false, blocked, deflected(), inStage);
        DeflectMath.Window w = target.window();
        boolean inReach = w.first() == 0;
        float[] now = deflectView(target);
        boolean onLine = sentValid && DeflectStages.offLine(sentYaw, sentPitch, now[0], now[1]) <= tolerance.get();
        HitResult hit = mc.hitResult;
        boolean crosshair = hit instanceof EntityHitResult e && e.getEntity() == target.entity();
        return new DeflectStages.Tick(true, inReach, onLine, crosshair, DeflectMath.mustHitNow(w, 0), blocked,
                deflected(), inStage);
    }

    /**
     * The fireball to handle this tick. Idle: the most urgent threat, only once its turn has to start. Turning: that
     * one again, or the one followed so far while it still threatens. Hitting: the clicked one, however it flies now.
     */
    private Seen choose(List<Seen> seen) {
        if (stage == Stage.HIT || stage == Stage.BACK) {
            for (Seen s : seen) if (s.entity().getId() == targetId) return s;
            return null;
        }
        // only threats that come into reach count: one that never does can't be clicked, so it is no reason to turn.
        // Among those, only the ones the camera is needed for now are ranked: a fireball still far off must not hide
        // one that is in reach now.
        List<Seen> reachable = new ArrayList<>();
        List<DeflectMath.Threat> threats = new ArrayList<>();
        List<DeflectMath.Window> windows = new ArrayList<>();
        for (Seen s : seen) {
            if (s.threat() == null || s.window() == null) continue;
            reachable.add(s);
            threats.add(s.threat());
            windows.add(s.window());
        }
        double[] turns = new double[reachable.size()];
        for (int k = 0; k < reachable.size(); k++) {
            float[] view = deflectView(reachable.get(k));
            turns[k] = Math.hypot(Mth.wrapDegrees(view[0] - mc.player.getYRot()), view[1] - mc.player.getXRot());
        }
        int i = DeflectStages.dueIndex(threats, windows, turns, turnSpeed.lowFloat());
        if (i >= 0) return reachable.get(i);
        if (stage == Stage.TURN) { // already turning for it: arriving early is no reason to let go
            for (Seen s : reachable) if (s.entity().getId() == targetId) return s;
        }
        return null;
    }

    /** Keeps the camera on that view until the click goes out. */
    private void aimFor(Seen target) {
        if (target == null || target.window() == null) return;
        float[] view = deflectView(target);
        MouseSim.aim(view[0], view[1], profile(), true);
    }

    /** Gives the view back: a look back when the turn ended by itself, a plain stop when something cut it short. */
    private void handBack(boolean blocked) {
        if (InputLock.heldByOther(this)) return; // never turn the camera under another module's hands
        if (!blocked && returnView.get() && mc.player != null) {
            MouseSim.returnTo(startYaw, startPitch, profile(), 0, this);
        } else {
            stopOwnTurn();
        }
    }

    private void stopOwnTurn() {
        if (MouseSim.active() && !MouseSim.returning()) MouseSim.stop();
    }

    private void enter(Stage next) {
        stage = next;
        stageTick = ticks;
    }

    /** Drops everything: no player, a new world, a death. */
    private void abort() {
        if (stage != Stage.IDLE && !InputLock.heldByOther(this)) stopOwnTurn();
        InputLock.release(this);
        resetIdle();
        anyThreat = false;
    }

    private void resetIdle() {
        stage = Stage.IDLE;
        stageTick = ticks;
        targetId = -1;
        clickVel = null;
        idleReason = null;
    }

    // =====================================================================================================
    // Watching the fireballs
    // =====================================================================================================

    /** Updates each fireball's observed motion and forgets the ones no longer there. */
    private void observe() {
        List<AbstractHurtingProjectile> found = mc.level.getEntitiesOfClass(AbstractHurtingProjectile.class,
                mc.player.getBoundingBox().inflate(TRACK_RANGE), e -> e.isPickable() && !e.isRemoved());
        for (AbstractHurtingProjectile e : found) {
            Track tr = tracks.computeIfAbsent(e.getId(), id -> new Track());
            Vec3 pos = e.getBoundingBox().getCenter();
            if (tr.last != null && tr.seenTick == ticks - 1) {
                Vec3 v = pos.subtract(tr.last);
                double speed = tr.vels.isEmpty() ? e.getDeltaMovement().length() : tr.vels.peekLast().length();
                if (v.length() > speed + CORRECTION_JUMP) {
                    tr.vels.clear(); // the server put it somewhere else: the motion before no longer leads here
                } else if (v.lengthSqr() > 1e-8) { // a tick it did not move tells nothing about its flight
                    tr.vels.addLast(v);
                    if (tr.vels.size() > HISTORY) tr.vels.removeFirst();
                }
            } else {
                tr.vels.clear();
            }
            tr.entity = e;
            tr.last = pos;
            tr.seenTick = ticks;
            if (tr.firstVel == null) {
                Vec3 v = velocity(tr);
                if (v.lengthSqr() > 1e-8) tr.firstVel = v;
            }
        }
        tracks.values().removeIf(tr -> tr.seenTick != ticks); // removed, exploded, or out of range
    }

    /** Forecasts every followed fireball and works out which ones threaten you, and when each is in reach. */
    private List<Seen> assess() {
        List<Seen> out = new ArrayList<>();
        anyThreat = false;
        Vec3 eye = mc.player.getEyePosition();
        double reach = mc.player.entityInteractionRange();
        for (Track tr : tracks.values()) {
            Vec3 vel = velocity(tr);
            if (vel.lengthSqr() < 1e-8) continue;
            // your own fireball jump or throw is not an incoming fireball, until an opponent sends it back at you;
            // the client keeps you as its owner then, so its turn round is what tells
            boolean own = tr.entity.getOwner() == mc.player;
            if (!tr.turnedBack && DeflectStages.ignoreOwn(own, tr.firstVel, vel)) continue;
            if (own) tr.turnedBack = true; // once sent back it stays a fireball coming at you, whichever way it turns
            FireballFlight.Model model = FireballFlight.fit(new ArrayList<>(tr.vels));
            Vec3[] path = FireballFlight.forecast(tr.last, vel, model, lookahead.intValue());
            DeflectMath.Threat threat = DeflectMath.threat(path, mc.player.getBoundingBox(),
                    firstBlockHit(path, tr.entity), dangerRadius.get());
            DeflectMath.Window window = null;
            if (threat != null) {
                anyThreat = true;
                // contact or a block on tick n means it last exists, and can be hit, on tick n - 1
                window = DeflectMath.reachWindow(path, eye, reach, Math.max(0, threat.impactTick() - 1));
            }
            out.add(new Seen(tr.entity, vel, path, threat, window));
        }
        return out;
    }

    /**
     * The first block the forecast runs into. The game tests blocks from the fireball's feet along its move, and on
     * a hit first moves it to the hit point and explodes there: that place (feet coordinates, as the game's position)
     * and the tick it happens on.
     */
    private DeflectMath.BlockHit firstBlockHit(Vec3[] path, Entity fireball) {
        for (int i = 0; i + 1 < path.length; i++) {
            Vec3 from = path[i].subtract(0, HALF_SIZE, 0), to = path[i + 1].subtract(0, HALF_SIZE, 0);
            HitResult r = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    fireball));
            if (r.getType() != HitResult.Type.MISS) return new DeflectMath.BlockHit(i + 1, r.getLocation());
        }
        return null;
    }

    private static Vec3 velocity(Track tr) {
        return tr.vels.isEmpty() ? tr.entity.getDeltaMovement() : tr.vels.peekLast();
    }

    /** The clicked fireball has turned round (its velocity over 90 degrees from the one at the click), or is ours. */
    private boolean deflected() {
        if (stage != Stage.HIT || clickVel == null) return false;
        Track tr = tracks.get(targetId);
        if (tr == null) return false;
        return velocity(tr).dot(clickVel) < 0 || (!clickOwned && tr.entity.getOwner() == mc.player);
    }

    /**
     * The view that sends the fireball back and keeps the click gate: the deflect line for the forecast tick the
     * view asked for now is used on, bent towards the pick box the fireball is in now only as far as needed, so a
     * fireball coming in from the side stays under the crosshair through the reach window.
     */
    private float[] deflectView(Seen s) {
        int lead = Math.max(0, Math.min(DeflectStages.aimTick(s.window()), s.path().length - 1));
        Vec3 want = DeflectMath.desiredDirection(s.path()[lead], s.vel(), throwerEye(s.entity()));
        return DeflectMath.aim(mc.player.getEyePosition(), s.path()[0], want, mc.player.entityInteractionRange());
    }

    /** The thrower's eyes, when Aim at thrower is on, they are someone else still in the world you see and visible. */
    private Vec3 throwerEye(AbstractHurtingProjectile fireball) {
        if (!aimAtThrower.get()) return null;
        Entity owner = fireball.getOwner();
        if (!(owner instanceof LivingEntity le) || le == mc.player || le.isRemoved() || le.level() != mc.level
                || !mc.player.hasLineOfSight(le)) {
            return null;
        }
        return le.getEyePosition();
    }

    // =====================================================================================================
    // Helpers
    // =====================================================================================================

    /** Why the hands are not free for a turn now, or null when they are. */
    private String blockedReason() {
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed()) return "screen open";
        if (Freecam.active() != null) return "freecam";
        if (BlockClutch.catching() || InputLock.heldByOther(this)) return "hands busy";
        if (mc.options.keyAttack.isUnbound()) return "attack key unbound"; // no click could go out: keep the camera
        return null;
    }

    /** Whether the game takes an attack click now: not while using an item, nor right after a swing at nothing. */
    private boolean handsReady() {
        if (mc.player.isUsingItem() || mc.player.isHandsBusy()) return false;
        return ((dev.erebus.client.mixin.MinecraftAccess) mc).erebus$missTime() <= 0;
    }

    /** The turn onto the fireball: prompt, as it starts at the last moment that still works. */
    private MouseSim.Profile profile() {
        return new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), 16f, 0.06f, 0f, 0f, 1e9f).promptly();
    }

    @Override
    public String suffix() {
        return switch (stage) {
            case IDLE -> idleReason;
            case TURN -> "turn";
            case HIT -> "hit";
            case BACK -> "back";
        };
    }
}
