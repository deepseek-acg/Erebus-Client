package dev.erebus.client.module.movement;

import dev.erebus.client.Erebus;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.map.ElytraPlan;
import dev.erebus.client.map.MapStore;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.WorldRender;
import dev.erebus.client.module.movement.elytra.AltitudeControl;
import dev.erebus.client.module.movement.elytra.AreaSweep;
import dev.erebus.client.module.movement.elytra.FlightModel;
import dev.erebus.client.module.movement.elytra.ProgressWatch;
import dev.erebus.client.module.movement.elytra.Route;
import dev.erebus.client.module.movement.elytra.RouteFollower;
import dev.erebus.client.module.movement.elytra.SmoothAim;
import dev.erebus.client.module.world.MapModule;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Flies an elytra to the goal, around the area or along the path planned on the full map (M): the map's Route tab
 * and right-click menu draw the plan, and this reads it back per server and dimension.
 *
 * <p>It points the nose where the route goes, eases the aim there instead of snapping it (so a heading that moves a
 * little at a time becomes one smooth turn), turns the camera through the game's own mouse handling (so turns go
 * through your sensitivity, a little bowed, never faster than the turn speed), and fires fireworks from your hotbar
 * to keep the speed up. It never writes your rotation directly.
 */
public final class ElytraFly extends Module {
    private static final String GOAL = "Goal";
    private static final String PATH = "Path";
    private static final String AREA = "Area";
    /** Minecraft runs 20 ticks a second; the aim's smoothing is advanced by this much every tick. */
    private static final double TICK_SECONDS = 0.05;
    /** What {@link #rocketSlot()} returns for a firework in the off hand: used without changing the hotbar. */
    private static final int OFFHAND = -2;

    private final ModeSetting mode;
    private final ModeSetting lanesAlong;
    private final NumberSetting laneSpacing;
    private final NumberSetting clearance;
    private final BoolSetting followTerrain;
    private final NumberSetting lookahead;
    private final NumberSetting arriveWithin;
    private final BoolSetting repeat;
    private final BoolSetting landAtEnd;
    private final BoolSetting takeOff;
    private final NumberSetting glideTrim;
    private final NumberSetting maxPitch;
    private final BoolSetting rockets;
    private final NumberSetting rocketBelow;
    private final BoolSetting rocketClimb;
    private final NumberSetting rocketEvery;
    private final NumberSetting turnSpeed;
    private final NumberSetting smoothing;
    private final NumberSetting curve;
    private final BoolSetting stopOnMouse;

    /** The view it is turning to: the plan's heading and pitch, eased into rather than snapped to each tick. */
    private final SmoothAim aim = new SmoothAim();

    private RouteFollower follower;
    private ElytraPlan.Point goal;
    private boolean started;
    private boolean landing;
    private boolean planDirty = true;
    private int tick;
    private int nextJump;
    private int jumpUpAt;
    private int nextRocket;
    /** The hotbar slot a rocket was drawn from, and the one that was held before, to put it back afterwards. */
    private int switchedFrom = -1, switchedTo = -1;
    private String planDim;
    private String lastMode;
    private boolean warnedTakeoff;
    private float lastYaw = Float.NaN;
    private float lastPitch;
    private Vec3 steerPoint;
    /** Stops a flight that has stopped getting anywhere, counting only time spent flying the route. */
    private final ProgressWatch watchdog = new ProgressWatch(1.5, 400);
    /** The route's points in the world, rebuilt only when the route changes. */
    private Route drawnRoute;
    private List<Vec3> drawnNodes;
    /** Holds the height by keeping speed, rather than pointing at it. */
    private final AltitudeControl altitude = new AltitudeControl();
    /** Whether it has actually glided yet: a takeoff that never leaves the ground isn't a landing. */
    private boolean flew;
    /** The world the flight began in: the plan is in its coordinates, so another one ends the flight. */
    private Level flightLevel;
    /** The tick a rocket was last fired, until it shows up pushing the player; -1 when none is on its way. */
    private int firedAt = -1;
    /** The elytra is about to wear out: the flight is coming down where it is instead of falling out of the sky. */
    private boolean wornDown;

