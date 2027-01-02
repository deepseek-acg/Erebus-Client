package dev.erebus.client.module.combat;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.HeldView;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.input.PlayerActs;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.WorldRender;
import dev.erebus.client.module.combat.bow.BowAim;
import dev.erebus.client.module.combat.pearl.PearlPlanner;
import dev.erebus.client.module.combat.pearl.PearlRules;
import dev.erebus.client.module.combat.pearl.PearlRules.Kit;
import dev.erebus.client.module.movement.AntiVoid;
import dev.erebus.client.module.movement.AutoClutch;
import dev.erebus.client.module.movement.BlockClutch;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ColorSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * One press: an ender pearl to your opponent. What it is for goes by the kit you play ({@link Kit}): with crystals it
 * only gets you to them, as soon as a pearl can, and everything after the throw is yours; with a mace it lands you on
 * them and smashes them on the way down.
 *
 * <ol>
 * <li><b>Plan.</b> {@link PearlPlanner} flies the throws worth considering through the world, against where the
 * opponent may be by the time each lands, walls and all.</li>
 * <li><b>Aim and throw.</b> Pearl slot by its number key, the camera turned by synthetic mouse movement. The throw is
 * lined up again every tick from where you and they are by then, and goes out the moment the view the camera is on is
 * about as good as the best one.</li>
 * <li><b>Chase</b> ends there: your slot comes back and the hands are yours.</li>
 * <li><b>Mace.</b> Your sword or axe charges on the way. A pearl resets your fall, so once you are on them the smash
 * waits: for the fall in Min fall, or the last tick before the ground or out of reach when that is all there is. A
 * raised shield gets the axe first.</li>
 * </ol>
 *
 * <p>Simulated input only. Press the key again to cancel. Another module taking the controls (Auto Totem) stops it.
 */
public final class AutoPearl extends Module {
    private enum Stage { PLAN, AIM, FLY, DROP, BACK }

    /** Most time a planning tick may spend on the search before it continues next tick. */
    private static final long PLAN_BUDGET = 12_000_000L;
    /** The whole sequence gives up after this many ticks. */
    private static final int TIMEOUT = 200;
    /** How much worse than the best throw the one on the camera may be to go out now, in ticks... */
    private static final double CLOSE_ENOUGH = 1;
    /** ...and what each tick of lining up adds to that: a tick spent turning is a tick later too. */
    private static final double PATIENCE = 0.25;
    /** Ticks the camera gets to line a throw up. */
    private static final int LINE_UP = 40;
    /** A mace drop less likely than this to end in a smash waits for a better moment, for so many ticks. */
    private static final double LIKELY = 0.5;
    private static final int WAIT_FOR_IT = 12;
    /** Watched this far past Target range, so someone walking in is known by the time they are in it. */
    private static final double WATCH_MARGIN = 8;

    private static AutoPearl instance;
    /** This module's smash is queued this tick, for Hit Select's mixin (see {@link #takeAttackBypass}). */
    private static boolean attackQueued;

    // pearl
    private final ModeSetting kit;
    private final NumberSetting range;
    private final BoolSetting skipInReach;
    private final NumberSetting maxFlight;
    private final NumberSetting minHealth;
    private final BoolSetting avoidCrystals;
    private final BoolSetting targetMobs;
    // smash
    private final NumberSetting minFall;
    private final BoolSetting swapOnHit;
    // camera
    private final RangeSetting turnSpeed;
    private final NumberSetting settleTicks;
    private final BoolSetting keepView;
    private final BoolSetting swapBack;
    // render
    private final BoolSetting showPath;
    private final ColorSetting pathColor;

    /** What has been watching the players around, so where one is heading is known when the key is pressed. */
    private final BowAim eyes = new BowAim(0.7);
    private int watched;

    private Stage stage;
    private LivingEntity target;
    private Kit playing = Kit.CHASE;
    private PearlPlanner planner;
    private PearlPlanner.Plan plan;
    private int ticks;
    private int stageTick;
    private int settled;
    private final Jitter.Held settleRoll = new Jitter.Held();
    private int replans;
    private int originalSlot = -1;
    /** The slot this module picked last, so a swap back never undoes the player's own pick. */
    private int ourSlot = -1;
    /** Pearls already in the air when the click went out: none of them is this throw. */
    private java.util.Set<Integer> olderPearls = java.util.Set.of();
    private boolean offhandPearl;
    private int throwTick = -1;
    private int throwTries;
    private boolean throwConfirmed;
    private int pearlsBefore;
    private Vec3 lastPos;
    /** Our pearl's entity id once seen (−1 before), and the tick it was gone from the world (−1 while it flies). */
    private int pearlId = -1;
    private int pearlGoneTick = -1;
    /** What the player does by hand meanwhile: their own slot pick ends the sequence. */
    private final PlayerActs.Watch hands = new PlayerActs.Watch();
    private int blockedTicks;
    /** The fall since the pearl put you there, as the server counts it. */
    private double fall;
    private final ServerFall fallTrack = new ServerFall();
    private int groundTicks;
    private boolean axed;
    private boolean forwardDropped;
    /** Ticks until the slot goes back after the smash. */
    private int wait;

