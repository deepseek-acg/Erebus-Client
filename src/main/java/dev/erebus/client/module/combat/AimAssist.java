package dev.erebus.client.module.combat;

import dev.erebus.client.module.combat.teams.Teams;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.WorldRender;
import dev.erebus.client.module.combat.bow.ArrowFlight;
import dev.erebus.client.module.combat.bow.BowAim;
import dev.erebus.client.module.combat.bow.Futures;
import dev.erebus.client.module.combat.bow.Intercept;
import dev.erebus.client.module.combat.bow.LaunchTiming;
import dev.erebus.client.module.combat.bow.MotionTrack;
import dev.erebus.client.module.misc.bedwars.BedCover;
import dev.erebus.client.render.Projection;
import dev.erebus.client.render.Visuals;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.TextSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Helps your aim along: while you aim near an opponent, the view is pulled towards them. It never takes the mouse
 * over: the pull is extra mouse movement added to your own each frame (through your sensitivity, in whole mouse
 * counts, like everything else Erebus does with the camera), and it lets go when you flick away.
 *
 * <p>How hard it pulls: a base speed, plus a variable part that grows with how far the target is from your
 * crosshair, never more than the cap, eased in over a moment when it picks someone, and softened once the crosshair
 * is on them. Hand-like variation keeps it from looking mechanical: the speed drifts slowly with focus and comes in
 * short effort bursts, and the point it aims at sways on posture with small quick corrections inside the hitbox
 * (spread and smoothness adjustable). The pull itself is {@link AimPull}, which Silent Aura turns with too.
 */
public final class AimAssist extends Module {
    private static AimAssist instance;

    // targets
    private final NumberSetting range;
    private final NumberSetting fov;
    private final ModeSetting priority;
    private final BoolSetting mobs;
    private final TextSetting friends;
    private final BoolSetting ignoreTeam;
    private final BoolSetting ignoreInvisible;
    private final BoolSetting ignoreBots;
    private final BoolSetting ignoreCreative;
    private final BoolSetting ignoreNaked;
    private final BoolSetting throughWalls;
    private final BoolSetting sticky;
    private final NumberSetting switchDelay;
    /** Switch delay with the sub-tick jitter, rolled once per switch. */
    private final Jitter.Held switchRoll = new Jitter.Held();
    // aim
    private final ModeSetting aimAt;
    private final NumberSetting prediction;
    private final BoolSetting projectiles;
    private final NumberSetting projectileRange;
    private final NumberSetting habitTrust;
    private final BoolSetting showPaths;
    // speed
    private final NumberSetting baseSpeed;
    private final NumberSetting variableSpeed;
    private final NumberSetting speedCap;
    private final NumberSetting rampUp;
    private final NumberSetting onTarget;
    private final NumberSetting horizontal;
    private final NumberSetting vertical;
    // gaussian
    private final NumberSetting speedSigma;
    private final NumberSetting speedSmooth;
    private final NumberSetting pointSigma;
    private final NumberSetting pointSmooth;
    // activation
    private final BoolSetting weaponsOnly;
    private final BoolSetting attackHeld;
    private final BoolSetting needMouse;
    private final NumberSetting mouseThreshold;
    private final BoolSetting flickRelease;
    private final NumberSetting flickSpeed;
    private final BoolSetting pauseEating;
    // render
    private final BoolSetting showFov;

    /** The current target, picked each tick. */
    private LivingEntity target;
    private long switchedAt;
    /** After a flick away: this one isn't picked again until then. */
    private Entity released;
    private long releasedUntil;
    /** Why there's no target (shown in the module list). */
    private String why;

    // per frame
    private final AimPull pull = new AimPull();
    /** Ticks it stays off you after you looked away from a bed or its cover, and while left click is still down. */
    private static final int BED_GRACE = 4, BED_GRACE_MINING = 10;
    /** Ticks after which the block you look at is checked for a bed again. */
    private static final int BED_RECHECK = 10;
    /** The block last looked at, whether it belonged to a bed, and the last tick one did. */
    private BlockPos bedLook;
    private boolean bedMining, bedThere;
    private int bedLookAt, bedSeen = -1000;
    private NumberSetting tracking;
    private double userSpeed; // the player's own mouse speed, degrees per second, smoothed
    /** What the last frame aimed at, for the visuals. */
    private volatile Vec3 lastAim;
    private volatile boolean lastOnTarget;
    private volatile int lastFlight;
    /** Whether the last frame's projectile aim came from the bow prediction (and its paths are worth drawing). */
    private volatile boolean lastPredicted;