    public ElytraFly() {
        super("Elytra Fly", "Flies your elytra to a goal, around an area or along a path drawn on the map, keeping a "
                + "height over the ground by keeping the speed up with fireworks from your hotbar or off hand, so a "
                + "climb never spends more than it can afford and stalls into the ground, and easing the view there in "
                + "one smooth turn. Plan the route on the full map (M): its Route tab draws the goal, the "
                + "path and the area, and a click on the map adds to whichever you picked.", Category.MOVEMENT);

        group("Flight plan");
        mode = add(new ModeSetting("Fly to", "What to fly. Goal: the goal set on the map. Path: the line drawn on the map, in "
                + "order. Area: back and forth over the two corners marked on the map.", GOAL, GOAL, PATH, AREA));
        lanesAlong = add(new ModeSetting("Area lanes", "Which way the lanes run over the area. East-west steps north-south; "
                + "north-south steps east-west. The sweep starts at the corner nearest you.", "East-west", "East-west",
                "North-south").visibleWhen(() -> mode.is(AREA)));
        laneSpacing = add(new NumberSetting("Lane spacing", "How far apart the lanes are. Wider covers the area quicker and "
                + "misses more between lanes; 8 or less is a proper search.", 32, 4, 128, 4).unit(" blocks")
                .visibleWhen(() -> mode.is(AREA)));

        group("How it flies");
        clearance = add(new NumberSetting("Height above the map", "How high above the ground the map recorded on the route "
                + "it flies. Higher clears hills and trees; lower is harder to see coming.", 24, 2, 200, 2).unit(" blocks"));
        followTerrain = add(new BoolSetting("Over the hills", "Raises the flight over ground that rises ahead, as far as the "
                + "loaded chunks show, so a hill doesn't end the trip.", true));
        lookahead = add(new NumberSetting("Look ahead", "How far along the route it aims, instead of at the next point: higher "
                + "rounds corners off smoothly, lower hugs the line.", 24, 2, 128, 2).unit(" blocks"));
        arriveWithin = add(new NumberSetting("Arrive within", "How close to the end counts as arrived.", 6, 1, 64, 1)
                .unit(" blocks"));
        repeat = add(new BoolSetting("Go round again", "Start the route again when it ends: the area is swept again from the "
                + "first lane, the path is flown again from its first point.", false).visibleWhen(() -> !mode.is(GOAL)));
        landAtEnd = add(new BoolSetting("Land at the end", "On arrival, come down and land where the route ends instead of "
                + "stopping in the air with the camera back in your hands.", true));
        takeOff = add(new BoolSetting("Take off for me", "Jump twice for you (once on the ground, once in the air) to start "
                + "gliding. Off: it waits until you're gliding yourself.", true));
        glideTrim = add(new NumberSetting("Glide trim", "Nose down (+) or up (-) a little on top of the aim: down trades "
                + "height for speed, up trades speed for height.", 0, -10, 10, 1).unit("°"));
        maxPitch = add(new NumberSetting("Max pitch", "The steepest it points the nose, up or down.", 40, 10, 80, 5)
                .unit("°"));

        group("Rockets");
        rockets = add(new BoolSetting("Use fireworks", "Use firework rockets from your hotbar to keep the speed up and to "
                + "climb. Off: pure gliding, which always loses height.", true));
        rocketBelow = add(new NumberSetting("Rocket under", "Fire a rocket when the speed drops under this. A level glide "
                + "settles near 30 m/s but sinks 3 blocks a second, so holding the height costs speed; a rocket pulls "
                + "it back up to about 33.", 22, 5, 40, 1).unit(" m/s")
                .visibleWhen(rockets::get));
        rocketClimb = add(new BoolSetting("Rocket to climb", "Also fire while it still has height to gain, even if the speed "
                + "is fine.", true).visibleWhen(rockets::get));
        rocketEvery = add(new NumberSetting("At most every", "Never fire rockets closer together than this, so a stack lasts "
                + "and the boosts don't stack into one shove.", 10, 2, 100, 1).unit(" ticks").visibleWhen(rockets::get));

        group("Camera");
        turnSpeed = add(new NumberSetting("Turn speed", "The fastest the camera turns, in degrees per second. Lower turns "
                + "like a hand, higher like a reflex.", 480, 60, 1080, 20).unit("°/s"));
        smoothing = add(new NumberSetting("Smoothing", "How quickly the view settles onto where it wants to look: lower "
                + "glides in and feels heavier, higher follows the line closely. The aim itself is eased, so a new "
                + "heading bends the turn instead of starting a fresh one.", 12, 2, 30, 1));
        curve = add(new NumberSetting("Curve", "How far a turn bows sideways before it settles on the line, instead of "
                + "going straight there.", 0.08, 0, 0.4, 0.02));

        group("You're in charge");
        stopOnMouse = add(new BoolSetting("Moving the mouse takes over", "A flick of your own mouse stops the flight and "
                + "gives you the camera. Off: it keeps flying through your movement.", true));

        addVisuals("Draw the planned route and the point it is aiming at in the world.");
    }

    public static ElytraFly get() {
        return Erebus.modules().get(ElytraFly.class);
    }