    @Override
    public String[] formerNames() {
        return new String[]{"Pearl Crystal"}; // until 0.9.6
    }

    public AutoPearl() {
        super("Auto Pearl", "Pearls to your opponent the fastest way there is, around walls. With a mace, it lands on "
                + "them and smashes them on the way down.", Category.COMBAT);
        instance = this;
        group("Pearl");
        kit = add(new ModeSetting("Kit", "Chase: gets you next to your opponent and leaves the rest to you. Mace: "
                + "lands on your opponent, then smashes them once you've fallen far enough. Auto: Mace while you hold "
                + "a mace, or have one in your hotbar without crystals. Otherwise Chase.",
                "Auto", "Auto", "Chase", "Mace"));
        range = add(new NumberSetting("Target range", "How far away an opponent can be, in blocks.", 48, 4, 64, 0.5)
                .unit(" blocks").formerDefault(7, 16));
        skipInReach = add(new BoolSetting("Skip if in reach", "Don't throw at an opponent you can already hit. A mace "
                + "drop is thrown from any distance.", true).visibleWhen(() -> !kit.is("Mace")));
        maxFlight = add(new NumberSetting("Max flight", "The longest pearl flight to go for, in ticks. Longer flights "
                + "give your opponent more time to move.", 60, 10, 80, 1).unit(" ticks").formerDefault(7, 40));
        minHealth = add(new NumberSetting("Min health after", "How much health you need to have left after the pearl "
                + "and any fall damage, in half hearts.", 6, 0, 20, 0.5));
        avoidCrystals = add(new BoolSetting("Avoid crystals", "Reject landings where an existing crystal could kill "
                + "you. Hidden on the 1.8 side.", true).visibleWhen(() -> !LegacyMode.active()));
        targetMobs = add(new BoolSetting("Target mobs", "Also target hostile mobs.", false));

        group("Smash");
        minFall = add(new NumberSetting("Min fall", "How far to fall before the smash. If you can't fall that far "
                + "before you land, it smashes at the last moment instead.", 2.5, 1.6, 6, 0.1).unit(" blocks")
                .visibleWhen(this::maceSide));
        swapOnHit = add(new BoolSetting("Swap on the hit", "Hold your sword or axe on the way and switch to the mace "
                + "right as you hit, so the smash gets its charge and can crit. Off: the mace comes out as you "
                + "throw.", true)
                .visibleWhen(this::maceSide));

        group("Camera");
        turnSpeed = add(new RangeSetting("Turn speed", "How fast the camera turns, in degrees per second. It starts "
                + "fast and slows down as it lines up.", 400, 2000, 50, 3000, 10).unit("°/s").logScale());
        settleTicks = add(new NumberSetting("Settle time", "Ticks the camera must be on the throw before the pearl is "
                + "released.", 0, 0, 5, 1).formerDefault(7, 1));
        keepView = add(new BoolSetting("Keep view", "Keep your screen where you're looking while your player turns. "
                + "Others still see you turn, and some servers flag it.", false));
        swapBack = add(new BoolSetting("Swap back", "Return to your previous slot after the throw, or after the smash.",
                true));

        group("Render");
        showPath = add(new BoolSetting("Show path", "Draw the planned pearl path and landing spot.", true));
        pathColor = add(new ColorSetting("Path color", 0xFF7DD3FC).visibleWhen(showPath::get));
        addVisuals("Labels the landing with its flight time and distance, and the fall for a smash.");
        advanced("Max flight", "Min health after", "Settle time");
    }

    private boolean maceSide() {
        return !kit.is("Chase") && !LegacyMode.active();
    }

    @Override
    protected boolean announcesToggle() {
        return false;
    }

