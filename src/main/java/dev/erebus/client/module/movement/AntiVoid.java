package dev.erebus.client.module.movement;

import dev.erebus.client.input.CameraStyle;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.HeldViewKeys;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.AutoPearlCatch;
import dev.erebus.client.module.combat.AutoPot;
import dev.erebus.client.module.combat.AutoTotem;
import dev.erebus.client.module.combat.pearl.PearlPhysics;
import dev.erebus.client.module.combat.teams.Teams;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts;
import dev.erebus.client.module.movement.antivoid.DeferRules;
import dev.erebus.client.module.movement.antivoid.FallWatch;
import dev.erebus.client.module.movement.antivoid.Footing;
import dev.erebus.client.module.movement.antivoid.PlanBudget;
import dev.erebus.client.module.movement.antivoid.ThrowReceipt;
import dev.erebus.client.module.movement.antivoid.VoidFall;
import dev.erebus.client.module.movement.antivoid.VoidPearlPlanner;
import dev.erebus.client.module.movement.antivoid.VoidPearlPlanner.Landing;
import dev.erebus.client.module.movement.antivoid.VoidPearlPlanner.Sight;
import dev.erebus.client.module.movement.antivoid.VoidRules;
import dev.erebus.client.module.movement.antivoid.VoidSave;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.util.Ping;
import dev.erebus.client.util.Sidebar;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Saves a fall into the void with an ender pearl. Each tick in the air the fall is forecast with the game's own air
 * physics ({@link VoidFall}); when it ends below the height that kills you ({@link VoidRules#killHeight}),
 * {@link VoidSave} finds the throw that lands you on standable ground soonest, planned from where you will be once the
 * camera has turned to it, and keeps it aimed at that ground while you drop.
 *
 * <p>No throw goes out for a fall the keys you hold still land, nor for the arc of your own jump, nor while you wear an
 * elytra. Block Clutch and your own steering get the first go, for as long as a pearl would still land you somewhere a
 * moment later ({@link FallWatch}). Then the number key picks the pearl, the camera turns, and the use key is clicked
 * on the first tick the view as it is does what the throw was planned for: the game sends that very view with the
 * click, and the pearl takes on your last move. The movement keys are held up from the start of the throw until you
 * stand again, as they would push you off the line and, once there, off the edge. The slot and the view go back 2 ticks
 * after the click. Real input only; the hands are held with {@link InputLock}.
 */
public final class AntiVoid extends Module {
    /** What Void kill height is out of the box: BedWars1058's. Only counts in a BedWars game. */
    private static final double BEDWARS_KILL_HEIGHT = -1;
    /** The fall is forecast this far ahead: enough for a drop through a whole world. */
    private static final int MAX_FALL_TICKS = 240;
    /** Ticks between the use click and the swap back: the server takes the click first. */
    private static final int SWAP_BACK_TICKS = 2;
    /** Ticks past the ping in which the server's answer to a click still counts as on time. */
    private static final int ANSWER_SLACK = 4;
    /** Ticks after landing in which a movement key held all along stays up, so it can't walk you off again. */
    private static final int SETTLE_TICKS = 10;
    /** The longest the movement keys are held up for one throw. */
    private static final int KEYS_UP_TICKS = 100;
    /** Push of the keys in the air, a tick ({@code Player.getFlyingSpeed}): walking and sprinting. */
    private static final double AIR_PUSH = 0.02, AIR_PUSH_SPRINTING = 0.026;
    /** A knock this many ticks before you leave the ground makes the take-off its own, not your jump. */
    private static final int KNOCK_TICKS = 2;
    /** How long a BedWars sidebar counts after it was last seen, and how often it is read. */
    private static final int BEDWARS_TICKS = 200, SIDEBAR_EVERY = 20;
    private static final double PEARL_SEARCH = 96;
    private static final float EASE = 16f;
    private static final boolean DEBUG = Boolean.getBoolean("erebus.antivoid.debug");
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("Erebus");

    private static AntiVoid instance;
    /** Whether the search has been run once for the game's compiler (see {@link VoidSave#warmUp}). */
    private static boolean warm;

    private final NumberSetting killHeight;
    private final NumberSetting pearlRange;
    private final NumberSetting planBudget;
    private final RangeSetting turnSpeed;
    private final BoolSetting swapBack;
    private final BoolSetting logThrows;

    private enum Phase { IDLE, AIM, THROWN }

    private final VoidSave save = new VoidSave();
    private ClientLevel level;
    private Phase phase = Phase.IDLE;
    /** Where you last stood on safe ground. */
    private double homeX;
    private double homeZ;
    /** The height you last stood at in this world. */
    private double stoodAt = Double.POSITIVE_INFINITY;
    /** The height you left the ground at, and whether it was with a jump of your own. */
    private double takeOffY;
    private boolean ownJump;
    private boolean wasOnGround;
    private int sinceKnock = 100;
    private boolean voidAhead;
    private double killY = Double.NEGATIVE_INFINITY;
    private int bedwarsFor;
    private int age;
    /** Ticks in which your pearl may not have shown up yet: no second one goes out meanwhile. */
    private int holdOff;
    private int aimTicks;
    private int thrownTicks;
    private int pearlsBefore;
    private final ThrowReceipt receipt = new ThrowReceipt();
    /**
     * The server cancelled a throw of this fall. The cooldown shown is then not the server's, which takes the next
     * click at once, and views on a block are left out, as they are what it cancels.
     */
    private boolean refused;
    private float startYaw;
    private float startPitch;
    private int originalSlot = -1;
    private int ourSlot = -1;
    /** Whether the use and attack keys are held up for the throw. */
    private boolean clicksHeldBack;
    /** The movement keys held up, how long for, and how long you have been down again. */
    private final List<KeyMapping> keysUp = new ArrayList<>();
    private int keysUpTicks;
    private int settled;
    /** Why nothing is being thrown while idle, or null. */
    private String why;
    private String logged;

    public AntiVoid() {
        super("Anti Void", "Throws an ender pearl to the safe ground it lands you on soonest when a fall into the void "
                + "would kill you and Block Clutch can't save it, with real number-key, camera and use input.",
                Category.MOVEMENT);
        instance = this;
        group("Trigger");
        killHeight = add(new NumberSetting("Void kill height", "Height below which the server kills you. -1 is what "
                + "BedWars1058 uses and counts only while the sidebar shows a BedWars game; anywhere else it stands "
                + "for the bottom of the world. Any other height counts everywhere.",
                BEDWARS_KILL_HEIGHT, -128, 320, 1));
        pearlRange = add(new NumberSetting("Pearl range", "The longest pearl flight to consider, in ticks.",
                VoidPearlPlanner.DEFAULT_MAX_FLIGHT, 10, 80, 1).unit(" ticks"));
        group("Throw");
        turnSpeed = add(new RangeSetting("Turn speed", "Camera turn speed in degrees per second. Starts at the high "
                + "end and eases to the low end as it lines up.", 700, 1000, 100, 1500, 10).unit("°/s"));
        swapBack = add(new BoolSetting("Swap back", "Put the slot you held before the throw back afterwards.", true));
        planBudget = add(new NumberSetting("Plan budget", "How long all planning of a throw may take in one "
                + "tick, in milliseconds. What doesn't fit goes on next tick. What a tick can't do without is done "
                + "either way, so it can run over, most of all at low values.",
                2, 1, 5, 0.5).unit(" ms"));
        group("Troubleshooting");
        logThrows = add(new BoolSetting("Log throws", "Write what it sees and decides for each fall to the game log "
                + "(logs/latest.log): the forecast, the throw, the click, and why none went out. Turn it on, play "
                + "until it misses, and send the log with your report. Off by default.", false));
    }

    /** A void fall is forecast and a throw is planned or under way: the Bedwars Intel sheet closes for it. */
    public static boolean needs() {
        AntiVoid m = instance;
        return m != null && m.isEnabled() && m.voidAhead && (m.save.busy() || m.phase != Phase.IDLE);
    }

    /** The server set your motion (a hit, a blast): what follows is no jump of your own. */
    public static void knocked() {
        AntiVoid m = instance;
        if (m == null) return;
        m.sinceKnock = 0;
        m.ownJump = false;
    }

    private void log(String text, Object... args) {
        if (DEBUG || logThrows.get()) LOG.info("Anti Void: " + String.format(Locale.ROOT, text, args));
    }

    @Override
    protected void onEnable() {
        level = mc.level;
        reset();
    }

    @Override
    protected void onDisable() {
        release(false);
        giveKeysBack();
        reset();
    }

    /** Has the search compiled in the background once a world is there: the first fall may come at any moment. */
    private static void warmUp() {
        if (warm) return;
        warm = true;
        Thread t = new Thread(VoidSave::warmUp, "Erebus Anti Void warm-up");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private void reset() {
        save.clear();
        phase = Phase.IDLE;
        holdOff = 0;
        receipt.clear();
        refused = false;
        voidAhead = false;
        ownJump = false;
        wasOnGround = false;
        takeOffY = mc.player == null ? 0 : mc.player.getY();
        bedwarsFor = 0;
        why = null;
        logged = null;
    }

    @Override
    public void onPreTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null) {
            release(false);
            giveKeysBack();
            return;
        }
        if (level != mc.level) { // home, plan and slots belong to the old world
            level = mc.level;
            release(false);
            giveKeysBack();
            reset();
            homeX = 0;
            homeZ = 0;
            stoodAt = Double.POSITIVE_INFINITY;
        }
        warmUp();
        age++;
        if (holdOff > 0) holdOff--;
        noteGround(p);
        killY = VoidRules.killHeight(killHeight.get(), BEDWARS_KILL_HEIGHT, inBedwars(), stoodAt,
                mc.level.getMinY());
        keepKeysUp(p);
        // a screen open, or another module taking the hands: the pearl must not stay in hand
        if (phase != Phase.IDLE && (mc.screen != null || InputLock.lost(this))) {
            log("throw dropped: %s", mc.screen != null ? "a screen opened" : "hands lost to " + InputLock.holderName());
            boolean aiming = phase == Phase.AIM;
            release(false);
            if (aiming) giveKeysBack(); // a pearl already thrown still needs you to keep still
        }
        checkThrow(p);
        if (phase == Phase.THROWN) {
            thrown(p);
            if (phase != Phase.AIM) return;
        }
        tick(p);
        if (!Objects.equals(why, logged)) {
            if (why != null) log("%s, y=%.2f motion=%.2f,%.2f,%.2f", why, p.getY(), p.getDeltaMovement().x,
                    p.getDeltaMovement().y, p.getDeltaMovement().z);
            logged = why;
        }
    }

    /** Looks out for the server cancelling the last throw: then the next one can go out at once. */
    private void checkThrow(LocalPlayer p) {
        if (!receipt.pending() || !receipt.cancelled(p.getInventory().countItem(Items.ENDER_PEARL),
                !pearlsInFlight(p).isEmpty())) return;
        log("the server cancelled the throw, trying again");
        refused = true;
        holdOff = 0;
        save.clear();
        if (phase == Phase.THROWN) phase = Phase.AIM;
    }

    /** Notes where you last stood, and whether you left it with a jump of your own. */
    private void noteGround(LocalPlayer p) {
        sinceKnock++;
        boolean ground = p.onGround();
        if (ground) {
            homeX = p.getX();
            homeZ = p.getZ();
            stoodAt = p.getY();
        }
        if (ground || p.isInWater() || p.isInLava() || p.onClimbable()) {
            takeOffY = p.getY();
            ownJump = false;
        } else if (wasOnGround && sinceKnock > KNOCK_TICKS) {
            ownJump = VoidRules.jumped(p.getDeltaMovement().y, BlockClutch.jumpPower(p), p.getGravity());
        }
        wasOnGround = ground;
    }

    /** One tick up to the click: in the air what {@link FallWatch} says, or, once a throw is on, more of its turn. */
    private void tick(LocalPlayer p) {
        boolean airborne = !p.onGround() && !p.isInWater() && !p.isInLava() && !p.onClimbable() && !p.isDeadOrDying()
                && !p.isPassenger() && BlockClutch.fallsHurt(p) && !inCobweb(p) && Freecam.active() == null;
        long began = System.nanoTime();
        VoidFall.Terrain terrain = terrain(p);
        BridgeMath.Body coast = body(p, 0, 0);
        if (phase == Phase.AIM) { // the movement keys are up: the fall is the one without them
            VoidFall.Result fall = airborne ? FallWatch.underWay(coast, held(p, coast, startYaw,
                    InputSim::heldPhysically), terrain, killY, MAX_FALL_TICKS, deadlyFall(p)) : null;
            voidAhead = fall != null;
            if (fall == null) {
                log("throw dropped: the fall lands");
                release(true);
                giveKeysBack();
                save.clear();
                return;
            }
            aim(p, planner(p, fall, terrain, 0), fall, budget());
            logCost(began);
            return;
        }
        boolean wasAhead = voidAhead;
        why = null;
        if (!airborne) {
            voidAhead = false;
            refused = false;
            save.clear();
            return;
        }
        int slot = pearlSlot(p);
        FallWatch.Call call = FallWatch.judge(new FallWatch.Look(coast, held(p, coast, p.getYRot(),
                KeyMapping::isDown), terrain, killY, MAX_FALL_TICKS, deadlyFall(p),
                p.isSprinting() ? AIR_PUSH_SPRINTING : AIR_PUSH, VoidRules.inOwnJump(ownJump, p.getY(), takeOffY),
                ElytraFly.hasWings(p), slot >= 0,
                slot >= 0 && coolingDown(p, p.getInventory().getItem(slot)), mc.screen != null,
                BlockClutch.saving(), Ping.ticks(2), this::budget), (fall, delay) -> planner(p, fall, terrain, delay),
                save, now -> pearlOnItsWay(p, now));
        voidAhead = call.ahead();
        why = call.why();
        if (voidAhead && !wasAhead) {
            log("a fall into the void, kills below %.0f, %s, pos=%.2f,%.2f,%.2f", killY, ends(call.fall()), p.getX(),
                    p.getY(), p.getZ());
        }
        if (call.now() != null || call.act() != DeferRules.Act.NONE) logCost(began);
        if (call.act() != DeferRules.Act.THROW) return;
        if (!claim()) {
            why = "hands busy";
            return;
        }
        start(p, slot, call.plan());
        aim(p, call.now(), call.fall(), call.budget());
    }

    /** Whether the server would refuse this pearl for its cooldown. */
    private boolean coolingDown(LocalPlayer p, ItemStack pearl) {
        return !refused && p.getCooldowns().isOnCooldown(pearl);
    }

    /** The fall distance from which coming down would kill you, with no armor counted. */
    private static double deadlyFall(LocalPlayer p) {
        return p.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) + p.getHealth() + p.getAbsorptionAmount();
    }

    /** How a fall with the movement keys up goes on, for the log. */
    private static String ends(VoidFall.Result fall) {
        return fall.lands() ? "lands with the keys up" : "void in " + fall.ticks() + " ticks";
    }

    /** Logs what this tick's search cost, and all of the module's work on the fall with it. */
    private void logCost(long began) {
        double search = save.takeNanos() / 1.0E6;
        log("cost: search %.2f ms, whole tick %.2f ms", search, (System.nanoTime() - began) / 1.0E6);
    }

    /** Whether you hang in a cobweb: you sink through it slowly, whatever the forecast of a free fall says. */
    private static boolean inCobweb(LocalPlayer p) {
        return mc.level.getBlockStates(p.getBoundingBox().deflate(1.0E-5)).anyMatch(b -> b.is(Blocks.COBWEB));
    }

    /**
     * Takes the hands from whoever has them, for the void is worse than a half-built bridge or a missed hit. Only a
     * totem swap, Auto Clutch's own save and a pearl catch are left to finish: they save your life too.
     */
    private boolean claim() {
        if (InputLock.tryClaim(this)) return true;
        Object holder = InputLock.holder();
        if (holder instanceof AutoTotem || holder instanceof AutoClutch || holder instanceof AutoPearlCatch) {
            return false;
        }
        log("takes the hands from %s", InputLock.holderName());
        InputLock.take(this);
        return true;
    }

    private void start(LocalPlayer p, int slot, Landing l) {
        phase = Phase.AIM;
        aimTicks = 0;
        thrownTicks = 0;
        if (!refused || !MouseSim.returning()) { // else the view is still on its way back from the first throw
            startYaw = p.getYRot();
            startPitch = p.getXRot();
        }
        originalSlot = InputSim.playerSlot(); // yours, not the blocks Block Clutch had picked
        ourSlot = slot;
        why = "throwing";
        liftKeys();
        log("throw to %.1f,%.0f,%.1f view=%.0f,%.0f from %.0f,%.0f turn=%d flight=%d %s slot=%d", l.x(), l.y(), l.z(),
                Mth.wrapDegrees(l.yaw()), l.pitch(), Mth.wrapDegrees(startYaw), startPitch, l.turn(), l.ticks(),
                merits(l), slot + 1);
    }

    /**
     * One tick of the turn: keeps the pearl in hand and the camera going to the throw from where you are now, and
     * clicks the use key once the view as it is saves you. The game handles the number key before the use key, so both
     * can go out on one tick.
     */
    private void aim(LocalPlayer p, VoidPearlPlanner now, VoidFall.Result fall, PlanBudget budget) {
        why = "throwing";
        aimTicks++;
        holdClicksBack();
        ItemStack pearl = p.getInventory().getItem(ourSlot);
        if (!pearl.is(Items.ENDER_PEARL) || coolingDown(p, pearl)) {
            log("throw dropped: no pearl to throw in slot %d", ourSlot + 1);
            drop();
            return;
        }
        InputSim.selectSlot(ourSlot);
        VoidSave.Aim aim = save.aim(now, p.getYRot(), p.getXRot(), budget);
        if (aim.at() == null && !aim.click()) {
            // hands and camera stay: the search goes on from where you are
            if (!save.hopeless()) return;
            log("throw dropped: nothing in reach any more after %d ticks, %s", aimTicks, ends(fall));
            drop();
            why = "no landing";
            return;
        }
        if (aim.at() != null) MouseSim.aim(aim.at().yaw(), aim.at().pitch(), profile(), true);
        if (!aim.click()) return;
        // the use key is up, which ends the item in use and the block being broken in this tick's input: the game drops
        // use clicks until then
        String blocked = p.isUsingItem() ? "an item is in use" : mc.gameMode.isDestroying() ? "a block is being broken"
                : takesClick(Crosshair.current()) ? "the crosshair is on something that would take it" : null;
        if (blocked != null) {
            log("click held: %s", blocked);
            return;
        }
        if (mc.options.keyUse.isUnbound()) {
            drop();
            why = "use key unbound";
            return;
        }
        pearlsBefore = p.getInventory().countItem(Items.ENDER_PEARL);
        if (!InputSim.click(mc.options.keyUse)) return;
        Landing l = aim.here();
        receipt.clicked(pearlsBefore, Ping.ticks(2) + ANSWER_SLACK);
        phase = Phase.THROWN;
        thrownTicks = 0;
        why = "thrown";
        holdOff = (l == null ? 0 : l.ticks()) + Ping.ticks(2) + 2;
        log("click after %d ticks, view=%.1f,%.1f lands in %d, %s, %s", aimTicks, Mth.wrapDegrees(p.getYRot()),
                p.getXRot(), l == null ? -1 : l.ticks(), l == null ? "no landing" : merits(l), ends(fall));
    }

    /** How good a throw is, for the log: its odds, its room where that has been counted, and what its view is on. */
    private static String merits(Landing l) {
        String room = l.room() > 0 ? " room=" + l.room() + "/" + VoidPearlPlanner.ROOM : "";
        return String.format(Locale.ROOT, "odds=%d/%d%s %s", l.odds(), VoidPearlPlanner.SAMPLES, room,
                l.clear() ? "clear view" : "view on a block");
    }

    /** The ticks after the click: tries again if the game dropped it, else gives slot and view back. */
    private void thrown(LocalPlayer p) {
        thrownTicks++;
        ItemStack pearl = p.getInventory().getItem(ourSlot);
        // the client takes the pearl off the stack and starts the cooldown as it sends the throw
        if (thrownTicks == 1 && p.getInventory().countItem(Items.ENDER_PEARL) >= pearlsBefore
                && !p.getCooldowns().isOnCooldown(pearl)) {
            log("the game dropped the click, trying again");
            receipt.clear(); // nothing was sent, so the server's silence must not count as a cancelled throw
            holdOff = 0;
            thrownTicks = 0;
            phase = Phase.AIM;
            return;
        }
        if (thrownTicks == 1) {
            log("pearl thrown");
            giveClicksBack();
        }
        if (thrownTicks >= SWAP_BACK_TICKS) {
            release(true);
            save.clear();
        }
    }

    /** Gives a throw up before its click, with everything back. */
    private void drop() {
        release(true);
        giveKeysBack();
        save.clear();
    }

    /** Whether a use click on this would go to it instead of throwing the pearl. */
    private static boolean takesClick(HitResult hit) {
        if (hit instanceof EntityHitResult e) {
            Entity on = e.getEntity(); // these do nothing with a pearl, and the game throws it then
            return !(on instanceof Player || on instanceof Projectile || on instanceof EndCrystal
                    || on instanceof Monster || on instanceof IronGolem || on instanceof SnowGolem);
        }
        return hit instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && AutoPot.clickable(mc.level.getBlockState(b.getBlockPos()));
    }

    /**
     * Whether a pearl of yours, thrown by anyone, will land you before the void does. One just thrown is taken to until
     * the server has had time to show it.
     */
    private boolean pearlOnItsWay(LocalPlayer p, VoidPearlPlanner now) {
        List<ThrownEnderpearl> flying = pearlsInFlight(p);
        for (ThrownEnderpearl e : flying) {
            Vec3 v = e.getDeltaMovement();
            PearlPhysics.Flight f = PearlPhysics.fly(e.getX(), e.getY(), e.getZ(), new double[]{v.x, v.y, v.z},
                    MAX_FALL_TICKS, world(), false);
            if (now.saves(f, 0)) return true;
        }
        return flying.isEmpty() && holdOff > 0;
    }

    private static List<ThrownEnderpearl> pearlsInFlight(LocalPlayer p) {
        return mc.level.getEntitiesOfClass(ThrownEnderpearl.class, p.getBoundingBox().inflate(PEARL_SEARCH),
                e -> e.getOwner() == p);
    }

    // =====================================================================================================
    // Keys, slot and view
    // =====================================================================================================

    /**
     * Holds the use and attack keys up until the click: a held use key would throw the pearl along the view as it is
     * before the camera has turned, and a held attack key breaks blocks, which drops use clicks. Clicks already waiting
     * for this tick go too, yours and other modules': building away from the edge, there is nearly always one.
     */
    private void holdClicksBack() {
        clicksHeldBack = true;
        for (KeyMapping k : new KeyMapping[]{mc.options.keyUse, mc.options.keyAttack}) {
            k.setDown(false);
            while (k.consumeClick()) ;
        }
    }

    private void giveClicksBack() {
        if (!clicksHeldBack) return;
        clicksHeldBack = false;
        restore(mc.options.keyUse);
        restore(mc.options.keyAttack);
    }

    /** Takes the movement keys; {@link #keepKeysUp} holds them up from the next tick on and gives them back. */
    private void liftKeys() {
        keysUp.clear();
        keysUp.addAll(List.of(mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight));
        keysUpTicks = 0;
        settled = 0;
        for (KeyMapping k : keysUp) k.setDown(false);
    }

    /**
     * Holds the movement keys up until you stand again. A key you let go of then is yours again at once; one still held
     * from before the throw stays up a moment longer, as it would walk you straight off the edge you were put on.
     */
    private void keepKeysUp(LocalPlayer p) {
        if (keysUp.isEmpty()) return;
        // flying after a death without a death screen, as BedWars servers have it: there is nothing to land on
        if (mc.screen != null || p.isDeadOrDying() || !BlockClutch.fallsHurt(p) || ++keysUpTicks > KEYS_UP_TICKS) {
            giveKeysBack();
            return;
        }
        boolean down = phase != Phase.AIM && (p.onGround() || p.isInWater() || p.onClimbable());
        if (down && settled++ == 0) log("landed at %.2f,%.2f,%.2f", p.getX(), p.getY(), p.getZ());
        if (settled > SETTLE_TICKS) {
            giveKeysBack();
            return;
        }
        if (settled > 0) keysUp.removeIf(k -> !InputSim.heldPhysically(k));
        if (phase == Phase.IDLE && BlockClutch.holdsMovementKeys()) return; // it is steering a catch of its own
        for (KeyMapping k : keysUp) k.setDown(false);
    }

    private void giveKeysBack() {
        if (keysUp.isEmpty()) return;
        if (mc.options != null && !BlockClutch.holdsMovementKeys()) keysUp.forEach(AntiVoid::restore);
        keysUp.clear();
        settled = 0;
    }

    /** A key as the player really holds it. In a screen every key is up. */
    private static void restore(KeyMapping k) {
        if (mc.options != null) k.setDown(mc.screen == null && InputSim.heldPhysically(k));
    }

    /**
     * Ends the throw: the slot goes back (when {@code giveBack} by its key) and the view too, and the hands are let go.
     */
    private void release(boolean giveBack) {
        giveClicksBack();
        if (phase == Phase.IDLE) return;
        LocalPlayer p = mc.player;
        boolean ours = !InputLock.heldByOther(this);
        if (p != null && ourSlot >= 0 && originalSlot >= 0 && originalSlot != ourSlot
                && InputSim.selectedSlot() == ourSlot && swapBack.get()) {
            if (giveBack && ours && mc.screen == null) InputSim.selectSlot(originalSlot);
            // no key press can go out now: set the slot as the scroll wheel does
            else p.getInventory().setSelectedSlot(originalSlot);
        }
        if (ours && MouseSim.active() && !MouseSim.returning()) {
            if (giveBack && mc.screen == null && mc.mouseHandler.isMouseGrabbed()) {
                MouseSim.returnTo(startYaw, startPitch, profile(), 0, this);
            } else {
                MouseSim.stop();
            }
        }
        if (ours) InputLock.release(this);
        phase = Phase.IDLE;
        ourSlot = -1;
        originalSlot = -1;
    }

    // =====================================================================================================
    // The player and the world, for the planner
    // =====================================================================================================

    private PlanBudget budget() {
        return new PlanBudget((long) (planBudget.get() * 1_000_000.0));
    }

    private VoidPearlPlanner planner(LocalPlayer p, VoidFall.Result fall, VoidFall.Terrain terrain, int delay) {
        VoidPearlPlanner.Setup s = new VoidPearlPlanner.Setup(fall.path(), new double[]{p.xo, p.yo, p.zo},
                p.getEyeHeight(), p.getGravity(), fall.ticks(), homeX, homeZ, enemies(p), pearlRange.intValue());
        MouseSim.Profile shape = CameraStyle.shaped(profile());
        float yaw = p.getYRot(), pitch = p.getXRot();
        // the camera moves in the frames between ticks: a view asked for now is there turnTicks ticks from now
        return new VoidPearlPlanner(s, (toYaw, toPitch) -> BridgeMath.turnTicks(
                Math.hypot(Mth.wrapDegrees(toYaw - yaw), toPitch - pitch), 1, shape.ease(), shape.minSpeed(),
                shape.maxSpeed()), views(p), world(), new Ground(), terrain, killY, delay);
    }

    /**
     * What is under the crosshair of a view, by the outlines of the blocks within block reach: the ray the game picks
     * the crosshair's block with, and the one Paper tells a click on a block from a click in the air by.
     */
    private VoidPearlPlanner.Views views(LocalPlayer p) {
        double reach = p.blockInteractionRange();
        return (x, y, z, yaw, pitch) -> {
            Vec3 eye = new Vec3(x, y, z);
            BlockHitResult hit = mc.level.clip(new ClipContext(eye, eye.add(Vec3.directionFromRotation(pitch, yaw)
                    .scale(reach)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
            if (hit.getType() != HitResult.Type.BLOCK) return Sight.CLEAR;
            return refused || AutoPot.clickable(mc.level.getBlockState(hit.getBlockPos())) ? Sight.USED : Sight.BLOCK;
        };
    }

    /** You with this push of the movement keys. */
    private static BridgeMath.Body body(LocalPlayer p, double ax, double az) {
        Vec3 v = p.getDeltaMovement();
        return new BridgeMath.Body(p.getX(), p.getY(), p.getZ(), v.x, v.y, v.z, p.getGravity(), p.getBbWidth() / 2,
                p.getBbHeight(), p.getEyeHeight(), p.fallDistance, false, BridgeMath.GROUND_DRAG, ax, az);
    }

    /** You holding on to the movement keys that are down now, as the game has them or as your fingers do. */
    private static BridgeMath.Body held(LocalPlayer p, BridgeMath.Body coast, float yaw, Predicate<KeyMapping> down) {
        var o = mc.options;
        int[] k = HeldViewKeys.effective(p, axis(o.keyUp, o.keyDown, down), axis(o.keyLeft, o.keyRight, down));
        if (k[0] == 0 && k[1] == 0) return coast;
        double[] a = Edges.push(k[0], k[1], yaw, p.isSprinting() ? AIR_PUSH_SPRINTING : AIR_PUSH);
        return body(p, a[0], a[1]);
    }

    private static int axis(KeyMapping plus, KeyMapping minus, Predicate<KeyMapping> down) {
        return (down.test(plus) ? 1 : 0) - (down.test(minus) ? 1 : 0);
    }

    /** Everything a fall comes down on, slabs, stairs, carpet and water too, and the sides it is stopped by. */
    private static VoidFall.Terrain terrain(LocalPlayer p) {
        ClutchMath.Tops tops = AutoClutch.tops(p);
        CollisionContext ctx = CollisionContext.of(p);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        return new Footing(new Footing.Blocks() {
            private VoxelShape shape(int x, int y, int z) {
                return mc.level.getBlockState(pos.set(x, y, z)).getCollisionShape(mc.level, pos, ctx);
            }

            @Override
            public double topAt(int x, int y, int z, double minX, double minZ, double maxX, double maxZ,
                                double fromY) {
                return tops.topAt(x, y, z, minX, minZ, maxX, maxZ, fromY);
            }

            @Override
            public boolean covers(int x, int y, int z, double minX, double minZ, double maxX, double maxZ,
                                  double from, double to) {
                VoxelShape shape = shape(x, y, z);
                if (shape.isEmpty()) return false;
                AABB part = new AABB(minX - x, from - y, minZ - z, maxX - x, to - y, maxZ - z);
                for (AABB box : shape.toAabbs()) {
                    if (box.minY < part.maxY && box.maxY > part.minY && box.minX <= part.minX && box.maxX >= part.maxX
                            && box.minZ <= part.minZ && box.maxZ >= part.maxZ) return true;
                }
                return false;
            }

            @Override
            public double slide(int x, int y, int z, int axis, double[] box, double by) {
                VoxelShape shape = shape(x, y, z);
                if (shape.isEmpty()) return by;
                return shape.collide(Direction.Axis.VALUES[axis], new AABB(box[0] - x, box[1] - y, box[2] - z,
                        box[3] - x, box[4] - y, box[5] - z), by);
            }

            @Override
            public boolean nothing(double minX, double minZ, double maxX, double maxZ, double fromY, double toY) {
                return onlyAir(minX, minZ, maxX, maxZ, fromY, toY);
            }
        });
    }

    /**
     * Whether the chunk sections here, and a block below, hold nothing at all: true for nearly all of a fall over the
     * void, and far cheaper to ask than every block in reach.
     */
    private static boolean onlyAir(double minX, double minZ, double maxX, double maxZ, double fromY, double toY) {
        int low = Math.max(Mth.floor(toY) - 1, mc.level.getMinY()) >> 4;
        int high = Math.min(Mth.floor(fromY), mc.level.getMaxY()) >> 4;
        for (int x = Mth.floor(minX) >> 4; x <= Mth.floor(maxX) >> 4; x++) {
            for (int z = Mth.floor(minZ) >> 4; z <= Mth.floor(maxZ) >> 4; z++) {
                LevelChunk chunk = mc.level.getChunkSource().getChunk(x, z, false);
                if (chunk == null) continue;
                for (int y = low; y <= high; y++) {
                    if (!chunk.getSection(chunk.getSectionIndexFromSectionY(y)).hasOnlyAir()) return false;
                }
            }
        }
        return true;
    }

    /** Whether the sidebar shows a BedWars game, or did a moment ago (servers swap the sidebar for other pages). */
    private boolean inBedwars() {
        if (bedwarsFor > 0) bedwarsFor--;
        if (age % SIDEBAR_EVERY == 1 && sidebarHasTeams()) bedwarsFor = BEDWARS_TICKS;
        return bedwarsFor > 0;
    }

    private static boolean sidebarHasTeams() {
        return Sidebar.lines(mc.level.getScoreboard()).stream().anyMatch(line -> BedwarsTexts.teamLine(line) != null);
    }

    /** The level as the pearl's world: blocks by their colliders (a pearl that hits a player is out of our hands). */
    private PearlPhysics.World world() {
        double bottom = Math.max(killY, mc.level.getMinY());
        return new PearlPhysics.World() {
            @Override
            public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
                Vec3 from = new Vec3(fx, fy, fz);
                Vec3 to = new Vec3(tx, ty, tz);
                BlockHitResult r = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, mc.player));
                if (r.getType() == HitResult.Type.MISS) return -1;
                double len = to.subtract(from).length();
                return len < 1e-9 ? 0 : from.distanceTo(r.getLocation()) / len;
            }

            @Override
            public boolean water(double x, double y, double z) {
                return mc.level.getFluidState(BlockPos.containing(x, y, z)).is(FluidTags.WATER);
            }

            /** A pearl below every block, or where you would be dead, can't save you: stop flying it. */
            @Override
            public boolean pointless(double x, double y, double z, double vx, double vy, double vz) {
                return y < bottom && vy < 0;
            }
        };
    }

    /**
     * Ground a pearl may aim for: a sturdy top face with two blocks without collision above it. Columns are read
     * section by section, as nearly all of the world over a void is empty ones.
     */
    private static final class Ground implements VoidFall.Ground {
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private LevelChunk chunk;
        private int chunkX, chunkZ;
        private boolean read;

        @Override
        public boolean standable(int x, int y, int z) {
            if (mc.level.isOutsideBuildHeight(y) || mc.level.isOutsideBuildHeight(y + 2)) return false;
            BlockState state = mc.level.getBlockState(pos.set(x, y, z));
            if (!state.isFaceSturdy(mc.level, pos, Direction.UP)) return false;
            return free(x, y + 1, z) && free(x, y + 2, z);
        }

        private boolean free(int x, int y, int z) {
            return mc.level.getBlockState(pos.set(x, y, z)).getCollisionShape(mc.level, pos).isEmpty();
        }

        @Override
        public int next(int x, int z, int fromY, int toY) {
            if (!read || chunkX != x >> 4 || chunkZ != z >> 4) {
                read = true;
                chunkX = x >> 4;
                chunkZ = z >> 4;
                chunk = mc.level.getChunkSource().getChunk(chunkX, chunkZ, false);
            }
            if (chunk == null) return NONE;
            LevelChunkSection[] sections = chunk.getSections();
            int bottom = Math.max(toY, mc.level.getMinY());
            int y = Math.min(fromY, mc.level.getMaxY());
            while (y >= bottom) {
                LevelChunkSection section = sections[chunk.getSectionIndex(y)];
                if (section.hasOnlyAir()) {
                    y = (y >> 4 << 4) - 1;
                    continue;
                }
                if (!section.getBlockState(x & 15, y & 15, z & 15).isAir() && standable(x, y, z)) return y;
                y--;
            }
            return NONE;
        }
    }

    /** The feet of the players who are not your teammates. */
    private static List<double[]> enemies(LocalPlayer p) {
        List<double[]> out = new ArrayList<>();
        for (Player other : mc.level.players()) {
            if (other == p || Teams.mate(other)) continue;
            out.add(new double[]{other.getX(), other.getY(), other.getZ()});
        }
        return out;
    }

    private static int pearlSlot(LocalPlayer p) {
        int sel = p.getInventory().getSelectedSlot();
        if (p.getInventory().getItem(sel).is(Items.ENDER_PEARL)) return sel;
        for (int i = 0; i < 9; i++) {
            if (p.getInventory().getItem(i).is(Items.ENDER_PEARL)) return i;
        }
        return -1;
    }

    /** The turn to the throw: prompt, as the pearl has to leave on the planned tick. */
    private MouseSim.Profile profile() {
        return new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), EASE, 0.06f, 0f, 0f, 1e9f).promptly();
    }

    @Override
    public String suffix() {
        return switch (phase) {
            case IDLE -> why;
            case AIM -> "throwing";
            case THROWN -> "thrown";
        };
    }
}
