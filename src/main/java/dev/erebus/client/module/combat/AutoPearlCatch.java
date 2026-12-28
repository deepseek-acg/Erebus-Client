package dev.erebus.client.module.combat;

import dev.erebus.client.input.CameraStyle;
import dev.erebus.client.input.HeldView;
import dev.erebus.client.input.HeldViewKeys;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.WorldRender;
import dev.erebus.client.module.combat.pearl.PearlCatchMath;
import dev.erebus.client.module.combat.pearl.SelfMotion;
import dev.erebus.client.module.movement.BridgeMath;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ColorSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * One press: looks straight up, throws an ender pearl, then a wind charge up into it. The pearl catches the charge in
 * mid-air and its owner is teleported to where the pearl was at the catch, which is a pearl catch: the fastest way to
 * gain height for a mace, or a short teleport.
 *
 * <p>The throw is the Nyx pearl-up. The pearl is thrown with the view at pitch −90 and the wind charge follows on the
 * same line. The pearl falls and slows; the wind charge has no gravity and keeps all of its speed, so it runs into the
 * pearl from below.
 *
 * <p>The catch is decided to the tick. The pearl is what hits: each tick it clips its own move against the charge's
 * box, and only a move that starts outside the box counts. A slow pearl moves less in a tick than the charge gains on it, so
 * the box can pass it between two ticks and a charge on a dead-straight line still misses; near that edge the throws'
 * random spread decides it. So a late charge, which meets the pearl high and slow, catches only some of the time, and
 * the charge goes out early: three ticks after the pearl by default (Nyx used five, which in the model catches about
 * three times in four). Every throw is scored by its chance to catch over the spread ({@link PearlCatchMath}). When the
 * charge is due, it goes out as soon as the view the camera has at that tick replays about as surely as the best plan:
 * the click carries that view, so the throw doesn't wait for a turn to settle while the pearl slows. When the next tick
 * would be much surer, it waits that one tick.
 *
 * <p>The click carries the view the camera has when its tick starts, so the camera is turned for the tick the charge
 * will go out on, not the one in hand: aimed at the plan of the moment, it arrives a tick late on a pearl that has moved
 * on (after a stop, every such view missed). A turn that can't finish by then (a degree of pitch toward the side, at
 * the top, takes a quarter turn of the yaw) is skipped while the view you have still catches fairly, since its views on
 * the way miss and the pearl slows while it goes on.
 *
 * <p>Your movement is predicted from your velocity and the keys you hold ({@link SelfMotion}), not taken as constant:
 * where you will be when the charge goes out, and the movement the server adds to it, change with a sprint still
 * picking up, a stop, a jump or a landing. That decides the pearl's lean and the camera's lead.
 *
 * <p>The server runs each click on its next tick, so a little jitter in the connection can put the charge a tick
 * earlier or later after the pearl than the clicks were. Every throw is scored over those two as well
 * ({@link PearlCatchMath#TIMING_SHIFT}), so a catch that only works on the exact tick is not taken for a sure one.
 *
 * <p>The pearl is planned where the server will have it when the charge arrives. The one this client shows is about a
 * round trip behind (its spawn packet comes half a round trip after the server spawned it, and the charge reaches the
 * server half a round trip after the click), which at 100 ms is two ticks of a pearl rising a block and a half a
 * tick. So the throw is flown from its own launch state, and the real pearl, once seen, is matched to that flight and
 * flown on for the ticks it is behind; it carries the throw's random spread, which the launch state can't know.
 *
 * <p>Both throws pick up the thrower's movement ({@code Projectile.shootFromRotation} adds it), but the pearl loses 1%
 * of it a tick to drag and the charge, thrown later, keeps all of it: running, you and the charge get ahead of the
 * pearl, and a straight-up charge passes in front of it. So while you run forward the pearl is thrown leaning a degree
 * or so along your view, by the speed its drag will take off it, and the charge can still go straight up with the
 * camera where it is. Tilting the charge back instead would need the yaw turned round, and a turned yaw turns your run
 * with it (unless Keep view holds your screen, where the run follows the view instead), which moves the catch again.
 * The straight line is used when it is sure; while you move, a forward lean of
 * the charge along your view comes next. Only when neither has a fair chance (a stop, a jump or a fall that took the
 * pearl off the line) does the module turn the camera to point the charge at the pearl's future point, with the
 * charge's own movement taken out of it. Every plan is replayed tick by tick before it is used; no charge is spent when
 * nothing catches.
 *
 * <p>In the air the charge also gets your rise or fall, which shifts the ticks it can catch on, and a knock slows you
 * faster than the pearl it was thrown with. So the pearl is thrown with the lean and the delay that suit your movement
 * ({@link PearlCatchMath#planThrow}), Charge delay being the longest one: sooner when that is surer, and not yet when
 * the next tick or the landing will be. After it, the charge takes the best tick left soon rather than waiting for a
 * sure one, since catches only get rarer as the pearl slows.
 *
 * <p>Real use clicks and simulated mouse movement only: the camera turns through the player's sensitivity in whole
 * mouse steps, and the game sends both throws with the view it has at each click. The slot comes back after the charge.
 * With Keep view on, your screen stays on your own view while your player turns for the throws ({@link HeldView}), and
 * your player turns back onto it after the charge.
 * The line is checked against blocks and entities on the way; water is not modelled.
 */
public final class AutoPearlCatch extends Module {
    private enum Stage { PEARL, CHARGE, CONFIRM }

    /** The whole sequence gives up after this many ticks. */
    private static final int TIMEOUT = 120;
    /** How long the pearl throw may take to line up before it is given up. */
    private static final int AIM_WAIT = 40;
    /**
     * How long after the pearl the charge may still go out. Later than this the pearl is slow and high, hardly
     * anything catches it, and your hands are better given back.
     */
    private static final int CATCH_WAIT = 15;
    /** How many ticks into the throw a likely catch is held out for before a fair one is taken. */
    private static final int MOMENT_WAIT = 30;
    /** How many ticks past the charge delay the charge may wait for a surer tick to throw on. */
    private static final int WAIT_TICKS = 3;
    /** A turn this close to its plan, in degrees, is as good as there: the yaw hardly matters this near straight up. */
    private static final double TURN_TOLERANCE = 2;
    /** The view both throws are made with: straight up. */
    private static final float UP_PITCH = -90f;

    private final NumberSetting chargeDelay;
    /** This catch's Charge delay, with its sub-tick jitter. */
    private int chargeRoll;
    /** The ticks after the pearl this throw's charge is planned for: Charge delay, or sooner when that is surer. */
    private int chargeAfter;
    /** How sure a charge on Charge delay is asked to be: below this, a sooner one is used when it is surer. */
    private double chargeWanted;
    private final RangeSetting turnSpeed;
    private final BoolSetting keepView;
    private final BoolSetting swapBack;
    private final BoolSetting showPath;
    private final ColorSetting pathColor;

    private Stage stage;
    private int ticks;
    private int stageTicks;
    private int pearlTick = -1;
    private int originalSlot = -1;
    private int pickedSlot = -1;
    private int pickMark;
    private int pearlSlot = -1;
    private int chargeSlot = -1;
    private float pearlYaw;
    private float pearlPitch;
    private Vec3 throwEye;
    private double knownX, knownY, knownZ;
    private boolean throwOnGround;
    private int pearlId = -1;
    private boolean pearlSeen;
    private Set<Integer> olderPearls = Set.of();
    private PearlCatchMath.Plan plan;
    private Vec3 planEye;
    private boolean chargeSent;
    private boolean released;
    /** Where the player was at the end of the last tick, to tell the pearl's teleport from walking. */
    private Vec3 before;
    private boolean turning;
    private float lastYaw, lastPitch;
    private int confirmTicks;
    private int pearlsBefore = -1;

    private static AutoPearlCatch instance;

    public AutoPearlCatch() {
        super("Pearl Catch", "Throws a pearl straight up and hits it with a wind charge, so you teleport up almost "
                + "instantly. Won't throw if there's no catch to make.", Category.COMBAT);
        instance = this;
        group("Throw");
        chargeDelay = add(new NumberSetting("Charge delay", "How many ticks to wait before throwing the wind charge. "
                + "Later catches go higher, but miss more often. Throws sooner if your movement needs it.", 3, 1, 20, 1)
                .unit(" ticks"));
        group("Camera");
        turnSpeed = add(new RangeSetting("Turn speed", "Camera turn speed in degrees per second, from low to high end.",
                350, 1500, 50, 3000, 10).unit("°/s").logScale());
        keepView = add(new BoolSetting("Keep view", "Keep your screen where you're looking while your player turns. "
                + "You still walk the way you're looking.", false));
        swapBack = add(new BoolSetting("Swap back", "Return to your previous slot after throwing the charge.", true));
        group("Render");
        showPath = add(new BoolSetting("Show path", "Draw the charge's path and catch point while aiming.", true));
        pathColor = add(new ColorSetting("Path color", 0xFF7DD3FC).visibleWhen(showPath::get));
        addVisuals("Shows the catch point and how high and soon it will be.");
    }

    @Override
    public String[] formerNames() {
        return new String[]{"Auto Pearl Catch"};
    }

    @Override
    public String modernOnly() {
        return "Wind charges are a 1.21 item. A 1.8 server has none.";
    }

    @Override
    protected boolean announcesToggle() {
        return false;
    }

    // =====================================================================================================
    // Start and stop
    // =====================================================================================================

    @Override
    protected void onEnable() {
        reset();
        // Charge delay with the sub-tick jitter, rolled once per catch: the lean before the throw and the charge after
        // it are both planned for the same delay
        chargeRoll = Math.max(PearlCatchMath.FIRST_CHARGE, Jitter.ticks(chargeDelay.intValue()));
        chargeWanted = PearlCatchMath.wanted(chargeRoll);
        if (mc.player == null || mc.level == null) { // restored from the config at startup
            setEnabled(false, false);
            return;
        }
        if (mc.player.isDeadOrDying() || mc.player.isSpectator()) {
            setEnabled(false, false);
            return;
        }
        // the catch overrides Auto Shield: a shield it had up comes down now, before your slot is taken note of
        boolean shieldLowered = AutoShield.yieldToCatch();
        originalSlot = InputSim.selectedSlot();
        if (mc.gui.screen() != null || Freecam.active() != null) {
            fail("close menus and freecam first");
            return;
        }
        if (mc.player.isUsingItem() && !shieldLowered) { // a lowered shield is let go of this tick: the throw waits for it
            fail("stop using your item first");
            return;
        }
        pearlSlot = hotbarSlot(Items.ENDER_PEARL);
        chargeSlot = hotbarSlot(Items.WIND_CHARGE);
        if (!hasPearl()) {
            fail("no ender pearls in your hotbar or offhand");
            return;
        }
        if (!hasCharge()) {
            fail("no wind charges in your hotbar or offhand");
            return;
        }
        InputLock.take(this); // the player pressed the key: the hands are ours
        if (keepView.get()) HeldView.hold(this, profile());
        stage = Stage.PEARL;
        stageTicks = 0;
        pearlYaw = mc.player.getYRot();
        pearlPitch = UP_PITCH;
    }

    @Override
    protected void onDisable() {
        HeldView.release(this); // your player turns back onto your view
        releaseAim();
        if (!released) restoreSlot();
        InputLock.release(this);
        stage = null;
        plan = null;
        planEye = null;
        turning = false;
        info = null;
    }

    private void reset() {
        stage = null;
        ticks = 0;
        stageTicks = 0;
        pearlTick = -1;
        originalSlot = -1;
        pickedSlot = -1;
        pickMark = 0;
        pearlSlot = -1;
        chargeSlot = -1;
        pearlYaw = 0;
        pearlPitch = 0;
        throwEye = null;
        knownX = knownY = knownZ = 0;
        throwOnGround = false;
        pearlId = -1;
        pearlSeen = false;
        olderPearls = Set.of();
        plan = null;
        planEye = null;
        chargeSent = false;
        released = false;
        before = null;
        turning = false;
        confirmTicks = 0;
        pearlsBefore = -1;
        info = null;
    }

    /** Ends the sequence with a message to the player. */
    private void fail(String reason) {
        chat(reason);
        setEnabled(false, false);
    }

    // =====================================================================================================
    // The tick
    // =====================================================================================================

    @Override
    public void onPreTick() {
        if (stage == null) return;
        if (mc.player == null || mc.level == null) {
            setEnabled(false, false);
            return;
        }
        ticks++;
        if (mc.player.isDeadOrDying()) {
            setEnabled(false, false);
            return;
        }
        // only the two throws need the hands; the catch after them is watched without the lock
        if (stage != Stage.CONFIRM) {
            if (InputLock.lost(this)) {
                // another module took the hands: say which one, instead of stopping silently and looking like a miss
                String who = InputLock.holderName();
                fail(who == null ? "another module took the hands" : who + " took the hands");
                return;
            }
            if (mc.gui.screen() != null) {
                fail("a menu opened");
                return;
            }
        }
        if (ticks > TIMEOUT) {
            fail("timed out");
            return;
        }
        stageTicks++;
        // the view stays held for the throws only; it's let go of with the hands, after the charge
        if (keepView.get() && !released) HeldView.hold(this, profile());
        switch (stage) {
            case PEARL -> throwPearl();
            case CHARGE -> throwCharge();
            case CONFIRM -> confirmTick();
        }
    }

    /** The charge is out: the hands go back at the end of this tick, and only the teleport is still watched. */
    @Override
    public void onTick() {
        if (!chargeSent) return;
        chargeSent = false;
        releaseHands();
    }

    // ---- the pearl -----------------------------------------------------------------------------------

    private void throwPearl() {
        if (!pearlInHand()) {
            if (!hasPearl()) {
                fail("no ender pearls in your hotbar or offhand");
                return;
            }
            pickPearl();
            if (stageTicks > AIM_WAIT) fail("couldn't get a pearl in hand");
            return; // the game handles the pick later this tick
        }
        ItemStack pearl = mc.player.getMainHandItem().is(Items.ENDER_PEARL)
                ? mc.player.getMainHandItem() : mc.player.getOffhandItem();
        if (mc.player.getCooldowns().isOnCooldown(pearl)) {
            info = "pearl on cooldown";
            if (stageTicks > AIM_WAIT) fail("ender pearl on cooldown");
            return;
        }
        // running, the pearl leans forward along your view by the speed its drag will take off it, so the charge can
        // still go straight up and the camera needn't turn (a turned yaw would turn your run with it); knocked away,
        // it leans whichever way you are being carried. Where you will be when the charge goes out comes from your
        // keys and speed, not your speed alone: a sprint still picking up, a stop or a jump moves the charge's start
        PearlCatchMath.Thrower[] self = predictSelf(chargeRoll);
        List<Entity> around = nearbyBlockers();
        PearlCatchMath.World world = (fx, fy, fz, tx, ty, tz) -> clipHit(fx, fy, fz, tx, ty, tz, around);
        PearlCatchMath.Throw best = PearlCatchMath.planThrow(self, pearlYaw, chargeRoll,
                chargeWanted, !steered(), world);
        if (best == null) aimAt(pearlYaw, UP_PITCH);
        else aimAt(best.yaw(), best.pitch());
        // the first tick of a sprint jump or the end of a long fall can have no sure catch while the next tick, or the
        // landing, has: that is worth waiting for, and a pearl nothing can catch isn't thrown at all
        double floor = stageTicks <= MOMENT_WAIT ? PearlCatchMath.MIN_CHANCE : PearlCatchMath.FAIR;
        if (best == null || best.chance() < floor) {
            info = "no sure catch yet";
            if (stageTicks > AIM_WAIT) fail("no catch to make from here");
            return;
        }
        // the click carries the view the camera has now: throw as soon as that one is about as good as the plan
        PearlCatchMath.Throw view = PearlCatchMath.throwNow(self, mc.player.getYRot(), mc.player.getXRot(), chargeRoll,
                chargeWanted, world);
        if (view == null || !PearlCatchMath.goodEnough(view.chance(), best.chance(), floor)) {
            info = "aiming up";
            if (stageTicks > AIM_WAIT) fail("the camera couldn't line up the throw");
            return;
        }
        if (!useReady()) {
            info = "waiting";
            if (stageTicks > AIM_WAIT) fail("can't throw right now");
            return;
        }
        // the exact state the use packet will carry: the view, the eyes, and the movement the server will add
        chargeAfter = view.delay();
        throwEye = new Vec3(mc.player.getX(), mc.player.getEyeY(), mc.player.getZ());
        pearlYaw = mc.player.getYRot();
        pearlPitch = mc.player.getXRot();
        knownX = mc.player.getX() - mc.player.xo;
        knownY = mc.player.getY() - mc.player.yo;
        knownZ = mc.player.getZ() - mc.player.zo;
        throwOnGround = mc.player.onGround();
        olderPearls = ownPearlIds();
        pearlId = -1;
        pearlSeen = false;
        pearlsBefore = countPearls();
        if (!InputSim.use()) {
            fail("the use key has no bind");
            return;
        }
        // the charge goes straight up: from the next tick on the camera takes the pearl's lean back
        lastPitch = UP_PITCH;
        pearlTick = ticks;
        stage = Stage.CHARGE;
        stageTicks = 0;
        info = "pearl out";
    }

    // ---- the charge ----------------------------------------------------------------------------------

    private void throwCharge() {
        int elapsed = ticks - pearlTick;
        // hold the cam on the line while the pearl is on its way; once a rescue plan turns it, hold that instead
        if (turning) aimAt(lastYaw, lastPitch);
        if (!pearlWentOut()) {
            info = "waiting for the pearl";
            int wait = 3 + pingTicks() / 2;
            if (mc.player.hasInfiniteMaterials() && wait < 20) wait = 20;
            if (elapsed > wait) fail("the pearl didn't go out");
            return; // never spend a charge on a pearl that is not there
        }
        if (!chargeInHand()) {
            if (!hasCharge()) {
                fail("no wind charges in your hotbar or offhand");
                return;
            }
            pickCharge();
            if (stageTicks > AIM_WAIT) fail("couldn't get a wind charge in hand");
            return; // the game handles the pick later this tick
        }
        ItemStack charge = mc.player.getMainHandItem().is(Items.WIND_CHARGE)
                ? mc.player.getMainHandItem() : mc.player.getOffhandItem();
        if (mc.player.getCooldowns().isOnCooldown(charge)) {
            info = "wind charge on cooldown";
            if (stageTicks > AIM_WAIT) fail("wind charge on cooldown");
            return;
        }
        if (!useReady()) {
            info = "waiting";
            if (stageTicks > AIM_WAIT) fail("can't throw right now");
            return;
        }
        PearlCatchMath.Pearl pearl = pearlNow();
        if (pearl == null) {
            fail("the pearl landed before the charge");
            return;
        }
        int delay = chargeAfter;
        if (elapsed > delay + CATCH_WAIT) {
            fail("no catch left, the pearl is too slow by now");
            return;
        }
        // the use click carries the view the camera has when the tick starts, so a turn aimed at this tick's plan
        // lands a tick late, on a pearl that has moved on (after a stop, every tick's view was the tick before's
        // plan and none caught): the camera is turned for the tick the charge will go out on instead, with the pearl
        // flown on to it and you moved on to it by your keys and speed
        int lead = Math.max(1, delay - elapsed);
        PearlCatchMath.Thrower[] self = predictSelf(lead);
        PearlCatchMath.Thrower me = self[0], then = self[lead];
        double mx = me.mx(), my = me.my(), mz = me.mz();
        List<Entity> blockers = nearbyBlockers();
        PearlCatchMath.World world = (fx, fy, fz, tx, ty, tz) -> clipHit(fx, fy, fz, tx, ty, tz, blockers);
        double spread = PearlCatchMath.spread(pearlSeen);
        PearlCatchMath.Plan p = PearlCatchMath.solve(pearl, me.x(), me.eyeY(), me.z(), mx, my, mz, me.onGround(),
                mc.player.getYRot(), spread, world);
        PearlCatchMath.Pearl ahead = pearl;
        for (int i = 0; i < lead; i++) ahead = ahead.step();
        PearlCatchMath.Plan aim = PearlCatchMath.solve(ahead, then.x(), then.eyeY(), then.z(), then.mx(), then.my(),
                then.mz(), then.onGround(), mc.player.getYRot(), spread, world);
        if (p == null && aim == null) {
            info = "no catch";
            return;
        }
        PearlCatchMath.Plan target = aim != null ? aim : p;
        // a turn the camera can't finish by the throw is worse than its plan: the views on the way miss (at the top, a
        // degree of pitch toward the side took a quarter turn of the yaw over three ticks), and the pearl slows while
        // it goes on. While the view you have still catches fairly on that tick, keep it
        boolean holding = false;
        if (turnTicks(target) > lead) {
            PearlCatchMath.Plan hold = PearlCatchMath.check(ahead, then.x(), then.eyeY(), then.z(), then.mx(),
                    then.my(), then.mz(), then.onGround(), mc.player.getYRot(), mc.player.getXRot(), spread, world);
            if (hold != null && hold.chance() >= PearlCatchMath.FAIR) {
                target = hold;
                holding = true;
            }
        }
        plan = holding || p == null ? target : p; // what is drawn: the throw the camera is on its way to
        planEye = new Vec3(me.x(), me.eyeY(), me.z());
        info = (plan.straight() ? "straight up, " : "steering, ") + plan.tick() + "t";
        aimAt(target.yaw(), target.pitch());
        if (p == null) {
            if (elapsed >= delay) info = "no catch";
            return; // nothing catches on this tick; the camera is already turning for the next
        }
        // replay the view the click will really carry, and throw as soon as it catches about as well as the best plan,
        // instead of waiting for a turn to settle while the pearl drifts on
        PearlCatchMath.Plan now = PearlCatchMath.check(pearl, me.x(), me.eyeY(), me.z(), mx, my, mz, me.onGround(),
                mc.player.getYRot(), mc.player.getXRot(), spread, world);
        // pushed since the pearl went out, or with the pearl's own spread now known, the tick the charge was planned
        // for may have lost the catch this one still has: then it goes out early
        boolean fading = now != null && target.chance() < chargeWanted
                && now.chance() >= target.chance() + PearlCatchMath.VIEW_SLACK;
        if (elapsed < delay && !fading) return;
        int late = elapsed - delay;
        double least = holding ? Math.min(PearlCatchMath.FAIR, PearlCatchMath.floor(late)) : PearlCatchMath.floor(late);
        if (now == null || !PearlCatchMath.goodEnough(now.chance(), p.chance(), least)) {
            // The camera is still turning onto the plan. When it gets there by the next tick, wait for it; when it
            // doesn't, a throw in hand goes now only if it is above the floor. A view kept where it is (the turn could
            // not finish in time) is thrown at a fair chance: the pearl is already in the air, a fair catch is worth
            // more than none, and waiting for a turn that cannot finish lets the pearl slow past every plan.
            // The floor comes down as the pearl slows: catches only get rarer from there.
            if (now == null || now.chance() < least) return;
            if (!holding && late < WAIT_TICKS && turnTicks(target) <= 1) return;
        }
        // the catch is decided to the tick: when this tick's charge would likely slip past the pearl and the next
        // tick's wouldn't, wait one (only just past the delay: later charges are the less reliable ones). The next
        // tick's throw is the plan the camera is turning to now.
        if (elapsed < delay + WAIT_TICKS && PearlCatchMath.worthWaiting(now, target)) {
            info = "waiting a tick for a surer catch";
            return;
        }
        plan = now;
        if (!InputSim.use()) {
            fail("the use key has no bind");
            return;
        }
        chargeSent = true;
        before = mc.player.position();
        stage = Stage.CONFIRM;
        confirmTicks = 0;
        info = "checking";
    }

    // ---- the catch -----------------------------------------------------------------------------------

    /** Watches for the teleport to the catch point: the pearl puts you where it was when it caught the charge. */
    private void confirmTick() {
        confirmTicks++;
        if (pearlId < 0) ownPearl(); // the pearl can show up after the charge; mark it for Auto Hit Crystal
        Vec3 pos = mc.player.position();
        double jump = before == null ? 0 : pos.distanceTo(before);
        double moving = mc.player.getDeltaMovement().length();
        boolean teleported = jump > Math.max(1.6, moving * 2 + 0.6); // faster than the player's own movement
        boolean atCatch = plan != null && pos.distanceTo(new Vec3(plan.x(), plan.y(), plan.z())) < 1.75;
        before = pos;
        if (teleported || atCatch) {
            info = "caught";
            setEnabled(false, false);
            return;
        }
        int wait = (plan == null ? 10 : plan.tick()) + 12 + pingTicks();
        if (confirmTicks > wait) fail("the charge missed");
    }

    // =====================================================================================================
    // Hands, items and the camera
    // =====================================================================================================

    private boolean useReady() {
        return mc.gui.screen() == null && mc.mouseHandler.isMouseGrabbed()
                && !mc.player.isUsingItem() && !mc.player.isHandsBusy();
    }

    private static boolean passive(ItemStack s) {
        return s.isEmpty() || s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES) || s.is(ItemTags.PICKAXES)
                || s.is(ItemTags.SHOVELS) || s.is(ItemTags.HOES) || s.is(Items.MACE) || s.is(Items.TOTEM_OF_UNDYING);
    }

    private boolean pearlInHand() {
        return mc.player.getMainHandItem().is(Items.ENDER_PEARL)
                || (mc.player.getOffhandItem().is(Items.ENDER_PEARL) && passive(mc.player.getMainHandItem()));
    }

    private boolean chargeInHand() {
        return mc.player.getMainHandItem().is(Items.WIND_CHARGE)
                || (mc.player.getOffhandItem().is(Items.WIND_CHARGE) && passive(mc.player.getMainHandItem()));
    }

    private boolean hasPearl() {
        return pearlSlot >= 0 || mc.player.getOffhandItem().is(Items.ENDER_PEARL);
    }

    private boolean hasCharge() {
        return chargeSlot >= 0 || mc.player.getOffhandItem().is(Items.WIND_CHARGE);
    }

    private void pickPearl() {
        if (pearlSlot >= 0) {
            pick(pearlSlot);
            return;
        }
        int slot = passiveSlot(); // the offhand's pearl is used only while the main hand's item does nothing
        if (slot >= 0) pick(slot);
    }

    private void pickCharge() {
        if (chargeSlot >= 0) {
            pick(chargeSlot);
            return;
        }
        int slot = passiveSlot(); // likewise, the offhand's charge needs a main hand the game passes over
        if (slot >= 0) pick(slot);
    }

    private void pick(int slot) {
        InputSim.selectSlot(slot);
        pickedSlot = slot;
        pickMark = InputSim.pickCount();
    }

    /** A hotbar slot that does not use right-click, or the current one when it already is one. */
    private static int passiveSlot() {
        if (passive(mc.player.getMainHandItem())) return InputSim.selectedSlot();
        for (int i = 0; i < 9; i++) {
            if (passive(mc.player.getInventory().getItem(i))) return i;
        }
        return -1;
    }

    private void restoreSlot() {
        if (!swapBack.get() || mc.player == null) return;
        if (InputLock.heldByOther(this)) return; // someone else's hands: not ours to put the slot back
        if (pickedSlot < 0 || originalSlot < 0 || pickedSlot == originalSlot) return;
        if (InputSim.selectedSlot() != pickedSlot || InputSim.pickCount() != pickMark) return; // the player picked another
        InputSim.returnSlot(originalSlot);
        pickedSlot = -1;
    }

    private void releaseHands() {
        HeldView.release(this);
        releaseAim();
        restoreSlot(); // before the lock goes: another module could pick a slot in between
        InputLock.release(this);
        pickedSlot = -1;
        released = true;
    }

    private static int hotbarSlot(net.minecraft.world.item.Item item) {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getItem(i).is(item)) return i;
        }
        return -1;
    }

    private MouseSim.Profile profile() {
        return new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), 16f, 0.08f, 0f, 0f, 1e9f);
    }

    private void aimAt(float yaw, float pitch) {
        MouseSim.aim(yaw, pitch, profile(), true);
        lastYaw = yaw;
        lastPitch = pitch;
        turning = true;
    }

    /** Gives the camera back only when this module is the one holding it. */
    private void releaseAim() {
        if (turning && MouseSim.active() && MouseSim.turningTo(lastYaw, lastPitch)) MouseSim.stop();
        turning = false;
    }

    /** About how many ticks the camera needs to turn onto this plan, slowing down into it as it does. */
    private int turnTicks(PearlCatchMath.Plan to) {
        float dy = Mth.wrapDegrees(to.yaw() - mc.player.getYRot());
        float dp = to.pitch() - mc.player.getXRot();
        MouseSim.Profile shape = CameraStyle.shaped(profile());
        return BridgeMath.turnTicks(Math.hypot(dy, dp), TURN_TOLERANCE, shape.ease(), shape.minSpeed(),
                shape.maxSpeed());
    }

    private static int pingTicks() {
        if (mc.getConnection() == null || mc.player == null) return 2;
        var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? 2 : Math.min(30, Math.max(0, Math.round(info.getLatency() / 50f)));
    }

    // =====================================================================================================
    // Your own movement
    // =====================================================================================================

    /**
     * You now (index 0) and over the next {@code ticks} ticks, as a throw on that tick will have you (its movement is
     * the move of the tick before, which is what the server adds), as your velocity and the keys you hold will move you
     * ({@link SelfMotion}). Where the game moves you in a way that isn't modelled (flying, gliding, swimming, climbing,
     * riding), your current movement is kept.
     */
    private static PearlCatchMath.Thrower[] predictSelf(int ticks) {
        var p = mc.player;
        double eye = p.getEyeY() - p.getY();
        Vec3 v = p.getDeltaMovement();
        SelfMotion.State s = new SelfMotion.State(p.getX(), p.getY(), p.getZ(), v.x, v.y, v.z, p.onGround(),
                p.getX() - p.xo, p.getY() - p.yo, p.getZ() - p.zo);
        SelfMotion.Input in = selfInput();
        SelfMotion.Collide blocks = in == null ? null : selfBlocks();
        PearlCatchMath.Thrower[] out = new PearlCatchMath.Thrower[ticks + 1];
        out[0] = self(s, eye);
        for (int k = 1; k <= ticks; k++) {
            s = in != null ? SelfMotion.step(s, in, blocks)
                    : new SelfMotion.State(s.x() + s.mx(), s.y() + s.my(), s.z() + s.mz(), s.vx(), s.vy(), s.vz(),
                    s.onGround(), s.mx(), s.my(), s.mz());
            out[k] = self(s, eye);
        }
        return out;
    }

    private static PearlCatchMath.Thrower self(SelfMotion.State s, double eye) {
        return new PearlCatchMath.Thrower(s.x(), s.y() + eye, s.z(), s.mx(), s.my(), s.mz(), s.onGround());
    }

    /** Whether your keys run you along your view on the ground, so a turn of the yaw would turn the run too. */
    private static boolean steered() {
        var o = mc.options;
        return mc.player.onGround()
                && (o.keyUp.isDown() != o.keyDown.isDown() || o.keyLeft.isDown() != o.keyRight.isDown());
    }

    /** The keys you hold and what they do, as the game will use them; null where your movement isn't modelled. */
    private static SelfMotion.Input selfInput() {
        var p = mc.player;
        if (p.getAbilities().flying || p.isFallFlying() || p.isInLiquid() || p.onClimbable() || p.isPassenger()) {
            return null;
        }
        var o = mc.options;
        // the keys as the game will read them: translated while Keep view holds the screen (HeldViewKeys)
        int[] keys = HeldViewKeys.effective(p, (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0),
                (o.keyLeft.isDown() ? 1 : 0) - (o.keyRight.isDown() ? 1 : 0));
        double forward = keys[0];
        double strafe = keys[1];
        boolean slow = p.isMovingSlowly();
        double scale = slow ? p.getAttributeValue(Attributes.SNEAKING_SPEED) : 1;
        boolean sprinting = p.isSprinting();
        double speed = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
        // a sprint ends when the forward key does, and starts on the sprint key while walking forward (the sprint's
        // modifier multiplies the total speed by 1.3)
        if (sprinting && forward <= 0) {
            sprinting = false;
            speed /= 1.3;
        } else if (!sprinting && forward > 0 && o.keySprint.isDown() && !slow
                && (p.getFoodData().getFoodLevel() > 6 || p.getAbilities().mayfly)) {
            sprinting = true;
            speed *= 1.3;
        }
        BlockPos below = p.getBlockPosBelowThatAffectsMyMovement();
        double friction = mc.level.getBlockState(below).getBlock().getFriction();
        float inBlock = mc.level.getBlockState(p.blockPosition()).getBlock().getJumpFactor();
        double jumpFactor = inBlock == 1f ? mc.level.getBlockState(below).getBlock().getJumpFactor() : inBlock;
        double jumpPower = p.getAttributeValue(Attributes.JUMP_STRENGTH) * jumpFactor + p.getJumpBoostPower();
        double gravity = p.getGravity();
        if (p.hasEffect(MobEffects.SLOW_FALLING) && p.getDeltaMovement().y <= 0) gravity = Math.min(gravity, 0.01);
        // the keys turn by the player's own yaw, even while Keep view holds the screen: the server moves you by that one
        return new SelfMotion.Input(forward, strafe, scale, p.getYRot(), speed,
                sprinting ? 0.026 : 0.02, friction, o.keyJump.isDown(), sprinting, jumpPower, gravity);
    }

    /** The blocks around you, as the game collides your box with them. */
    private static SelfMotion.Collide selfBlocks() {
        var p = mc.player;
        AABB box = p.getBoundingBox();
        double px = p.getX(), py = p.getY(), pz = p.getZ();
        return (x, y, z, dx, dy, dz) -> {
            Vec3 m = Entity.collideBoundingBox(p, new Vec3(dx, dy, dz), box.move(x - px, y - py, z - pz), mc.level,
                    List.of());
            return new double[]{m.x, m.y, m.z};
        };
    }

    // =====================================================================================================
    // The pearl's state
    // =====================================================================================================

    /**
     * The pearl as the server will have it when a charge thrown now arrives: the throw flown from the exact state the
     * use click was made with, and once the server has sent the real pearl, that one flown on for the ticks it runs
     * behind (it carries the throw's random spread, which the flown throw can't know). Null once a pearl we saw is
     * gone: it has landed or been caught, and a charge now has nothing to meet.
     */
    private PearlCatchMath.Pearl pearlNow() {
        int elapsed = ticks - pearlTick;
        PearlCatchMath.Pearl launched = PearlCatchMath.Pearl.launch(throwEye.x, throwEye.y, throwEye.z,
                pearlYaw, pearlPitch, knownX, knownY, knownZ, throwOnGround);
        var real = ownPearl();
        if (real != null) {
            pearlSeen = true;
            Vec3 v = real.getDeltaMovement();
            // the pearl this client shows is a round trip behind the one the charge will meet on the server: fly it on
            PearlCatchMath.Pearl seen = new PearlCatchMath.Pearl(real.getX(), real.getY(), real.getZ(), v.x, v.y, v.z);
            return PearlCatchMath.catchUp(seen, launched, elapsed);
        }
        if (pearlSeen) return null;
        PearlCatchMath.Pearl p = launched;
        for (int i = 0; i < elapsed; i++) p = p.step();
        return p;
    }

    /** This throw's pearl, or null. The newest pearl of ours that was not in the air before the click. */
    private ThrownEnderpearl ownPearl() {
        if (pearlId >= 0) {
            var e = mc.level.getEntity(pearlId);
            if (e instanceof ThrownEnderpearl p && p.getOwner() == mc.player && !p.isRemoved()) {
                markCatchPearl(pearlId);
                return p;
            }
            return null;
        }
        AABB around = mc.player.getBoundingBox().inflate(48);
        ThrownEnderpearl best = null;
        for (var e : mc.level.getEntitiesOfClass(ThrownEnderpearl.class, around)) {
            if (e.getOwner() != mc.player || olderPearls.contains(e.getId())) continue;
            if (best == null || e.tickCount > best.tickCount) best = e;
        }
        if (best != null) {
            pearlId = best.getId();
            markCatchPearl(pearlId);
        }
        return best;
    }

    /** Every pearl of ours in the air right now, so the one about to go out is told apart from them. */
    private Set<Integer> ownPearlIds() {
        Set<Integer> ids = new HashSet<>();
        for (var e : mc.level.getEntitiesOfClass(ThrownEnderpearl.class, mc.player.getBoundingBox().inflate(48))) {
            if (e.getOwner() == mc.player) ids.add(e.getId());
        }
        return ids;
    }

    /** The throw left the hand: a pearl of ours is out, or the stack's count or cooldown says it went. */
    private boolean pearlWentOut() {
        if (ownPearl() != null) return true;
        if (countPearls() < pearlsBefore) return true;
        ItemStack hand = mc.player.getMainHandItem();
        if (!hand.is(Items.ENDER_PEARL)) hand = mc.player.getOffhandItem();
        return hand.is(Items.ENDER_PEARL) && mc.player.getCooldowns().isOnCooldown(hand);
    }

    private static int countPearls() {
        int n = mc.player.getOffhandItem().is(Items.ENDER_PEARL) ? mc.player.getOffhandItem().getCount() : 0;
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (s.is(Items.ENDER_PEARL)) n += s.getCount();
        }
        return n;
    }

    /** Whether a catch is under way, from the key press to the teleport: Auto Shield stays down for all of it. */
    public static boolean catching() {
        AutoPearlCatch m = instance;
        return m != null && m.isEnabled() && m.stage != null;
    }

    // =====================================================================================================
    // Auto Hit Crystal
    // =====================================================================================================

    /** Pearls this module threw, so Auto Hit Crystal knows not to follow one after the hands go back. */
    private static final Map<Integer, Long> CATCH_PEARLS = new HashMap<>();
    private static final long CATCH_MARK_MS = 5000;

    /** True while this pearl is one this module threw for a catch. */
    public static boolean ownsPearl(int id) {
        Long at = CATCH_PEARLS.get(id);
        if (at == null) return false;
        if (System.currentTimeMillis() - at > CATCH_MARK_MS) {
            CATCH_PEARLS.remove(id);
            return false;
        }
        return true;
    }

    private static void markCatchPearl(int id) {
        long now = System.currentTimeMillis();
        CATCH_PEARLS.put(id, now);
        if (CATCH_PEARLS.size() > 8) CATCH_PEARLS.entrySet().removeIf(e -> now - e.getValue() > CATCH_MARK_MS);
    }

    /** Where along a move a block or an entity stops a projectile, as the fraction travelled, or -1. */
    private static double clipHit(double fx, double fy, double fz, double tx, double ty, double tz,
                                  List<Entity> blockers) {
        if (mc.level == null || mc.player == null) return 1;
        Vec3 from = new Vec3(fx, fy, fz);
        Vec3 to = new Vec3(tx, ty, tz);
        double len = from.distanceTo(to);
        if (len < 1e-9) return -1;
        double best = -1;
        BlockHitResult hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() != HitResult.Type.MISS) {
            best = Math.max(0, Math.min(1, from.distanceTo(hit.getLocation()) / len));
        }
        AABB path = new AABB(from, to).inflate(0.3);
        for (Entity e : blockers) {
            AABB box = e.getBoundingBox().inflate(0.3);
            if (!path.intersects(box)) continue;
            var at = box.clip(from, to);
            if (at.isEmpty()) continue;
            double f = from.distanceTo(at.get()) / len;
            if (f < 0 || f > 1) continue;
            if (best < 0 || f < best) best = f;
        }
        return best;
    }

    /** Entities that can stop a throw on the way: not you, not the pearl, not spectators. */
    private static List<Entity> nearbyBlockers() {
        AABB around = mc.player.getBoundingBox().inflate(24);
        List<Entity> list = new ArrayList<>();
        for (Entity e : mc.level.getEntities(mc.player, around,
                candidate -> candidate != mc.player && !candidate.isSpectator()
                        && !(candidate instanceof ThrownEnderpearl) && candidate.canBeHitByProjectile())) {
            list.add(e);
        }
        return list;
    }

    // =====================================================================================================
    // Status and render
    // =====================================================================================================

    @Override
    public String suffix() {
        if (stage == null) return null;
        return switch (stage) {
            case PEARL -> "aiming";
            case CHARGE -> plan == null ? "waiting" : "in " + plan.tick();
            case CONFIRM -> "checking";
        };
    }

    @Override
    public void onRenderWorld(WorldRender ctx) {
        PearlCatchMath.Plan p = plan;
        if (!showPath.get() || p == null || planEye == null) return;
        if (stage != Stage.CHARGE && stage != Stage.CONFIRM) return;
        Vec3 at = new Vec3(p.x(), p.y(), p.z());
        int color = pathColor.get();
        Gizmos.line(planEye, at, color, 2f).setAlwaysOnTop();
        AABB box = new AABB(at.x - 0.3, at.y - 0.3, at.z - 0.3, at.x + 0.3, at.y + 0.3, at.z + 0.3);
        dev.erebus.client.render.Visuals.glowBox(box, color, 1.6f, 0x50);
    }

    @Override
    public void onRenderOverlay(dev.erebus.client.gui.Ui ui) {
        PearlCatchMath.Plan p = plan;
        if (!visuals() || p == null || planEye == null || mc.gui.hud.isHidden()) return;
        if (stage != Stage.CHARGE && stage != Stage.CONFIRM) return;
        String detail = String.format(Locale.ROOT, "in %d ticks · %.1f high", p.tick(), p.y() - planEye.y);
        dev.erebus.client.render.Visuals.label(ui, new Vec3(p.x(), p.y() + 1.2, p.z()),
                dev.erebus.client.render.font.Icon.TARGET, "Pearl catch", detail, pathColor.get());
    }
}