    /** Opponents' tracks, habits and futures for projectile aim. */
    private final BowAim bow = new BowAim(0.7);
    /** Client ticks since start, the clock {@link BowAim} counts in. */
    private int ticks;

    public AimAssist() {
        super("Aim Assist", "Helps you aim at nearby opponents without taking over your mouse.", Category.COMBAT);
        group("Targets");
        range = add(new NumberSetting("Range", "Maximum targeting distance for melee, in blocks.", 5.0, 1, 12, 0.1).unit(" blocks"));
        fov = add(new NumberSetting("FOV", "Only help with opponents inside this cone around your crosshair.",
                70, 5, 180, 1).unit("°"));
        priority = add(new ModeSetting("Priority", "Target choice when several opponents are in range.",
                "Crosshair", "Crosshair", "Distance", "Health"));
        mobs = add(new BoolSetting("Target mobs", "Also target hostile mobs.", false));
        friends = add(Friends.list(new TextSetting("Friends", "Player names to ignore, separated by commas.", "", 256)
                .personal()));
        ignoreTeam = add(new BoolSetting("Ignore teammates", "Skip your teammates. You can choose how teams are "
                + "recognized under Teams on the Client page.", true));
        ignoreInvisible = add(new BoolSetting("Ignore invisible", "Skip invisible players.", false));
        ignoreBots = add(new BoolSetting("Ignore bots", "Skip players not shown in the tab list, such as NPCs and bots.", true));
        ignoreCreative = add(new BoolSetting("Ignore creative", "Skip players in creative mode.", true));
        ignoreNaked = add(new BoolSetting("Ignore naked", "Skip players wearing no armor.", false));
        throughWalls = add(new BoolSetting("Through walls", "Also pull toward opponents behind blocks.", false));
        sticky = add(new BoolSetting("Sticky target", "Stay on the same target while they're around your crosshair "
                + "instead of switching.", true));
        switchDelay = add(new NumberSetting("Switch delay", "Minimum time between target switches.", 250, 0, 2000, 25).unit(" ms"));
        group("Aim");
        aimAt = add(new ModeSetting("Aim at", "Where on the target to aim.",
                "Nearest", "Nearest", "Head", "Chest", "Body", "Legs"));
        prediction = add(new NumberSetting("Prediction", "Lead moving targets by this many ticks.",
                1, 0, 6, 0.5).unit(" ticks"));
        projectiles = add(new BoolSetting("Projectile aim", "Aim bows, charged crossbows and thrown tridents to account for drop "
                + "and flight time.", true));
        projectileRange = add(new NumberSetting("Projectile range", "Maximum distance for projectile aim, in blocks.", 40, 5, 100, 1)
                .unit(" blocks").visibleWhen(projectiles::get));
        habitTrust = add(new NumberSetting("Habit trust", "How much an opponent's movement habits count when "
                + "predicting where they'll be.", 70, 0, 100, 5).unit("%")
                .visibleWhen(projectiles::get));
        showPaths = add(new BoolSetting("Show predicted paths", "Draw the opponent's likely movements during the shot, "
                + "fainter the less likely.", true).visibleWhen(projectiles::get));
        group("Speed");
        baseSpeed = add(new NumberSetting("Base speed", "Pull speed when your crosshair is on the target.", 30, 0, 300, 1)
                .unit("°/s"));
        variableSpeed = add(new NumberSetting("Variable speed", "Extra pull speed for each degree the target is away from your "
                + "crosshair.", 3, 0, 30, 0.1).unit("°/s per °"));
        speedCap = add(new NumberSetting("Speed cap", "Maximum pull speed.", 160, 5, 1000, 5).unit("°/s"));
        rampUp = add(new NumberSetting("Ramp up", "Time to ease in the pull after picking a target.", 200, 0,
                1500, 25).unit(" ms"));
        tracking = add(new NumberSetting("Tracking", "How well the aim follows a target that moves across your "
                + "screen.", 50, 0, 100, 5).unit("%"));
        onTarget = add(new NumberSetting("On-target strength", "Portion of the pull kept while your crosshair is on the target.",
                40, 0, 100, 5).unit("%"));
        horizontal = add(new NumberSetting("Horizontal", "Strength of horizontal pull.", 100, 0, 100, 5).unit("%"));
        vertical = add(new NumberSetting("Vertical", "Strength of vertical pull.", 50, 0, 100, 5).unit("%"));
        group("Randomness");
        speedSigma = add(new NumberSetting("Speed spread", "Random variation in pull speed, as a share of the speed. 0 keeps it "
                + "steady.", 25, 0, 100, 1).unit("%"));
        speedSmooth = add(new NumberSetting("Speed smoothness", "How slowly the pull speed changes.",
                180, 20, 2000, 10).unit(" ms"));
        pointSigma = add(new NumberSetting("Point spread", "Random spread of the aim point across the hitbox. 0 always aims at the "
                + "same spot.", 20, 0, 80, 1).unit("%"));
        pointSmooth = add(new NumberSetting("Point smoothness", "How slowly the aim point moves.", 450, 50, 3000, 10)
                .unit(" ms"));
        group("Activation");
        weaponsOnly = add(new BoolSetting("Weapons only", "Only work while holding a melee weapon, or a bow or crossbow with "
                + "projectile aim on.", true));
        attackHeld = add(new BoolSetting("Only while attacking", "Only work while you hold attack.", false));
        needMouse = add(new BoolSetting("Only while aiming", "Only work while you move the mouse yourself.", true));
        mouseThreshold = add(new NumberSetting("Mouse threshold", "Minimum mouse speed for help to start.", 4, 0, 60, 1)
                .unit("°/s").visibleWhen(needMouse::get));
        flickRelease = add(new BoolSetting("Flick to release", "A fast flick away from the target briefly releases it.", true));
        flickSpeed = add(new NumberSetting("Flick speed", "Minimum mouse speed for a flick to count.", 300, 60, 1500, 10).unit("°/s")
                .visibleWhen(flickRelease::get));
        pauseEating = add(new BoolSetting("Pause while eating", "Pause while eating, drinking or blocking.", true));
        group("Render");
        showFov = add(new BoolSetting("Show FOV", "Draw the FOV cone around your crosshair.", false));
        addVisuals("Draws brackets around the target, the aim point, a line from your crosshair, and a label with name, health and "
                + "distance. Turns green when your crosshair is on the target.");
        addTagSize();
        instance = this;
        advanced("Switch delay", "Prediction", "Projectile range", "Habit trust", "Show predicted paths",
                "Variable speed", "Speed cap", "Ramp up", "Tracking", "On-target strength", "Speed spread",
                "Speed smoothness", "Point spread", "Point smoothness", "Mouse threshold", "Flick speed");
    }

