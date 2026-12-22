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
import dev.erebus.client.util.Ping;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.AbstractWindCharge;
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.WindCharge;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Hits incoming fireballs back. Every tick each fireball near you is forecast from its own observed motion (servers
 * such as BedWars1058 launch them faster than vanilla), and one that will hit you, burst on something else close enough
 * for the blast to push you, or fly past within reach (Near misses) is met: the camera turns onto the line from the
 * fireball towards whoever threw it, and the attack key is clicked once the fireball is in reach under the crosshair
 * and the view the server applies the hit with (the one sent at the end of the previous tick) is on that line. A
 * player's hit sends a fireball along their look, so that line is where it goes.
 *
 * <p>The server is a few ticks ahead of the fireball you see, so a near miss is clicked as soon as it is in reach
 * under the crosshair, line or not, once waiting could make the click come too late ({@link DeflectStages#clickLead}).
 *
 * <p>The camera is only taken when the turn has to start for the fireball to be met in reach; one still far off,
 * one that never comes into reach (a blast 5 blocks short of you), one behind a wall, a near miss the turn would be
 * too late for, or one thrown by your own side leaves it alone. A screen, Block Clutch or another module's hands drop
 * the turn at once. Real input only: {@link MouseSim} for the camera, the game's attack key, the hands held with
 * {@link InputLock}. The stages themselves are {@link DeflectStages}.
 */
public final class FireballDeflect extends Module {
    /** Fireballs further away than this are not followed: none of them reaches you within the lookahead. */
    private static final double TRACK_RANGE = 64;
    /** Observed velocities kept per fireball for the fit. */
    private static final int HISTORY = 10;
    /** A server correction moves a fireball by more than its own speed plus this many blocks in one tick. */
    private static final double CORRECTION_JUMP = 2;
    /** How far a player's wind charge pushes: twice its explosion radius of 1.2, whatever the server's fireballs do. */
    private static final double WIND_CHARGE_REACH = 2.4;
    /** A fireball is not sent into anything this near your feet: at half of a power 3 blast's reach it pushes hard. */
    private static final double BOUNCE_CLEAR = 3;
    /** A wind charge flies on at the speed it was thrown with: a steady speed gives the fit nothing to go by. */
    private static final FireballFlight.Model WIND_CHARGE = new FireballFlight.Model(0, 1);

    private static FireballDeflect instance;

    private final BoolSetting nearMisses;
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
    /** What the clicked fireball was doing, null before a click. */
    private DeflectMath.Kind clickKind;
    /** Ticks your ping adds to the server's lead over what you see, read once a tick. */
    private int pingTicks;
    /** The view sent with the end of the previous tick: the server applies a click with this rotation. */
    private float sentYaw;
    private float sentPitch;
    private boolean sentValid;
    /** Where the player looked before the turn, for Return view. */
    private float startYaw;
    private float startPitch;
    /** Any fireball, near or far, is on course to hurt you: a hit or a blast, not one that only flies past. */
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
        /**
         * Who threw it, null while unknown, and whether they are on your side. Kept from when they were first seen: the
         * client forgets the thrower of a flying fireball once they die or go out of sight.
         */
        UUID thrower;
        boolean friends;
        /** You have clicked it: on its way out it is done with. */
        boolean clicked;
        final ArrayDeque<Vec3> vels = new ArrayDeque<>();
    }

    /**
     * One fireball forecast this tick, with its threat (null for none) and the ticks it can be hit on (null for none:
     * no threat, never in reach, or behind a wall all the while).
     */
    private record Seen(AbstractHurtingProjectile entity, Vec3 vel, Vec3[] path, DeflectMath.Threat threat,
                        DeflectMath.Window window, Vec3 thrower) {
    }

    public FireballDeflect() {
        super("Fireball Deflect", "Hits incoming fireballs back before they reach you, sent towards whoever threw "
                + "them, with a real camera turn and attack click.", Category.COMBAT);
        instance = this;
        group("Trigger");
        nearMisses = add(new BoolSetting("Near misses", "Also hit back fireballs that will burst close enough to "
                + "push you, or fly past within reach.", true));
        dangerRadius = add(new NumberSetting("Danger radius", "How far a fireball's blast reaches: one that bursts "
                + "within this many blocks of your feet counts. It is twice the explosion power: 6 for BedWars1058's "
                + "fireballs, 2 for a ghast's.", 6.0, 0.5, 8, 0.5).unit(" blocks").formerDefault(2, 3));
        dangerRadius.visibleWhen(nearMisses::get);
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

    /**
     * Whether a fireball on course to hurt you (a hit or a blast, not one that only flies past) is being tracked,
     * whether or not the camera has been taken for it.
     */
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
        pingTicks = DeflectStages.pingTicks(Ping.lowMs());
        observe();
        if (mc.player.isDeadOrDying() || mc.player.isSpectator()) {
            abort();
            return;
        }
        List<Seen> seen = assess();
        String blockedWhy = blockedReason();
        boolean blocked = blockedWhy != null;
        Seen target = blocked ? null : takeOver(seen);
        if (target == null) target = choose(seen);
        idleReason = null;
        if (stage == Stage.IDLE) {
            if (DeflectStages.step(Stage.IDLE, tick(target, blocked)).next() != Stage.TURN
                    || !InputLock.tryClaim(this)) {
                idleReason = anyThreat ? blockedWhy : null;
                return;
            }
            rememberView();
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
                clickKind = target.threat().kind();
                Track tr = tracks.get(target.entity().getId());
                if (tr != null) tr.clicked = true;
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
        float[] now = deflectView(target);
        boolean onLine = sentValid && DeflectStages.offLine(sentYaw, sentPitch, now[0], now[1]) <= tolerance.get();
        boolean crosshair = underCrosshair(target.entity());
        // the crosshair on it says it is in reach and in the clear, whatever the forecast's ideal view says
        boolean inReach = w.first() == 0 || crosshair;
        boolean sentSafe = sentValid && bouncesClear(target.entity(), serverPlace(target.path(), target.threat(), 0),
                DeflectMath.direction(sentYaw, sentPitch));
        int lead = DeflectStages.clickLead(target.threat().kind(), sentSafe, pingTicks);
        boolean lastChance = DeflectStages.lastUsefulTick(target.threat(), w, lead) <= 0;
        return new DeflectStages.Tick(true, inReach, onLine, crosshair, lastChance, blocked, deflected(), inStage);
    }

    /**
     * A direct hit that is due while the last click is still being seen to: it is turned to at once, with the hands
     * kept (or taken again). Null when there is none, or none may take over ({@link DeflectStages#directTakesOver}).
     */
    private Seen takeOver(List<Seen> seen) {
        if (!DeflectStages.directTakesOver(stage, clickKind)) return null;
        List<Seen> direct = new ArrayList<>();
        for (Seen s : seen) {
            boolean waitedFor = stage == Stage.HIT && s.entity().getId() == targetId;
            if (!waitedFor && s.threat() != null && s.threat().kind() == DeflectMath.Kind.DIRECT) direct.add(s);
        }
        Seen next = due(direct);
        if (next == null || !InputLock.tryClaim(this)) return null;
        // while the hit is waited for the view to go back to is still the one from before its turn
        if (stage == Stage.BACK) rememberView();
        clickVel = null;
        clickKind = null;
        enter(Stage.TURN);
        return next;
    }

    /** Notes the view to go back to: the current one, unless a look back of ours to an earlier one still runs. */
    private void rememberView() {
        if (MouseSim.returningFor(this)) return;
        startYaw = mc.player.getYRot();
        startPitch = mc.player.getXRot();
    }

    private static boolean underCrosshair(Entity fireball) {
        return mc.hitResult instanceof EntityHitResult e && e.getEntity() == fireball;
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
        Seen due = due(seen);
        if (due != null) return due;
        if (stage == Stage.TURN) { // already turning for it: arriving early is no reason to let go
            for (Seen s : seen) if (s.window() != null && s.entity().getId() == targetId) return s;
        }
        return null;
    }

    /** The most urgent of these the camera is needed for now, or null. */
    private Seen due(List<Seen> seen) {
        // only threats that come into reach in the clear count: one that never does can't be clicked, so it is no
        // reason to turn. Among those, only the ones the camera is needed for now are ranked: a fireball still far off
        // must not hide one that is in reach now.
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
        int onIt = -1;
        for (int k = 0; k < reachable.size(); k++) {
            float[] view = deflectView(reachable.get(k));
            turns[k] = Math.hypot(Mth.wrapDegrees(view[0] - mc.player.getYRot()), view[1] - mc.player.getXRot());
            if (underCrosshair(reachable.get(k).entity())) onIt = k;
        }
        int i = DeflectStages.dueIndex(threats, windows, turns, turnSpeed.lowFloat(),
                DeflectStages.leastLead(pingTicks), onIt);
        return i < 0 ? null : reachable.get(i);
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
        clickKind = null;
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
            Entity owner = e.getOwner();
            if (tr.thrower == null && owner != null) tr.thrower = owner.getUUID();
            // asked again while they are in sight: their team may show a moment later than they do
            if (owner instanceof Player p && p != mc.player && TriggerBot.spared(p)) tr.friends = true;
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
            boolean own = mc.player.getUUID().equals(tr.thrower);
            if (!tr.turnedBack && DeflectStages.ignoreOwn(own, tr.firstVel, vel)) continue;
            if (own) tr.turnedBack = true; // once sent back it stays a fireball coming at you, whichever way it turns
            FireballFlight.Model model = tr.entity instanceof AbstractWindCharge ? WIND_CHARGE
                    : FireballFlight.fit(new ArrayList<>(tr.vels));
            Vec3[] path = FireballFlight.forecast(tr.last, vel, model, lookahead.intValue());
            DeflectMath.Burst block = firstBlockHit(path, tr.entity);
            // your own side's counts as a hit only by the game's own test, until an opponent has sent it back
            boolean friends = DeflectStages.ignoreOwn(tr.friends, tr.firstVel, vel);
            AABB you = mc.player.getBoundingBox();
            DeflectMath.Threat threat = friends ? DeflectMath.directExact(path, you, block)
                    : DeflectMath.direct(path, you, block);
            if (threat == null && nearMisses.get()) threat = nearMiss(tr, vel, path, block, own);
            if (threat == null) {
                out.add(new Seen(tr.entity, vel, path, null, null, null));
                continue;
            }
            if (threat.kind() != DeflectMath.Kind.PASS) anyThreat = true;
            Seen s = new Seen(tr.entity, vel, path, threat, null, throwerEye(tr.entity));
            // the crosshair on it now is as clear as it gets, whatever is in front of the view that would be asked for
            DeflectMath.Window window = DeflectMath.clearTicks(
                    DeflectMath.reachWindow(path, eye, reach, threat.lastHitTick()),
                    t -> t == 0 && underCrosshair(s.entity()) || pickClear(eye, path[t], view(s, t, t), reach));
            out.add(new Seen(s.entity(), vel, path, threat, window, s.thrower()));
        }
        return out;
    }

    /** The blast or pass-by of a fireball that will not hit you itself, or null when it is to be left alone. */
    private DeflectMath.Threat nearMiss(Track tr, Vec3 vel, Vec3[] path, DeflectMath.Burst block, boolean own) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 before = tr.vels.isEmpty() ? null : tr.last.subtract(vel);
        if (!DeflectStages.nearMissCounts(own || tr.clicked, tr.friends, DeflectMath.leaving(path, before, eye),
                tr.firstVel, vel)) {
            return null;
        }
        return DeflectMath.nearMiss(path, before, mc.player.position(), eye,
                DeflectMath.firstBurst(path, block, othersInTheWay(path, tr.entity)), blastReach(tr.entity));
    }

    /** How far from your feet its blast still pushes you. */
    private double blastReach(Entity fireball) {
        return fireball instanceof WindCharge ? Math.min(WIND_CHARGE_REACH, dangerRadius.get()) : dangerRadius.get();
    }

    /**
     * The boxes of the entities the fireball can burst on: not you (a direct hit), not its thrower, whom it starts out
     * from, and no other projectile, as those will be somewhere else by then.
     */
    private List<AABB> othersInTheWay(Vec3[] path, AbstractHurtingProjectile fireball) {
        AABB around = new AABB(path[0], path[path.length - 1]).inflate(1);
        Entity owner = fireball.getOwner();
        List<AABB> out = new ArrayList<>();
        for (Entity e : mc.level.getEntities(fireball, around, e -> e != mc.player && e != owner && !e.noPhysics
                && !(e instanceof Projectile) && e.canBeHitByProjectile())) {
            out.add(e.getBoundingBox());
        }
        return out;
    }

    /**
     * Whether the crosshair could pick the fireball there looking along {@code dir}: no block outline, which is what
     * the game's own pick stops at, lies between the eye and the pick box.
     */
    private boolean pickClear(Vec3 eye, Vec3 fireballAt, Vec3 dir, double reach) {
        Vec3 to = DeflectMath.pickPoint(eye, fireballAt, dir, reach);
        return mc.level.clip(new ClipContext(eye, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player))
                .getType() == HitResult.Type.MISS;
    }

    /**
     * The first block the forecast runs into. The game tests blocks from the fireball's feet along its move, and on
     * a hit first moves it to the hit point and explodes there: that place (feet coordinates, as the game's position)
     * and the tick it happens on.
     */
    private DeflectMath.Burst firstBlockHit(Vec3[] path, Entity fireball) {
        for (int i = 0; i + 1 < path.length; i++) {
            Vec3 from = path[i].subtract(0, DeflectMath.HALF_SIZE, 0);
            Vec3 to = path[i + 1].subtract(0, DeflectMath.HALF_SIZE, 0);
            HitResult r = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    fireball));
            if (r.getType() != HitResult.Type.MISS) return new DeflectMath.Burst(i + 1, r.getLocation());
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
     * view asked for now is used on, bent towards the pick box of the tick it has to be under the crosshair on
     * ({@link DeflectStages#boxTick}).
     */
    private float[] deflectView(Seen s) {
        int lineTick = Math.max(0, Math.min(DeflectStages.aimTick(s.window()), s.path().length - 1));
        return DeflectMath.angles(view(s, lineTick, DeflectStages.boxTick(s.threat().kind(), s.window())));
    }

    /** The direction to look in, for the line of one forecast tick and the pick box of another. */
    private Vec3 view(Seen s, int lineTick, int boxTick) {
        Vec3 want = DeflectMath.desiredDirection(s.path()[lineTick], s.vel(), s.thrower());
        return DeflectMath.view(s.threat().kind(), mc.player.getEyePosition(), s.path()[boxTick], want,
                mc.player.entityInteractionRange(), serverPlace(s.path(), s.threat(), boxTick),
                (from, dir) -> bouncesClear(s.entity(), from, dir));
    }

    /** Where the server has the fireball when a click on forecast tick {@code tick} lands. */
    private Vec3 serverPlace(Vec3[] path, DeflectMath.Threat threat, int tick) {
        int there = Math.min(tick + DeflectStages.leastLead(pingTicks), threat.lastHitTick());
        return path[Math.max(0, Math.min(there, path.length - 1))];
    }

    /** Whether the fireball, sent off from there along {@code dir}, does not burst on a block right beside you. */
    private boolean bouncesClear(Entity fireball, Vec3 from, Vec3 dir) {
        Vec3 feet = mc.player.position(), start = from.subtract(0, DeflectMath.HALF_SIZE, 0);
        double near = Math.min(BOUNCE_CLEAR, blastReach(fireball));
        // past this length it is further off than that whichever way it went
        Vec3 end = start.add(dir.scale(near + start.distanceTo(feet)));
        HitResult r = mc.level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                fireball));
        return r.getType() == HitResult.Type.MISS || r.getLocation().distanceTo(feet) > near;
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