    /**
     * Starts flying the map's plan for this tool (the Route tab's fly button and the map's right-click menu use it).
     * False when there is nothing to fly.
     */
    public static boolean fly(ElytraPlan.Tool tool) {
        ElytraFly m = get();
        if (m == null || mc.player == null || tool == null) return false;
        boolean planned = switch (tool) {
            case GOAL -> ElytraPlan.goal() != null;
            case PATH -> ElytraPlan.path().size() >= 2;
            case AREA -> ElytraPlan.area().size() >= 2;
        };
        if (!planned) return false;
        m.mode.set(switch (tool) {
            case GOAL -> GOAL;
            case PATH -> PATH;
            case AREA -> AREA;
        });
        m.lastMode = m.mode.get();
        if (m.isEnabled()) m.restart();
        else m.setEnabled(true);
        return m.isEnabled();
    }

    /** The plan the module is set to fly. */
    public static ElytraPlan.Tool plannedTool() {
        ElytraFly m = get();
        if (m == null || m.mode.is(GOAL)) return ElytraPlan.Tool.GOAL;
        return m.mode.is(PATH) ? ElytraPlan.Tool.PATH : ElytraPlan.Tool.AREA;
    }

    /** How far apart the lanes of an area sweep are, for the map's preview. */
    public double laneSpacing() {
        return laneSpacing.get();
    }

    /** Whether the area's lanes run east-west, for the map's preview. */
    public boolean lanesAlongX() {
        return lanesAlong.is("East-west");
    }

    @Override
    public String warning() {
        return DEVELOPMENT_NOTE;
    }

    @Override
    public List<Action> actions() {
        return List.of(
                new Action("Open map", MapModule::openFullMap),
                new Action("Fly the plan", () -> {
                    if (!fly(plannedTool())) chat("There is nothing on the map to fly yet. Open it (M) and draw a goal, a path or an area.");
                }),
                new Action("Clear the plan", () -> {
                    ElytraPlan.clearAll();
                    chat("Cleared the elytra plan for this world and dimension.");
                }));
    }

    // ------------------------------------------------------------------------------------------------ lifecycle

    @Override
    public String modernOnly() {
        return "A 1.8 server has no elytra: there is nothing to fly with.";
    }

    @Override
    protected void onEnable() {
        if (mc.player == null || mc.level == null) {
            setEnabled(false);
            return;
        }
        String problem = elytraProblem();
        if (problem != null) {
            chat("Elytra Fly: " + problem + ".");
            setEnabled(false);
            return;
        }
        InputLock.tryClaim(this); // someone else has the hands: each tick tries again
        restart();
    }

    @Override
    protected void onDisable() {
        InputLock.release(this);
        if (!Float.isNaN(lastYaw) && MouseSim.active() && MouseSim.aimingAt(lastYaw, lastPitch)) MouseSim.stop();
        restoreSlot(); // a rocket changed the hotbar: put back what the player was holding
        if (jumpUpAt > 0 && mc.options != null) {
            jumpUpAt = 0;
            mc.options.keyJump.setDown(InputSim.heldPhysically(mc.options.keyJump));
        }
        started = false;
        landing = false;
        follower = null;
        goal = null;
        info = null;
        steerPoint = null;
        lastYaw = Float.NaN;
        warnedTakeoff = false;
        flew = false;
        wornDown = false;
        firedAt = -1;
        flightLevel = null;
        altitude.reset();
        aim.reset();
    }

    private void restart() {
        started = false;
        landing = false;
        follower = null;
        goal = null;
        tick = 0;
        nextJump = 0;
        jumpUpAt = 0;
        nextRocket = 0;
        planDim = null;
        restoreSlot(); // a restart mid-flight (Fly it again) still hands back the hotbar
        info = null;
        steerPoint = null;
        warnedTakeoff = false;
        lastYaw = Float.NaN;
        aim.reset();
        watchdog.reset();
        altitude.reset();
        flew = false;
        wornDown = false;
        firedAt = -1;
        flightLevel = mc.level;
        drawnRoute = null;
        drawnNodes = null;
        planDirty = true;
    }

    /** Puts back the slot the player was holding before a rocket, unless they picked another one themselves. */
    private void restoreSlot() {
        if (switchedTo >= 0 && switchedFrom >= 0 && switchedTo != switchedFrom && mc.player != null
                && InputSim.selectedSlot() == switchedTo) {
            // turning it off from the dashboard is the usual way, and selectSlot won't work in a screen
            if (mc.screen != null) mc.player.getInventory().setSelectedSlot(switchedFrom);
            else InputSim.selectSlot(switchedFrom);
        }
        switchedFrom = switchedTo = -1;
    }