    @Override
    protected void onEnable() {
        target = null;
        why = null;
        pull.idle();
        bow.clear();
    }

    @Override
    protected void onDisable() {
        target = null;
        lastAim = null;
        info = null;
        bow.clear();
    }

    @Override
    public String suffix() {
        if (target == null) return why;
        String paused = pausedWhy; // set by the frame that last tried to pull
        return paused != null ? target.getName().getString() + " · " + paused : target.getName().getString();
    }

    // =====================================================================================================
    // Picking a target (each tick)
    // =====================================================================================================

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) {
            target = null;
            bow.clear(); // out of the world: its tracks must not outlive it
            return;
        }
        ticks++;
        learnHabits();
        atBed(); // also without a target, so whoever steps in front of the bed you mine finds it paused
        long now = System.currentTimeMillis();
        double reach = projectile() > 0 ? projectileRange.get() : range.get();
        // keep the current one while it's still fair game (a little beyond the cone, so it doesn't drop at the edge)
        if (target != null && (!valid(target, reach)
                || (sticky.get() ? Targets.angleTo(target) > fov.get() * 0.75 : false))) {
            target = null;
        }
        if (target != null && sticky.get()) {
            why = null;
            return;
        }
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        int inCone = 0;
        // players only (the usual case) is a short list; every loaded entity only when mobs count too
        Iterable<? extends Entity> pool = mobs.get() ? mc.level.entitiesForRendering() : mc.level.players();
        for (Entity e : pool) {
            if (!(e instanceof LivingEntity le) || e == mc.player) continue;
            if (!(le instanceof Player) && !(mobs.get() && le instanceof Enemy)) continue;
            if (le == released && now < releasedUntil) continue;
            double angle = Targets.angleTo(le);
            if (angle > fov.get() / 2) continue; // the cheap cone check first: valid() casts line-of-sight rays
            if (!valid(le, reach)) continue;
            inCone++;
            double score = switch (priority.get()) {
                case "Distance" -> mc.player.distanceTo(le);
                case "Health" -> le.getHealth() + le.getAbsorptionAmount();
                default -> angle;
            };
            if (score < bestScore) {
                bestScore = score;
                best = le;
            }
        }
        if (best != target && (target == null || now - switchedAt >= switchRoll.ms(switchDelay.get(), switchedAt))) {
            target = best;
            switchedAt = now;
            pull.restartRamp();
        }
        why = target != null ? null : inCone == 0 ? "nobody in the cone" : null;
    }

    /**
     * Feeds the bow prediction the nearest players in projectile range every tick while Projectile aim is on, whatever
     * is in hand: players fight with a sword or blocks and swap to the bow just before a shot, and a draw is too short
     * to learn how someone strafes. Only the learning runs here; the futures are rolled out only while drawing. The
     * current target is fed too when the cap leaves it out, so its track has no gaps.
     */
    private void learnHabits() {
        if (!projectiles.get()) return;
        bow.setTrust(habitTrust.get() / 100.0);
        double r = projectileRange.get();
        List<Player> others = new ArrayList<>();
        for (Player p : mc.level.players()) {
            if (p != mc.player && p.isAlive() && !p.isSpectator()) others.add(p);
        }
        List<Player> near = BowAim.nearest(others, p -> mc.player.distanceToSqr(p), r);
        if (target instanceof Player tp && others.contains(tp) && !near.contains(tp)
                && mc.player.distanceToSqr(tp) <= r * r) {
            near.add(tp);
        }
        bow.tick(near, ticks);
    }

    /** Whether this one may be helped towards at all (range, filters, line of sight). */
    private boolean valid(LivingEntity le, double reach) {
        if (!le.isAlive() || le.isDeadOrDying() || le.isRemoved() || le.isSpectator()) return false;
        if (mc.player.distanceTo(le) > reach) return false;
        if (le instanceof Player p) {
            if (Friends.is(p)) return false;
            if (ignoreCreative.get() && p.isCreative()) return false;
            if (ignoreBots.get() && mc.getConnection() != null && mc.getConnection().getPlayerInfo(p.getUUID()) == null) return false;
            if (ignoreTeam.get() && Teams.mate(p)) return false;
        }
        if (ignoreInvisible.get() && le.isInvisibleTo(mc.player)) return false;
        if (ignoreNaked.get() && Targets.naked(le)) return false;
        return throughWalls.get() || Targets.visible(le);
    }

    // =====================================================================================================
    // The pull (each frame, from the mouse handler)
    // =====================================================================================================

    /** Mouse counts to add this frame on top of the player's own ({@code userDx, userDy}), or null. */
    public static double[] frameDelta(double userDx, double userDy) {
        AimAssist m = instance;
        if (m == null || !m.isEnabled()) return null;
        return m.delta(userDx, userDy);
    }

    private double[] delta(double userDx, double userDy) {
        AimPull.Tuning tuning = tuning();
        double dt = pull.frame(tuning);
        if (dt <= 0) return null;
        double perCount = MouseSim.degreesPerCount();
        // the player's own movement, in degrees (the game flips inverted axes after this point)
        double ux = userDx * perCount * (mc.options.invertMouseX().get() ? -1 : 1);
        double uy = userDy * perCount * (mc.options.invertMouseY().get() ? -1 : 1);
        double frameUser = Math.hypot(ux, uy) / dt;
        userSpeed = frameUser > userSpeed ? frameUser : userSpeed + (frameUser - userSpeed) * (1 - Math.exp(-dt / 0.12));

        LivingEntity t = target;
        if (t == null || !allowed()) {
            lastAim = null;
            pull.idle();
            return null;
        }
        float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Vec3 eye = mc.player.getEyePosition(pt);
        pull.track(t, eye, pt, dt);
        // a projectile shot is led by its own flight time (BowAim, or straightLead's fallback): Prediction's lead on
        // top would count the target's motion twice
        double lead = projectiles.get() && projectileSpeed() > 0 ? 0 : prediction.get();
        Vec3 aim = pull.point(t, eye, pt, aimAt.get(), pointSigma.get() / 100.0, lead, false);
        float[] rot = rotationTo(eye, aim, t);
        if (rot == null) {
            lastAim = null;
            return null;
        }
        double dYaw = Mth.wrapDegrees(rot[0] - mc.player.getYRot());
        double dPitch = rot[1] - mc.player.getXRot();
        double dist = Math.hypot(dYaw, dPitch);
        boolean onIt = AimPull.onTarget(t, eye, mc.player.getViewVector(pt), pt, projectileRange.get() + 10);
        lastOnTarget = onIt;
        if (dist > fov.get() * 0.75 || dist < 1e-4) return null;
        // a quick flick away from them: let go for a moment
        if (flickRelease.get() && frameUser > flickSpeed.get() && (ux * dYaw + uy * dPitch) / (Math.hypot(ux, uy) * dist) < -0.5) {
            released = t;
            releasedUntil = System.currentTimeMillis() + 600;
            target = null;
            lastAim = null;
            return null;
        }
        if (needMouse.get() && userSpeed < mouseThreshold.get()) return null;
        double[] turn = pull.turn(dYaw, dPitch, onIt, dt, tuning);
        return turn == null ? null : pull.counts(turn[0], turn[1]);
    }

    /** This frame's pull settings. */
    private AimPull.Tuning tuning() {
        return new AimPull.Tuning(baseSpeed.get(), variableSpeed.get(), speedCap.get(), rampUp.get() / 1000.0,
                tracking.get() / 100.0, onTarget.get() / 100.0, horizontal.get() / 100.0, vertical.get() / 100.0,
                speedSigma.get() / 100.0, speedSmooth.get() / 1000.0, pointSigma.get() / 100.0,
                pointSmooth.get() / 1000.0);
    }

    /** Whether helping is allowed right now (hands free, right item, no screen...). */
    private boolean allowed() {
        pausedWhy = pauseReason();
        return pausedWhy == null;
    }

    /** Why the pull is held back this frame (for the module list), or null when it may pull. */
    private volatile String pausedWhy;

    /** Whether you are at a bed or its cover, or were a moment ago: a breaking block lets the crosshair through. */
    private boolean atBed() {
        boolean mining = mc.options.keyAttack.isDown();
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos at = hit.getBlockPos();
            // looked up once per block and again now and then, as this runs every frame
            if (!at.equals(bedLook) || mining != bedMining || ticks - bedLookAt >= BED_RECHECK) {
                bedLook = at.immutable();
                bedMining = mining;
                bedLookAt = ticks;
                bedThere = BedCover.covers(mc.level, at, mining);
            }
            if (bedThere) bedSeen = ticks;
        } else {
            bedLook = null;
        }
        return ticks - bedSeen <= (mining ? BED_GRACE_MINING : BED_GRACE);
    }

    private String pauseReason() {
        if (mc.player == null || mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed()) return "menu open";
        if (dev.erebus.client.module.render.Freecam.active() != null) return "freecam";
        if (MouseSim.active()) return "camera busy"; // another module is turning the camera
        // a sequence (Crystal Aura, Anchor Aura...) between its turns: pulling now drags the crosshair off the block
        // it is about to click, and its next stage has to turn back
        if (InputLock.heldByOther(this)) return InputLock.holderName() + " working";
        if (atBed()) return "at a bed"; // breaking or covering a bed comes first, whoever walks past
        // your button, not only the game's key: Auto Clicker lets go of that for a tick at every swing at nothing
        boolean attacking = mc.options.keyAttack.isDown() || InputSim.attackHeldPhysically();
        if (attackHeld.get() && !attacking) return "hold attack";
        int proj = projectile();
        if (weaponsOnly.get() && proj == 0 && !Targets.weapon(mc.player.getMainHandItem())) return "no weapon";
        if (pauseEating.get() && mc.player.isUsingItem() && proj == 0) return "using an item";
        return null;
    }

    /**
     * Yaw and pitch from {@code eye} to {@code aim}; with a projectile ready, the shot {@link BowAim} predicts meets
     * them (it replaces {@code aim}, whose own lead would count the target's motion twice). Null if a projectile
     * can't reach.
     */
    private float[] rotationTo(Vec3 eye, Vec3 aim, LivingEntity t) {
        double v0 = projectiles.get() ? projectileSpeed() : 0;
        lastFlight = 0;
        lastPredicted = false;
        if (v0 > 0) {
            Vec3 motion = shooterMotion();
            // the tick's eye, not this frame's: the solve is cached for the tick, and the arrow leaves from a tick
            // position anyway
            Intercept.Result r = bow.solve(t, mc.player.getEyePosition(), v0, motion, launchDelay());
            if (r != null) {
                lastPredicted = true;
                lastFlight = (int) Math.round(r.ticks());
                lastAim = new Vec3(r.aimX(), r.aimY(), r.aimZ());
                return new float[]{(float) r.yaw(), (float) r.pitch()};
            }
            return straightLead(eye, aim, t, v0, motion, launchDelay());
        }
        lastAim = aim;
        return AimPull.rotation(eye, aim);
    }

    /**
     * The shot that meets {@code aim} moved on by the target's last horizontal tick of movement for the flight time
     * plus the launch delay: for a target the prediction knows too little about yet, so a fresh one is still led.
     * Null if out of reach.
     */
    private float[] straightLead(Vec3 eye, Vec3 aim, LivingEntity t, double v0, Vec3 motion, int delay) {
        Vec3 vel = new Vec3(t.getX() - t.xo, 0, t.getZ() - t.zo);
        // the client glides a teleported body to its new spot over a few ticks (a third of the jump a tick); that
        // glide is not a velocity, whether the jump was long enough to read as one tick's teleport or not
        if (MotionTrack.teleported(vel.length(), 1) || bow.settling(t)) vel = Vec3.ZERO;
        Vec3 spawn = eye.subtract(0, 0.1, 0); // the arrow leaves 0.1 below the eye
        Vec3 at = aim;
        ArrowFlight.Shot shot = null;
        for (int i = 0; i < 3; i++) { // aim where they'll be when it arrives
            Vec3 d = at.subtract(spawn);
            shot = ArrowFlight.aim(d.x, d.y, d.z, v0, motion.x, motion.y, motion.z);
            if (shot == null) return null;
            at = LaunchTiming.straightAim(aim, vel, shot.ticks(), delay); // the shot leaves `delay` ticks late
        }
        lastFlight = (int) Math.round(shot.ticks());
        lastAim = at;
        return new float[]{(float) shot.yaw(), (float) shot.pitch()};
    }

    /** Our last tick of movement, which the game adds to the projectile: y only when airborne. */
    private Vec3 shooterMotion() {
        LocalPlayer p = mc.player;
        return new Vec3(p.getX() - p.xo, p.onGround() ? 0 : p.getY() - p.yo, p.getZ() - p.zo);
    }

    /** 1 for a drawn bow or loaded crossbow, 2 for a trident being thrown, 0 otherwise. */
    private int projectile() {
        if (!projectiles.get() || mc.player == null) return 0;
        if (usingBow()) return 1;
        if (usingTrident()) return 2;
        return charged(mc.player.getMainHandItem()) || charged(mc.player.getOffhandItem()) ? 1 : 0;
    }

    private static boolean charged(ItemStack s) {
        return s.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(s);
    }

    private boolean usingBow() {
        return mc.player.isUsingItem() && mc.player.getUseItem().getItem() instanceof BowItem;
    }

    private boolean usingTrident() {
        return mc.player.isUsingItem() && mc.player.getUseItem().is(Items.TRIDENT);
    }

    /** The launch delay of the projectile ready to fire, by how it fires (see {@link LaunchTiming}). */
    private int launchDelay() {
        return LaunchTiming.delay(usingBow() || usingTrident());
    }

    /** Launch speed of the projectile ready to fire, in blocks per tick, or 0. */
    private double projectileSpeed() {
        if (projectile() == 0) return 0;
        if (usingBow()) {
            double p = BowItem.getPowerForTime(mc.player.getTicksUsingItem()) * 3.0;
            return p < 0.3 ? 0 : p;
        }
        if (usingTrident()) return 2.5;
        return 3.15; // crossbow
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    @Override
    public void onRenderWorld(WorldRender ctx) {
        LivingEntity t = target;
        Vec3 aim = lastAim;
        if (!visuals() || t == null || aim == null) return;
        int c = lastOnTarget ? 0xFF4ADE80 : 0xFFF472B6;
        AABB box = AimPull.lerpedBox(t, ctx.partialTick());
        Visuals.brackets(box.inflate(0.08), c, 2f);
        Gizmos.point(aim, c, 9f).setAlwaysOnTop();
        Visuals.ring(new Vec3(box.getCenter().x, box.minY + 0.02, box.getCenter().z), (box.maxX - box.minX) * 0.85
                + 0.08 * Visuals.pulse(1.2), Visuals.fade(c, 0.8f), 1.6f, 28);
        if (lastFlight > 0) { // where the shot will meet them, from where they are now
            Gizmos.line(box.getCenter(), aim, Visuals.fade(c, 0.7f), 1.4f).setAlwaysOnTop();
        }
        if (showPaths.get() && lastPredicted) drawPaths(t, c);
    }

    /** Each predicted future's feet line, fainter the less likely (never invisible, so every story can be seen). */
    private void drawPaths(LivingEntity t, int c) {
        for (Futures.Path p : bow.paths(t)) {
            int pc = Visuals.fade(c, (float) (0.2 + 0.7 * p.weight()));
            Vec3 prev = null;
            for (int i = 0; i < p.x().length; i++) {
                Vec3 v = new Vec3(p.x()[i], p.y()[i] + 0.05, p.z()[i]); // lifted off the floor so it isn't hidden
                if (prev != null) Gizmos.line(prev, v, pc, 1.2f);
                prev = v;
            }
        }
    }

    @Override
    public void onRenderOverlay(dev.erebus.client.gui.Ui ui) {
        if (mc.player == null || mc.gui.hud.isHidden() || mc.gui.screen() != null) return;
        int cx = mc.getWindow().getGuiScaledWidth() / 2, cy = mc.getWindow().getGuiScaledHeight() / 2;
        if (showFov.get()) {
            float r = fovRadius(cx, cy);
            if (r > 0) dottedCircle(ui, cx, cy, r, target != null ? 0x99F472B6 : 0x66FFFFFF);
        }
        LivingEntity t = target;
        Vec3 aim = lastAim;
        if (!visuals() || t == null || aim == null) return;
        int c = lastOnTarget ? 0xFF4ADE80 : 0xFFF472B6;
        float[] p = Projection.toScreen(aim);
        if (p != null) {
            // a guide line from the crosshair to the aim point, fading towards the crosshair
            double len = Math.hypot(p[0] - cx, p[1] - cy);
            for (double d = 6; d < len - 3; d += 4) {
                double f = d / len;
                ui.rect((int) Math.round(cx + (p[0] - cx) * f), (int) Math.round(cy + (p[1] - cy) * f), 1, 1, Visuals.fade(c, (float) (0.25 + 0.6 * f)));
            }
            ui.rect(Math.round(p[0]) - 1, Math.round(p[1]) - 1, 3, 3, c);
        }
        AABB box = t.getBoundingBox();
        String detail = String.format(Locale.ROOT, "%.1f HP · %.1fm", t.getHealth() + t.getAbsorptionAmount(), mc.player.distanceTo(t))
                + (lastFlight > 0 ? " · " + lastFlight + "t flight" : "");
        Visuals.label(ui, new Vec3(box.getCenter().x, box.maxY + 0.45, box.getCenter().z), Icon.TARGET, t.getName().getString(), detail, c);
    }

    /** The FOV cone's radius on screen, worked out by projecting a point at its edge. */
    private float fovRadius(int cx, int cy) {
        var cam = mc.gameRenderer.mainCamera();
        Vec3 dir = Vec3.directionFromRotation(cam.xRot(), cam.yRot() + (float) (fov.get() / 2));
        if (fov.get() >= 170) return -1;
        float[] p = Projection.toScreen(cam.position().add(dir.scale(16)));
        if (p == null) return -1;
        return (float) Math.hypot(p[0] - cx, p[1] - cy);
    }

    private static void dottedCircle(dev.erebus.client.gui.Ui ui, int cx, int cy, float r, int color) {
        int n = Math.max(24, (int) (r * 2 * Math.PI / 4));
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            ui.rect((int) Math.round(cx + Math.cos(a) * r), (int) Math.round(cy + Math.sin(a) * r), 1, 1, color);
        }
    }
}