    /**
     * Once per client tick, on or off: a throw is led by how someone has been moving, and by the time the key is
     * pressed it is too late to start watching. Only with a key set, as nothing else presses it mid-fight.
     */
    public static void watch() {
        AutoPearl m = instance;
        if (m == null) return;
        if (mc.player == null || mc.level == null) {
            m.eyes.clear();
            return;
        }
        if (!m.isEnabled() && m.keybind.get() < 0) return;
        double r = m.range.get() + WATCH_MARGIN;
        List<LivingEntity> near = new ArrayList<>();
        for (Player p : mc.level.players()) if (p != mc.player && PearlPlanner.plannable(p)) near.add(p);
        if (m.targetMobs.get()) {
            for (LivingEntity e : mc.level.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(r),
                    e -> e instanceof net.minecraft.world.entity.monster.Enemy && PearlPlanner.plannable(e))) {
                near.add(e);
            }
        }
        near = BowAim.nearest(near, e -> mc.player.distanceToSqr(e), r);
        if (m.target != null && PearlPlanner.plannable(m.target) && !near.contains(m.target)) near.add(m.target);
        m.eyes.tick(near, m.watched++);
    }

    /** Whether a chase is throwing right now: its pearl is the player's own, for Auto Hit Crystal to follow. */
    static boolean chasing() {
        AutoPearl m = instance;
        return m != null && m.isEnabled() && m.stage == Stage.FLY && m.playing == Kit.CHASE;
    }

    /** Whether a smash of this module's is on its way: Auto Shield keeps the shield down for it. */
    static boolean smashComing() {
        AutoPearl m = instance;
        return m != null && m.isEnabled() && m.playing == Kit.MACE && (m.stage == Stage.FLY || m.stage == Stage.DROP);
    }

    /** Takes the flag that this tick's attack click is this module's smash (see {@link AutoMace#takeAttackBypass}). */
    public static boolean takeAttackBypass() {
        boolean queued = attackQueued;
        attackQueued = false;
        return queued;
    }

    // =====================================================================================================
    // Start and stop
    // =====================================================================================================

    @Override
    protected void onEnable() {
        stage = null;
        planner = null;
        plan = null;
        ticks = 0;
        settled = 0;
        replans = 0;
        throwTick = -1;
        throwTries = 0;
        throwConfirmed = false;
        ourSlot = -1;
        olderPearls = java.util.Set.of();
        pearlId = -1;
        pearlGoneTick = -1;
        blockedTicks = 0;
        groundTicks = 0;
        axed = false;
        offhandPearl = false;
        info = null;
        hands.reset();
        if (mc.player == null || mc.level == null) { // restored from the config at startup
            setEnabled(false, false);
            return;
        }
        lastPos = mc.player.position();
        // start takes the hands from whoever has them: the slot to go back to is yours, not the one it borrowed
        originalSlot = InputSim.slotToGiveBack(InputLock.heldByOther(this));
        if (mc.gui.screen() != null || Freecam.active() != null) {
            fail("close menus and freecam first");
            return;
        }
        target = pickTarget();
        if (target == null) {
            fail("no opponent within " + Math.round(range.get()) + " blocks");
            return;
        }
        if (InputLock.holder() instanceof AutoTotem || InputLock.holder() instanceof BlockClutch
                || InputLock.holder() instanceof AutoClutch || InputLock.holder() instanceof AntiVoid) {
            fail(holder() + " is saving you, try again");
            return;
        }
        playing = playing();
        if (playing == Kit.MACE && maceSlot() < 0) {
            fail("no mace in your hotbar");
            return;
        }
        if (mc.player.isPassenger()) {
            fail("can't pearl while riding");
            return;
        }
        if (mc.player.getHealth() + mc.player.getAbsorptionAmount() - 5 < minHealth.get()) {
            fail("too low on health for the pearl's 5 damage");
            return;
        }
        if (!hasPearl()) {
            fail("no ender pearls in your hotbar or offhand");
            return;
        }
        if (playing == Kit.CHASE && skipInReach.get() && inReachNow()) {
            fail(target.getName().getString() + " is already in reach");
            return;
        }
        // the player pressed the key: the hands are ours, whoever else had them
        InputLock.take(this);
        planner = new PearlPlanner(target, options(playing), eyes);
        setStage(Stage.PLAN);
    }

    /** What the pearl is for: the setting, or with Auto what you carry. There are no maces on the 1.8 side. */
    private Kit playing() {
        if (LegacyMode.active() || kit.is("Chase")) return Kit.CHASE;
        if (kit.is("Mace")) return Kit.MACE;
        return PearlRules.kit(mc.player.getMainHandItem().is(Items.MACE), maceSlot() >= 0, hasItem(Items.END_CRYSTAL));
    }

    @Override
    protected void onDisable() {
        // only stop a turn this module started: with no stage it never aimed, and the camera may be another module's
        boolean ours = stage != null && !InputLock.heldByOther(this);
        if (ours && MouseSim.active() && !MouseSim.returning()) MouseSim.stop();
        HeldView.release(this); // your player turns back onto your view
        if (forwardDropped) {
            forwardDropped = false;
            if (!BlockClutch.holdsMovementKeys()) InputSim.handBack(mc.options.keyUp);
        }
        // the player's slot goes back however it ended, unless they picked one
        if (ours && mc.player != null && swapBack.get() && ourSlot >= 0 && InputSim.selectedSlot() == ourSlot
                && originalSlot >= 0 && ourSlot != originalSlot) {
            InputSim.returnSlot(originalSlot);
        }
        ourSlot = -1;
        InputLock.release(this);
        stage = null;
        planner = null;
        plan = null;
        target = null;
        info = null;
    }

    /** Ends the sequence with a message to the player. */
    private void fail(String why) {
        chat(why);
        setEnabled(false, false);
    }

    private void setStage(Stage s) {
        stage = s;
        stageTick = ticks;
        settled = 0;
    }

    private PearlPlanner.Options options(Kit kit) {
        int mace = maceSlot();
        int density = mace < 0 ? 0 : AutoMace.density(mc.player.getInventory().getItem(mace));
        boolean avoid = avoidCrystals.get() && !LegacyMode.active(); // no crystals in 1.8
        return new PearlPlanner.Options(kit, maxFlight.intValue(), minHealth.floatValue(), avoid, minFall.get(),
                density);
    }

    // =====================================================================================================
    // The tick
    // =====================================================================================================

    @Override
    public void onPreTick() {
        attackQueued = false; // a click from last tick that the game never stepped is not this tick's
        if (stage == null) return;
        if (mc.player == null || mc.level == null) {
            setEnabled(false, false);
            return;
        }
        ticks++;
        Vec3 pos = mc.player.position();
        Vec3 before = lastPos;
        lastPos = pos;
        if (mc.player.isDeadOrDying()) {
            setEnabled(false, false);
            return;
        }
        if (InputLock.lost(this)) {
            if (stage == Stage.PLAN || stage == Stage.AIM) chat("stopped: " + holder() + " is using your hands");
            setEnabled(false, false);
            return;
        }
        hands.poll();
        if (hands.picked()) {
            // their key is only handled later this tick, so the slot held now still looks like ours: keep off it
            ourSlot = -1;
            fail("stopped: you switched slots");
            return;
        }
        if (ticks > TIMEOUT) {
            fail("took too long");
            return;
        }
        if (mc.gui.screen() != null && stage != Stage.FLY) {
            fail("a menu opened");
            return;
        }
        if (keepView.get()) HeldView.hold(this, profile());
        switch (stage) {
            case PLAN -> plan();
            case AIM -> aim();
            case FLY -> fly(before, pos);
            case DROP -> drop();
            case BACK -> {
                if (--wait <= 0) setEnabled(false, false); // which gives the slot back
            }
        }
    }

    // ---- plan ----------------------------------------------------------------------------------------

    private void plan() {
        if (!targetValid()) {
            fail("the opponent is gone");
            return;
        }
        if (!hasPearl()) {
            fail("no ender pearls in your hotbar or offhand");
            return;
        }
        boolean finished = planner.step(PLAN_BUDGET);
        PearlPlanner.Plan best = planner.best();
        // the camera and the pearl don't wait for the search: the final throw is usually close to the best so far
        if (best != null) MouseSim.aim(best.yaw(), best.pitch(), profile(), false);
        if (best != null && planner.worthIt(best) && !pearlInHand()) selectPearl();
        if (!finished) {
            info = "planning";
            return;
        }
        if (best == null || !planner.worthIt(best)) {
            fail(best == null ? "no pearl reaches " + target.getName().getString() + " safely from here"
                    : "no pearl gets you closer than you are");
            return;
        }
        plan = best;
        info = null;
        setStage(Stage.AIM);
        aim(); // the pearl comes out in this same tick
    }

    // ---- aim and throw -------------------------------------------------------------------------------

    private void aim() {
        if (!targetValid()) {
            fail("the opponent is gone");
            return;
        }
        if (!pearlInHand()) {
            MouseSim.aim(plan.yaw(), plan.pitch(), profile(), true);
            if (!selectPearl()) fail("no ender pearls in your hotbar or offhand");
            return; // the pick is handled by the game later this tick
        }
        ItemStack pearl = offhandPearl ? mc.player.getOffhandItem() : mc.player.getMainHandItem();
        boolean cooling = mc.player.getCooldowns().isOnCooldown(pearl);
        if (cooling && mc.player.getCooldowns().getCooldownPercent(pearl, 0f) > 0.5f) {
            fail("ender pearl on cooldown");
            return;
        }
        PearlPlanner.Plan now = planner.follow(plan);
        if (now == null || !planner.worthIt(now)) {
            again("it no longer lands");
            return;
        }
        plan = now;
        MouseSim.aim(plan.yaw(), plan.pitch(), profile(), true);
        // the throw as the server will fly it: the exact view the camera is on, from where you stand now
        PearlPlanner.Plan here = planner.from(mc.player.getYRot(), mc.player.getXRot());
        double spare = CLOSE_ENOUGH + PATIENCE * (ticks - stageTick);
        if (here == null || here.landing().cost() > plan.landing().cost() + spare) {
            settled = 0;
            if (ticks - stageTick > LINE_UP) again("the camera couldn't line up the throw");
            return;
        }
        double chance = here.landing().chance();
        // with none at all there is something in the way, and the nearest landing is what is left
        if (playing == Kit.MACE && chance > 0 && chance < LIKELY && ticks - stageTick < WAIT_FOR_IT) {
            settled = 0;
            info = "waiting for a clean throw"; // a strafe is easiest to read right after it turned
            return;
        }
        // Settle time with the sub-tick jitter, rolled once per still streak (the tick it began keys it)
        if (++settled <= settleRoll.ticks(settleTicks.intValue(), ticks - settled)) return;
        if (cooling) {
            info = "pearl cooldown";
            return;
        }
        if (mc.player.isUsingItem()) {
            info = "using an item";
            return;
        }
        if (clickTaken()) {
            info = "something clickable in the way";
            if (++blockedTicks > 4) {
                blockedTicks = 0;
                again("something clickable is in the way");
            }
            return;
        }
        pearlsBefore = countPearls();
        olderPearls = ownPearlIds(); // a pearl thrown by hand a moment ago is not this throw
        if (!InputSim.use()) {
            fail("the use key has no bind");
            return;
        }
        plan = here;
        throwTick = ticks;
        throwConfirmed = false;
        info = null;
        setStage(Stage.FLY);
    }

    /**
     * Whether what is under the crosshair would take the use click for itself: a chest, a door, a villager, a boat. A
     * player or a monster passes it on to the pearl.
     */
    public static boolean clickTaken() {
        HitResult look = Crosshair.current();
        if (look instanceof EntityHitResult e) {
            return !(e.getEntity() instanceof Player)
                    && !(e.getEntity() instanceof net.minecraft.world.entity.monster.Enemy);
        }
        return look instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && AnchorSequence.isClickable(mc.level.getBlockState(b.getBlockPos()));
    }

    /** The throw stopped working: search again from here, a few times. */
    private void again(String why) {
        if (replans++ >= 3) {
            fail("no pearl: " + why);
            return;
        }
        planner = new PearlPlanner(target, options(playing), eyes);
        setStage(Stage.PLAN);
    }

    // ---- flight --------------------------------------------------------------------------------------

    private void fly(Vec3 before, Vec3 pos) {
        if (!throwConfirmed) {
            ItemStack pearl = offhandPearl ? mc.player.getOffhandItem() : mc.player.getMainHandItem();
            boolean gone = countPearls() < pearlsBefore || ownPearl() != null
                    || (pearl.is(Items.ENDER_PEARL) && mc.player.getCooldowns().isOnCooldown(pearl));
            // the count and the cooldown are the client's own prediction, there the tick after the click; in creative
            // neither changes, and only the pearl itself (a round trip later) shows the throw went out
            int patience = mc.player.hasInfiniteMaterials() ? 20 : 3;
            if (!gone) {
                if (ticks - throwTick < patience) return;
                if (throwTries++ < 1) setStage(Stage.AIM); // the click didn't take: once more
                else fail("the throw didn't go out");
                return;
            }
            throwConfirmed = true;
            if (playing == Kit.CHASE || plan.landing().chance() <= 0) {
                setEnabled(false, false); // it is on its way, with no smash to wait for: the rest is the player's
                return;
            }
            selectForFlight(); // charges while the pearl flies
        }
        // our pearl, followed once it shows up: the server removes it in the tick it teleports you, so its removal is
        // the landing even when the teleport is too short to tell from walking
        if (pearlId < 0) {
            var e = ownPearl();
            if (e != null) pearlId = e.getId();
        } else if (pearlGoneTick < 0) {
            var e = mc.level.getEntity(pearlId);
            if (e == null || e.isRemoved()) pearlGoneTick = ticks;
        }
        // the teleport: a jump between two ticks that movement can't explain, or the pearl gone a tick ago with no jump
        // since (a short teleport, or one that came in with the removal)
        double jump = before == null ? 0 : pos.distanceTo(before);
        double moving = mc.player.getDeltaMovement().length();
        if (jump > Math.max(1.6, moving * 2 + 0.6) || pearlGoneTick >= 0 && ticks > pearlGoneTick) {
            fall = 0; // the pearl reset it
            fallTrack.reset();
            fallTrack.update(mc.player, 0, AutoMace.keyPush()); // from here on it is counted by the tick
            setStage(Stage.DROP);
            lineUp();
            dropSprint();
            return;
        }
        if (ticks - throwTick > plan.landing().ticks() + 40) {
            fail("the pearl never landed");
            return;
        }
        // meanwhile, turn to where they'll be from where you'll be
        if (targetValid()) {
            Vec3 eye = plan.landing().feet().add(0, mc.player.getEyeHeight(), 0);
            MaceAim.View view = MaceAim.view(eye, target.getBoundingBox().getCenter());
            MouseSim.aim(view.yaw(), view.pitch(), profile(), false);
        }
        info = "pearl in flight";
    }

    // ---- the smash -----------------------------------------------------------------------------------

    /** Falling onto them: the crosshair stays on them, and the smash goes out once there is enough fall behind it. */
    private void drop() {
        if (!targetValid()) {
            fail("the opponent is gone");
            return;
        }
        fall = fallTrack.update(mc.player, fall, AutoMace.keyPush());
        groundTicks = mc.player.onGround() ? groundTicks + 1 : 0;
        if (groundTicks > 1) {
            fail("no smash on " + target.getName().getString() + ": you landed first");
            return;
        }
        int mace = maceSlot();
        if (mace < 0) {
            fail("no mace in your hotbar");
            return;
        }
        info = String.format(java.util.Locale.ROOT, "fell %.1f", fall);
        boolean ready = handsReady() && Crosshair.hits(Crosshair.current(), target);
        if (ready && !axed && shieldUp()) {
            int axe = axeSlot();
            if (axe >= 0) { // the smash would be blocked: the axe takes the shield down for it, a tick ahead
                axed = click(axe);
                lineUp();
                return;
            }
        }
        if (ready && PearlRules.hitNow(fall, minFall.get(), nextTickBetter())) {
            if (!click(mace)) {
                fail("the attack key has no bind");
                return;
            }
            attackQueued = true;
            info = null;
            if (MouseSim.active() && !MouseSim.returning()) MouseSim.stop();
            wait = Math.max(1, Jitter.ticks(2));
            setStage(Stage.BACK);
            return;
        }
        lineUp();
        dropSprint();
    }

    /** Puts a slot in hand by its key and clicks attack, in one input step: the key is handled first. */
    private boolean click(int slot) {
        if (mc.options.keyAttack.isUnbound()) return false;
        if (InputSim.selectedSlot() != slot) {
            InputSim.selectSlot(slot);
            ourSlot = slot;
        }
        return InputSim.click(mc.options.keyAttack);
    }

    /** Turns to where they will be from where you will be at the next tick's click. */
    private void lineUp() {
        Vec3 step = target.position().subtract(target.xo, target.yo, target.zo);
        AABB now = target.getBoundingBox(), next = now.move(step);
        Vec3 eye = mc.player.getEyePosition(1f).add(mc.player.getDeltaMovement());
        double reach = mc.player.entityInteractionRange();
        if (next.contains(eye)) return; // inside them everything is a hit, and there is no way to look at them
        Vec3 point = MaceAim.aimPoint(now, next, eye, step, 1, reach);
        MaceAim.View view = MaceAim.facing(next, eye, point, mc.player.getYRot(), reach, mc.player.getDeltaMovement());
        // the fall is over in a few ticks, so the turn is never slower than it takes
        MouseSim.aim(view.yaw(), view.pitch(), new MouseSim.Profile(Math.max(turnSpeed.highFloat(), 900f),
                Math.max(turnSpeed.lowFloat(), 300f), 22f, 0.08f, 0f, 0f, 1e9f), true);
    }

    /**
     * Whether the next tick is a better one to smash on: still in reach, and further down with a crit in it, which
     * takes some more room under you ({@link PearlRules#crits}).
     */
    private boolean nextTickBetter() {
        Vec3 move = mc.player.getDeltaMovement();
        AABB then = mc.player.getBoundingBox().move(move);
        double fallen = (move.y - 0.08) * 0.98; // the move after it, which the server is one ahead of
        if (!mc.level.noBlockCollision(mc.player, mc.player.getBoundingBox().expandTowards(move))
                || !mc.level.noBlockCollision(mc.player, then.expandTowards(0, (fallen - 0.08) * 0.98, 0))) {
            return false;
        }
        Vec3 step = target.position().subtract(target.xo, target.yo, target.zo);
        double next = Math.sqrt(target.getBoundingBox().move(step).distanceToSqr(mc.player.getEyePosition().add(move)));
        return next <= mc.player.entityInteractionRange() - 0.2;
    }

    /** Lets go of forward for the fall: a hit while sprinting is never a crit. */
    private void dropSprint() {
        if (forwardDropped || !mc.player.isSprinting() || BlockClutch.holdsMovementKeys()) return;
        InputSim.setKey(mc.options.keyUp, false);
        forwardDropped = true;
    }

    /** Whether they hold a shield up at you. */
    private boolean shieldUp() {
        return target instanceof Player p && AutoStunSlam.shieldUpAt(p);
    }

    private boolean handsReady() {
        if (mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed()) return false;
        if (mc.player.isUsingItem() || mc.player.isHandsBusy()) return false;
        // the game drops an attack click right after a swing at nothing
        return ((dev.erebus.client.mixin.MinecraftAccess) mc).erebus$missTime() <= 0;
    }

    /** What is held while the pearl flies: a weapon that charges for the smash, or the mace itself. */
    private void selectForFlight() {
        int slot = -1;
        if (swapOnHit.get()) {
            slot = slotOf(s -> s.is(ItemTags.SWORDS));
            if (slot < 0) slot = axeSlot();
        }
        if (slot < 0) slot = maceSlot();
        if (slot < 0 || slot == InputSim.selectedSlot()) return;
        InputSim.selectSlot(slot);
        ourSlot = slot;
    }

    private static int maceSlot() {
        return slotOf(s -> s.is(Items.MACE));
    }

    private static int axeSlot() {
        return slotOf(s -> s.is(ItemTags.AXES));
    }

    // =====================================================================================================
    // Helpers
    // =====================================================================================================

    private LivingEntity pickTarget() {
        Targets.Found f = Targets.find(range.get(), targetMobs.get(), false, false, "");
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity le : f.list()) {
            if (le instanceof Player p && TriggerBot.spared(p)) continue;
            if (le.isPassenger()) continue;
            // the one you're looking at, then the closest
            double s = Targets.angleTo(le) * 0.5 + mc.player.distanceTo(le) * 2;
            if (s < bestScore) {
                bestScore = s;
                best = le;
            }
        }
        return best;
    }

    private boolean targetValid() {
        return PearlPlanner.plannable(target) && target.level() == mc.level && mc.player.distanceTo(target) <= range.get() + 16;
    }

    private boolean inReachNow() {
        return targetValid() && reachTo(target) <= mc.player.entityInteractionRange() - 0.1 && Targets.visible(target);
    }

    /** From your eyes to the nearest point of their hitbox: how the game measures attack reach. */
    private static double reachTo(LivingEntity le) {
        return Math.sqrt(le.getBoundingBox().distanceToSqr(mc.player.getEyePosition()));
    }

    private MouseSim.Profile profile() {
        return new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), 16f, 0.06f, 0f, 0f, 1e9f);
    }

    private String holder() {
        String h = InputLock.holderName();
        return h == null ? "another module" : h;
    }

    /** Whether a pearl is ready to throw: in the main hand, or in the offhand with nothing in the main hand to use first. */
    private boolean pearlInHand() {
        if (mc.player.getMainHandItem().is(Items.ENDER_PEARL)) {
            offhandPearl = false;
            return true;
        }
        if (mc.player.getOffhandItem().is(Items.ENDER_PEARL) && passive(mc.player.getMainHandItem())) {
            offhandPearl = true;
            return true;
        }
        return false;
    }

    /** Whether there is a pearl to throw, in the hotbar or the offhand (without picking it). */
    private boolean hasPearl() {
        return hotbarSlot(Items.ENDER_PEARL) >= 0 || mc.player.getOffhandItem().is(Items.ENDER_PEARL);
    }

    /** Gets a pearl ready: the hotbar's by its number key (picked later this tick), or the offhand's. */
    private boolean selectPearl() {
        if (pearlInHand()) return true;
        int slot = hotbarSlot(Items.ENDER_PEARL);
        if (slot >= 0) {
            InputSim.selectSlot(slot);
            ourSlot = slot;
            offhandPearl = false;
            return true;
        }
        if (mc.player.getOffhandItem().is(Items.ENDER_PEARL)) {
            // the main hand would use its own item first: put something passive there
            for (int i = 0; i < 9; i++) {
                if (passive(mc.player.getInventory().getItem(i))) {
                    InputSim.selectSlot(i);
                    ourSlot = i;
                    offhandPearl = true;
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean passive(ItemStack s) {
        return s.isEmpty() || s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES) || s.is(ItemTags.PICKAXES) || s.is(ItemTags.SHOVELS)
                || s.is(ItemTags.HOES) || s.is(Items.MACE) || s.is(Items.TOTEM_OF_UNDYING);
    }

    private static int hotbarSlot(net.minecraft.world.item.Item item) {
        return slotOf(s -> s.is(item));
    }

    /** The first hotbar slot with such an item, or −1. */
    private static int slotOf(Predicate<ItemStack> wanted) {
        for (int i = 0; i < 9; i++) if (wanted.test(mc.player.getInventory().getItem(i))) return i;
        return -1;
    }

    private static boolean hasItem(net.minecraft.world.item.Item item) {
        return hotbarSlot(item) >= 0 || mc.player.getOffhandItem().is(item);
    }

    /**
     * This throw's pearl near where it was thrown from, or null. The oldest one still flying: one thrown by hand
     * after the click is younger, and must never stand in for it.
     */
    private net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl ownPearl() {
        AABB around = mc.player.getBoundingBox().inflate(24);
        net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl oldest = null;
        for (var e : mc.level.getEntitiesOfClass(net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl.class,
                around)) {
            if (e.getOwner() == mc.player && e.tickCount < 30 && !olderPearls.contains(e.getId())
                    && (oldest == null || e.tickCount > oldest.tickCount)) oldest = e;
        }
        return oldest;
    }

    /** Every pearl of ours in the air right now, for the throw about to go out to be told apart from them. */
    private java.util.Set<Integer> ownPearlIds() {
        java.util.Set<Integer> ids = new java.util.HashSet<>();
        for (var e : mc.level.getEntitiesOfClass(net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl.class,
                mc.player.getBoundingBox().inflate(24))) {
            if (e.getOwner() == mc.player) ids.add(e.getId());
        }
        return ids;
    }

    private static int countPearls() {
        int n = mc.player.getOffhandItem().is(Items.ENDER_PEARL) ? mc.player.getOffhandItem().getCount() : 0;
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (s.is(Items.ENDER_PEARL)) n += s.getCount();
        }
        return n;
    }

    // =====================================================================================================
    // Render
    // =====================================================================================================

    @Override
    public void onRenderWorld(WorldRender ctx) {
        PearlPlanner.Plan p = plan;
        if (!showPath.get() || p == null || (stage != Stage.AIM && stage != Stage.FLY)) return;
        int c = pathColor.get();
        double[] path = p.path();
        if (path != null) {
            for (int i = 3; i + 2 < path.length; i += 3) {
                Gizmos.line(new Vec3(path[i - 3], path[i - 2], path[i - 1]), new Vec3(path[i], path[i + 1], path[i + 2]), c, 2f)
                        .setAlwaysOnTop();
            }
        }
        Vec3 f = p.landing().feet();
        float w = mc.player == null ? 0.3f : mc.player.getBbWidth() / 2, h = mc.player == null ? 1.8f : mc.player.getBbHeight();
        AABB box = new AABB(f.x - w, f.y, f.z - w, f.x + w, f.y + h, f.z + w);
        dev.erebus.client.render.Visuals.glowBox(box, c, 1.8f, 0x50);
    }

    @Override
    public void onRenderOverlay(dev.erebus.client.gui.Ui ui) {
        PearlPlanner.Plan p = plan;
        if (!visuals() || p == null || mc.gui.hud.isHidden() || (stage != Stage.AIM && stage != Stage.FLY)) return;
        PearlPlanner.Landing l = p.landing();
        String detail = String.format(java.util.Locale.ROOT, "%.1f s · %.1f blocks away%s", l.ticks() / 20.0, l.away(),
                l.fall() > 0 ? String.format(java.util.Locale.ROOT, " · smash from %.1f", l.fall()) : "");
        dev.erebus.client.render.Visuals.label(ui, l.feet().add(0, 2.3, 0), dev.erebus.client.render.font.Icon.TARGET, "Pearl", detail,
                pathColor.get());
    }

    @Override
    public String suffix() {
        if (info != null) return info;
        return stage == null ? null : switch (stage) {
            case PLAN -> "planning";
            case AIM -> "aiming";
            case FLY -> "in flight";
            case DROP -> "falling";
            case BACK -> "smash";
        };
    }
}