    // ------------------------------------------------------------------------------------------------ tick

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) return;
        tick++;
        watchdog.tick();
        releaseJump();
        if (mc.player.isSpectator() || mc.player.isDeadOrDying()) {
            setEnabled(false);
            return;
        }
        if (mc.level != flightLevel) {
            // another dimension or server: the plan was in the old world's coordinates, and the flight's state (that it
            // glided, the hotbar slot it changed) belongs to it, so carrying on would take off on a plan never asked for
            chat("Elytra Fly: the world changed, so the flight stopped.");
            setEnabled(false);
            return;
        }
        if (mc.player.isPassenger() || mc.player.isInWater()) {
            // the flight is over (or can't start): let go of the hands and say why, rather than blocking them forever
            InputLock.release(this);
            watchdog.reset();
            show(mc.player.isPassenger() ? "in a vehicle" : "in water · turn Elytra Fly off");
            return;
        }
        if (!InputLock.tryClaim(this)) {
            watchdog.reset(); // waiting on another module isn't the flight getting nowhere
            show("waiting: " + InputLock.holderName());
            return;
        }
        if (mc.screen != null) {
            watchdog.reset();
            show("paused");
            return;
        }
        String problem = elytraProblem();
        if (problem != null) {
            chat("Elytra Fly: " + problem + ".");
            setEnabled(false);
            return;
        }
        if (!MapStore.ready()) {
            chat("Elytra Fly needs the Map module for its plan: turn it on in the dashboard (World > Map).");
            setEnabled(false);
            return;
        }

        String dim = MapStore.server() + "|" + MapStore.dimension();
        if (!dim.equals(planDim)) {
            planDim = dim;
            planDirty = true;
        }
        if (!mode.get().equals(lastMode)) {
            lastMode = mode.get();
            planDirty = true;
        }
        if (!started || planDirty) {
            if (!loadPlan()) return;
        }

        if (mc.player.getAbilities().flying) {
            watchdog.reset();
            show("turn off creative flight");
            return;
        }
        // a flick just before turning the module on isn't a takeover: give the camera a moment to settle
        if (tick > 10 && stopOnMouse.get() && MouseSim.userMoved(8, 300)) {
            chat("You took the camera: flight stopped.");
            setEnabled(false);
            return;
        }
        if (mc.player.isFallFlying() && !flew) { // a glide has started: hold the height from here
            flew = true;
            altitude.reset();
        }
        if (!mc.player.isFallFlying() && !landing) takeOff();
        steer();
    }

    /** Hands the jump key back after a press this module made. */
    private void releaseJump() {
        if (jumpUpAt == 0 || tick < jumpUpAt) return;
        jumpUpAt = 0;
        mc.options.keyJump.setDown(InputSim.heldPhysically(mc.options.keyJump));
    }

    /** Jumps twice, a few ticks apart, until the elytra is out. */
    private void takeOff() {
        if (!takeOff.get()) return;
        if (tick < nextJump || InputSim.heldPhysically(mc.options.keyJump)) return;
        mc.options.keyJump.setDown(true);
        jumpUpAt = tick + 1;
        // with creative flight allowed, a second press within 7 ticks toggles flying instead of opening the elytra
        // (LocalPlayer.java:811-822; Player.aiStep counts the timer down after it is set): the 7th tick is the first
        // safe one, and a jump is still in the air then (it lands about 11 ticks after leaving the ground)
        boolean mayFly = mc.player.getAbilities().mayfly;
        nextJump = tick + (mc.player.onGround() ? (mayFly ? 7 : 4) : 10);
        if (!warnedTakeoff && tick > 100 && !mc.player.onGround()) {
            warnedTakeoff = true;
            chat("Couldn't start gliding: jump twice in the air, from the ground, with a working elytra on.");
        }
    }

    /** Loads the plan for the current mode; false (with a message) when there is nothing to fly. */
    private boolean loadPlan() {
        planDirty = false;
        started = false;
        landing = false;
        follower = null;
        goal = null;
        watchdog.reset();
        if (mode.is(GOAL)) {
            goal = ElytraPlan.goal();
            if (goal == null) {
                return nothing("No goal on the map. Open it (M), right-click where you want to go and choose Set elytra goal.");
            }
        } else if (mode.is(PATH)) {
            List<ElytraPlan.Point> points = ElytraPlan.path();
            if (points.size() < 2) {
                return nothing("No path on the map. Open it (M), pick Path in the Route tab and click the map to draw one.");
            }
            List<Route.Node> nodes = new ArrayList<>(points.size());
            for (ElytraPlan.Point p : points) nodes.add(new Route.Node(p.x(), p.y(), p.z()));
            follower = new RouteFollower(new Route(nodes).resampled(Math.max(2, lookahead.get() / 3)));
        } else {
            List<ElytraPlan.Point> corners = ElytraPlan.area();
            if (corners.size() < 2) {
                return nothing("No area marked on the map. Open it (M), pick Area in the Route tab and click its two corners.");
            }
            ElytraPlan.Point a = corners.get(0), b = corners.get(1);
            boolean alongX = lanesAlong.is("East-west");
            Route route = AreaSweep.rectangle(a.x(), a.z(), b.x(), b.z(), laneSpacing.get(),
                    alongX ? AreaSweep.Axis.ALONG_X : AreaSweep.Axis.ALONG_Z, (a.y() + b.y()) / 2,
                    mc.player.getX(), mc.player.getZ());
            follower = new RouteFollower(route);
        }
        started = true;
        return true;
    }

    private boolean nothing(String message) {
        chat(message);
        setEnabled(false);
        return false;
    }

    // ------------------------------------------------------------------------------------------------ steering

    /** Aims along the plan, fires rockets, and lands or stops at the end. */
    private void steer() {
        double px = mc.player.getX(), py = mc.player.getY(), pz = mc.player.getZ();
        double steerX, steerY, steerZ, remaining;
        boolean atEnd;
        // the setting is hidden for a goal, but keeps whatever it was set to for a path: it must not change a goal's
        // landing (no approach slope, then circling the goal too high to land)
        boolean looping = repeat.get() && !mode.is(GOAL);
        if (mode.is(GOAL)) {
            steerX = goal.x();
            steerY = goal.y();
            steerZ = goal.z();
            remaining = Math.hypot(steerX - px, steerZ - pz);
            atEnd = remaining <= arriveWithin.get();
        } else {
            // how close a node has to be to count as reached, tied to the aim distance rather than to Arrive within:
            // where a trip ends must never change how tightly the line is followed
            double advance = Math.max(2, Math.min(6, lookahead.get() * 0.2));
            double[] p = follower.steer3(px, pz, advance, lookahead.get());
            steerX = p[0];
            steerY = p[1];
            steerZ = p[2];
            remaining = follower.remaining(px, pz);
            atEnd = follower.finished(px, pz, arriveWithin.get());
        }

        if (atEnd && looping && follower != null && !landing) {
            follower.reset();
            watchdog.reset();
            atEnd = false;
            remaining = follower.remaining(px, pz);
        }

        // only while actually flying the route: walking to its start, taking off or sitting in a screen can hold the
        // distance still for a long time without anything being wrong
        // past the route's end the projection is pinned at the end, so a route already finished can't be a stall
        boolean onRoute = mode.is(GOAL) || (follower.progress(px, pz) > 0.001 && remaining > 1);
        if (mc.player.isFallFlying() && !landing && onRoute) {
            if (watchdog.stuck(remaining)) {
                chat("Elytra Fly: not getting any closer after 20 seconds, so it stopped. The route may be blocked.");
                setEnabled(false);
                return;
            }
        } else {
            watchdog.reset();
        }

        if (flew && !landing && !mc.player.isFallFlying() && mc.player.onGround()) {
            chat(wornDown ? "Landed: your elytra is nearly worn out. Mend or swap it, then turn Elytra Fly on again."
                    : hasRockets() ? "Landed before the end: the way there may be blocked."
                    : "Landed before the end: without fireworks an elytra can only glide down.");
            setEnabled(false);
            return;
        }

        double endX = goal != null ? goal.x() : follower.route().nodes().getLast().x();
        double endZ = goal != null ? goal.z() : follower.route().nodes().getLast().z();
        // the world knows the ground at the end better than a click made half a world away does
        double endGround = loaded(endX, endZ) ? groundAt(endX, endZ)
                : goal != null ? goal.y() : follower.route().nodes().getLast().y();

        if (atEnd && !landing) {
            if (!landAtEnd.get()) {
                arrive();
                return;
            }
            // still high over the end (a wide Arrive within): fly the slope down instead of diving at it from here
            if (py - endGround < 6 || remaining < 3) {
                landing = true;
                altitude.reset();
            } else {
                atEnd = false;
            }
        }

        double dx = steerX - px, dz = steerZ - pz;
        double horizontal = Math.hypot(dx, dz);
        double ground = groundAt(steerX, steerZ);
        double here = groundAt(px, pz);
        if (!wornDown && !landing && mc.player.isFallFlying()
                && glideSecondsLeft() <= 20 + Math.max(0, py - here) / 3) {
            // the glide stops for good one use before the elytra breaks (LivingEntity.canGlideUsing, nextDamageWillBreak),
            // and that would drop the player from the full height: come down while there is time, along the route,
            // instead of falling out of the sky. A nose-down glide turns most of the height into speed and sinks only
            // about 5 blocks a second (updateFallFlyingMovement), so allow 3, and the flare at the bottom
            wornDown = true;
            altitude.reset();
            chat("Elytra Fly: your elytra is nearly worn out, so it is coming down here.");
        }
        boolean approaching = !landing && !wornDown && landAtEnd.get() && !looping
                && remaining < AltitudeControl.approachStart(clearance.get());
        double targetY = steerY + clearance.get();
        // come in on a glide slope instead of arriving at the height and diving at the end
        if (approaching) targetY = Math.min(targetY, AltitudeControl.approachHeight(clearance.get(), endGround, remaining));
        if (wornDown && !landing) targetY = here + 1; // down onto the ground under it
        // the slope still has to clear the ground it comes down onto, so its floor is a low one, not the full lift; a
        // worn elytra only has to clear the next rise, as it is setting down anywhere
        double liftClear = wornDown ? 2 : approaching ? 6 : clearance.get() * 0.5;
        // plan the height from the ground further ahead than the aim point: at 30 m/s a hill 24 blocks out is already
        // too close to climb over, and the aim point is only about a second away. Coming down on a worn elytra only
        // the next stretch matters: a hill further on is not one it will reach
        double reach = wornDown ? 48 : 160;
        double highestAhead = follower != null && !wornDown ? follower.highestAhead(reach) : Double.NEGATIVE_INFINITY;
        if (loaded(px, pz)) {
            double ux = dx / Math.max(1e-3, horizontal), uz = dz / Math.max(1e-3, horizontal);
            for (double d = lookahead.get(); d <= reach && d < Math.max(32, remaining); d += lookahead.get()) {
                double sx = px + ux * d, sz = pz + uz * d;
                if (loaded(sx, sz)) highestAhead = Math.max(highestAhead, groundAt(sx, sz));
            }
            if (approaching) highestAhead = Math.max(highestAhead, here); // a rise right under it
        }
        if ((followTerrain.get() || approaching || wornDown) && highestAhead > Double.NEGATIVE_INFINITY) {
            targetY = Math.max(targetY, highestAhead + liftClear);
        }
        // the map's height can be stale or unknown (a click in a chunk that wasn't loaded): never aim at the ground
        if (!landing && !approaching && !wornDown && loaded(px, pz)) {
            targetY = Math.max(targetY, here + Math.max(6, clearance.get() * 0.5));
        }
        if (mc.level.dimensionType().hasCeiling()) {
            // the Nether's bedrock roof starts around y=120: with the route under it, keep the flight under it too
            targetY = Math.min(targetY, Math.max(116, steerY + 4));
        }
        double speed = mc.player.getDeltaMovement().horizontalDistance() * 20;
        double climb = mc.player.getDeltaMovement().y * 20;
        float goalYaw = FlightModel.yawTo(dx, dz);
        double goalPitch;
        if (landing) {
            goalPitch = horizontal < 8 && py - ground < 3 ? 0 : FlightModel.pitchFor(ground + 0.5 - py, horizontal);
            goalPitch = Math.max(-maxPitch.get(), Math.min(maxPitch.get(), goalPitch));
            if (mc.player.onGround() || (horizontal < 3 && py - ground < 1.5 && speed < 2)) {
                arrive();
                return;
            }
        } else {
            double wanted = approaching ? AltitudeControl.approachClimb(clearance.get(), speed) : 0;
            goalPitch = altitude.pitch(targetY - py, wanted, climb, speed, maxPitch.get(), py - here, glideTrim.get());
        }

        // the plan's aim is eased into, not snapped to: a heading that moves a degree at a time (a route point
        // going by, the height control correcting) becomes one continuous turn, and the camera follows that turn
        if (!aim.started()) aim.start(mc.player.getYRot(), mc.player.getXRot());
        double tau = Mth.clamp(1.0 / Math.max(1.0, smoothing.get()), 0.05, 0.3);
        aim.step((float) FlightModel.wrap(goalYaw), (float) Mth.clamp(goalPitch, -90, 90), tau, TICK_SECONDS);
        float yaw = aim.yaw();
        float pitch = aim.pitch();

        // the camera tracks the eased aim closely: the smoothing is in the aim, so a second lag here would only
        // make the turn feel late
        MouseSim.Profile profile = new MouseSim.Profile(turnSpeed.floatValue(),
                Math.max(12f, turnSpeed.floatValue() * 0.1f), 26f, curve.floatValue(), 0f, 0f, 1e9f);
        MouseSim.aim(yaw, pitch, profile, false);
        lastYaw = yaw;
        lastPitch = pitch;
        steerPoint = new Vec3(steerX, targetY, steerZ);

        String noRockets = "";
        if (!landing && mc.player.isFallFlying()) {
            if (!rockets.get()) {
                // pure gliding: nothing to do
            } else if (!hasRockets()) {
                noRockets = " · no fireworks";
            } else {
                boolean stall = FlightModel.stalling(speed, goalPitch, mc.player.getDeltaMovement().y);
                noRockets = boost(speed, targetY - py, stall);
            }
        }

        String place = "";
        if (mode.is(AREA)) {
            place = "lane " + Math.min(follower.route().size() / 2, follower.index() / 2 + 1) + "/" + (follower.route().size() / 2);
        } else if (mode.is(PATH)) {
            place = Math.round(100 * follower.progress(px, pz)) + "%";
        }
        StringBuilder line = new StringBuilder();
        if (!mc.player.isFallFlying() && !landing) line.append(takeOff.get() ? "taking off · " : "jump twice · ");
        if (landing) line.append("landing · ");
        else if (wornDown) line.append("elytra worn, coming down · ");
        if (!place.isEmpty()) line.append(place).append(" · ");
        line.append(distance(remaining));
        if (!landing) line.append(" · ").append(Math.round(speed)).append(" m/s");
        show(line.append(noRockets).toString());
    }

    /**
     * Fires a firework when the speed is low or the height is still to be gained. Returns a note for the status line
     * when it can't, or "".
     */
    private String boost(double speed, double climbLeft, boolean stalling) {
        if (mc.player.isUsingItem() || tick < nextRocket) return "";
        // a rocket pulls the player towards 1.5 blocks a tick along the look for its whole life, 20-31 ticks for a
        // flight duration of 1 (FireworkRocketEntity.java:67, 125-133): a second one while it burns only pulls towards
        // the same speed, so it would be a rocket spent for nothing. Without this a climb fired one every 10 ticks: it
        // wants the speed under 34 m/s, and a boost holds it at about 33
        if (boostBurning()) {
            firedAt = -1;
            return "";
        }
        if (firedAt >= 0 && tick - firedAt < 10) return ""; // the one just fired hasn't reached this client yet
        firedAt = -1;
        // coming down on a worn elytra, speed is no reason to fire: only a rise ahead that it has to climb over is
        boolean slow = !wornDown && speed < rocketBelow.get();
        boolean climbing = (rocketClimb.get() || wornDown) && climbLeft > 6 && speed < rocketBelow.get() + 12;
        if (!slow && !climbing && !(stalling && !wornDown)) return "";
        int slot = rocketSlot();
        if (slot == -1) return "";
        if (slot == OFFHAND && !mc.player.getInventory().getItem(InputSim.selectedSlot()).isEmpty()) {
            // the use key tries the main hand first (Minecraft.startUseItem, Minecraft.java:1695-1753): an off-hand
            // rocket only fires when the hand on the mouse has nothing to use, so hold nothing for a moment. With no
            // empty slot it would use what is held instead: throw a pearl or a potion, start eating, place a block
            int empty = emptyHotbarSlot();
            if (empty < 0) return " · free a hotbar slot for the off-hand fireworks";
            slot = empty;
        }
        if (slot >= 0 && slot != InputSim.selectedSlot()) {
            if (switchedTo < 0) switchedFrom = InputSim.selectedSlot();
            switchedTo = slot;
            InputSim.selectSlot(slot);
            nextRocket = tick + 2; // the game applies the slot change this tick; use on the next
            return "";
        }
        if (!InputSim.use()) return "";
        firedAt = tick;
        // a little unevenness in the rhythm, so the boosts don't land on a metronome
        double uneven = Mth.clamp(1 + 0.25 * ThreadLocalRandom.current().nextGaussian(), 0.5, 2.0);
        nextRocket = tick + (int) Math.max(2, Math.round(rocketEvery.get() * uneven));
        return "";
    }

    /**
     * Whether a firework this player set off is still pushing it. One fixed to its user is moved onto them every tick
     * (FireworkRocketEntity.java:139), and its owner comes with it to the client (Projectile.java:323-335), so one of
     * the player's own rockets right next to them is a boost still burning.
     */
    private boolean boostBurning() {
        return !mc.level.getEntitiesOfClass(FireworkRocketEntity.class, mc.player.getBoundingBox().inflate(4),
                r -> r.isAlive() && r.getOwner() == mc.player).isEmpty();
    }

    /** The hotbar slot of a rocket, {@link #OFFHAND} for one in the off hand, or -1 for none. */
    private int rocketSlot() {
        if (mc.player == null) return -1;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack.is(Items.FIREWORK_ROCKET)) return i;
        }
        return mc.player.getOffhandItem().is(Items.FIREWORK_ROCKET) ? OFFHAND : -1;
    }

    private boolean hasRockets() {
        return rocketSlot() != -1;
    }

    /** A hotbar slot with nothing in it, or -1. */
    private int emptyHotbarSlot() {
        for (int i = 0; i < 9; i++) if (mc.player.getInventory().getItem(i).isEmpty()) return i;
        return -1;
    }

    /** Lands the trip: message and off. The coordinates are the plan's end, not where it happened to touch down. */
    private void arrive() {
        String what = mode.is(AREA) ? "the area" : mode.is(PATH) ? "the end of the path" : "the goal";
        double x = goal != null ? goal.x() : follower.route().nodes().getLast().x();
        double z = goal != null ? goal.z() : follower.route().nodes().getLast().z();
        chat("Arrived at " + what + " (" + Math.round(x) + " " + Math.round(z) + ").");
        setEnabled(false);
    }

    private void show(String text) {
        info = text;
    }

    private static String distance(double blocks) {
        return blocks >= 1000 ? String.format(Locale.ROOT, "%.1fk", blocks / 1000) : Math.round(blocks) + "m";
    }

    /**
     * Why the elytra can't be flown right now, or null. The game's own rule (LivingEntity.canGlide and canGlideUsing,
     * LivingEntity.java:3055-3065, 3855-3862): any item that glides, worn in the slot it is made for, one use short of
     * breaking. A data pack's glider counts as much as an elytra does.
     */
    private static String elytraProblem() {
        if (mc.player == null) return "no player";
        boolean worn = false;
        for (EquipmentSlot slot : EquipmentSlot.VALUES) {
            ItemStack stack = mc.player.getItemBySlot(slot);
            if (LivingEntity.canGlideUsing(stack, slot)) return null;
            Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
            if (stack.has(DataComponents.GLIDER) && equippable != null && equippable.slot() == slot) worn = true;
        }
        return worn ? "your elytra is worn out" : "no elytra in your chest slot";
    }

    /**
     * How many seconds of gliding the elytra has left, at least: a glide costs one durability a second (on every 20th
     * tick of it, LivingEntity.java:3038-3046), and stops for good one use before the elytra would break. Unbreaking
     * only makes it last longer. With more than one glider worn the use goes to one of them at random, so the best one
     * is what is sure to be left.
     */
    private static int glideSecondsLeft() {
        int best = -1;
        for (EquipmentSlot slot : EquipmentSlot.VALUES) {
            ItemStack stack = mc.player.getItemBySlot(slot);
            if (!LivingEntity.canGlideUsing(stack, slot)) continue;
            if (!stack.isDamageableItem()) return Integer.MAX_VALUE;
            best = Math.max(best, stack.getMaxDamage() - 1 - stack.getDamageValue());
        }
        return Math.max(0, best);
    }

    /** The surface height at a spot (under a roof too), or your own height where the chunk isn't loaded. */
    private static double groundAt(double x, double z) {
        if (mc.player == null || mc.level == null) return 64;
        int y = MapModule.surfaceY((int) Math.floor(x), (int) Math.floor(z));
        return y != Integer.MIN_VALUE ? y : mc.player.getY();
    }

    private static boolean loaded(double x, double z) {
        return mc.level != null && mc.level.hasChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
    }

    // ------------------------------------------------------------------------------------------------ drawing

    @Override
    public void onRenderWorld(WorldRender ctx) {
        if (!visuals() || mc.player == null) return;
        Vec3 cam = ctx.cameraPos();
        if (follower != null) {
            Route route = follower.route();
            if (route != drawnRoute) { // the points don't move: build them once per route, not once per frame
                drawnRoute = route;
                List<Vec3> points = new ArrayList<>(route.size());
                for (Route.Node n : route.nodes()) points.add(new Vec3(n.x(), n.y() + 2, n.z()));
                drawnNodes = points;
            }
            int from = Math.max(1, follower.index() - 12);
            int to = Math.min(drawnNodes.size(), follower.index() + 80);
            for (int i = from; i < to; i++) {
                Vec3 pa = drawnNodes.get(i - 1), pb = drawnNodes.get(i);
                if (pa.distanceToSqr(cam) > 512 * 512 || pb.distanceToSqr(cam) > 512 * 512) continue;
                Gizmos.line(pa, pb, ElytraPlan.PATH_COLOR, 2f);
            }
        } else if (goal != null) {
            Vec3 at = new Vec3(goal.x(), goal.y() + 2, goal.z());
            if (at.distanceToSqr(cam) < 1024 * 1024) Gizmos.line(at, at.add(0, 48, 0), ElytraPlan.GOAL_COLOR, 3f);
        }
        if (steerPoint != null && steerPoint.distanceToSqr(cam) < 512 * 512) {
            Gizmos.line(steerPoint, steerPoint.add(0, 24, 0), 0xFF7CE7FF, 2f);
        }
    }
}
