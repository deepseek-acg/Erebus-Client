package dev.erebus.client.module.movement;

import dev.erebus.client.input.CameraStyle;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.HeldView;
import dev.erebus.client.input.HeldViewKeys;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.input.TurnPace;
import dev.erebus.client.mixin.JumpDelayAccessor;
import dev.erebus.client.mixin.LocalPlayerAccess;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.AutoPearlCatch;
import dev.erebus.client.module.combat.AutoTotem;
import dev.erebus.client.module.movement.antivoid.Footing;
import dev.erebus.client.module.movement.antivoid.VoidFall;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.util.Life;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.MagmaBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Catches you on blocks when you are knocked off a bridge: towards the void, or a drop long enough to hurt. The way
 * players do it by hand (a "block clutch"): turn round, look down at the side of the bridge and place blocks out from
 * it, under where you are flying, before you are below it.
 *
 * <p>Each tick it follows your flight ({@link BridgeMath#fly}, vanilla's air physics, the first tick's drag the block's
 * when the hit lands while you stand), finds the empty cells whose tops you will pass down through, and the shortest
 * run of blocks from something solid out to one of them ({@link BridgeMath#plan}). Each block can only go on a face the
 * eye is outside of (the raycast can't reach a face from behind it), so the run is timed to your flight: you fly out
 * past the side of one block, then the next goes on it. None may go into your hitbox (the game refuses that), and the
 * last has to be down before you get there.
 *
 * <p>A knock is a hit, a shot or a blast (not fall damage, which moves you too, see {@link #hurt}), and it lasts until
 * you are down somewhere you stay. A knock that comes during a catch of your own fall, or while your keys are held up
 * after a jump, is planned again from where it throws you: the earlier plan was for the flight before the hit. When
 * holding the movement key back the way you came would land you back on the block, that is the save: the key is held
 * until you stand again, with no turn and no block ({@link #pushBackKeys}), and the block catch takes over on any tick
 * it stops being enough. A fall of your own (walking or jumping off) is only caught over the void by default (<b>Own
 * falls</b>), and only once nothing you could press would still save it (letting the keys go, or pushing back). With a
 * movement key held the fall is yours while any key press could still land it ({@link #couldLand}), so a hop along a
 * bridge or a strafe you are about to correct is never cut short. A jump nothing could land is caught at once
 * (<b>Catch timing</b>): early on there is time to put the run in block by block, level with where you jumped, where
 * the last tick a catch still works leaves one burst with nothing to spare. While you are placing, throwing or gliding
 * yourself it does wait for that last tick. A jump with no movement key held is taken over as it takes off when its
 * whole arc comes down in the void and no key in the air could change that.
 *
 * <p>The flight is followed against walls as well as floors ({@link LevelFooting}): a jump that comes up just short
 * meets the side of the far platform and drops down it, which is a fall, not a landing.
 *
 * <p>All real input: the hotbar slot picked with its number key (and put back with the scroll wheel at once), the
 * camera turned by simulated mouse movement, and a use click when the crosshair is on the face. The turn
 * goes to the nearest point of the face, only as fast as it must to be there for the block's tick ({@link TurnPace}):
 * the plan counts on the quickest one ({@link BridgeMath#turnTicks}), and the time left over goes into a calmer turn.
 * The first block even waits a few ticks for that when the catch is just as good ({@link BridgeMath#later}). After
 * each click the camera heads for the next face at once, so a run can go down a block a tick when it must. Of the
 * runs that fit, one with ticks to spare before the landing is preferred to a shorter one that needs that. The
 * movement keys are let go while it places, so you fly the way it planned. Keys, slot and view go back as soon as the
 * keys you hold would still land you on the new blocks, or at the latest when you touch down. Until the camera has
 * turned back the keys mean your own view ({@link HeldViewKeys}), so W carries on the way you were going.
 *
 * <p>A landing is planned to leave {@link BridgeMath#GOOD_MARGIN} of room in front of the player, with up to two spare
 * blocks past the run: without that room, a catch that leaves them on the edge only puts the fall off by a moment. And
 * the <b>Bridge guard</b> (always, by default) keeps them from stepping off at all: crouch on just the ticks their next
 * step would go off an edge with a long drop or the void below, so vanilla's edge stop holds them on the block. That
 * includes the ground ticks between hops: the crouch only clips that tick's step and keeps the speed, so the next jump
 * still carries its momentum. (It also crouches a sprint about to run off: a sprint off the edge is too fast for the
 * turn to catch, and held at the edge it becomes a jump.) Under <b>Keep view</b> it also checks the step your keys make
 * the way your screen looks, which is where they push once your player turns back to it. A jump off the edge can't be
 * stopped by crouching; with no movement key held it is caught at take-off when its whole arc would come down in the
 * void and nothing pressed in the air could bring it back. With <b>Keep view</b> your screen stays on your own view
 * while your player turns to place ({@link HeldView}, as in Pearl Catch), and your player turns back onto it
 * afterwards.
 */
public final class BlockClutch extends Module {
    /** Ticks of flight the plan looks at for a cell to land on: about a second covers any knockback off a bridge. */
    private static final int HORIZON = 30;
    /** Ticks of flight followed for the danger: about 200 blocks of fall. */
    private static final int FLIGHT = 120;
    /** The most blocks of one hop along a bridge, and the two above for it: it is planned many times over in a tick. */
    private static final int HOP_BLOCKS = 3, HOP_HORIZON = 14, HOP_FLIGHT = 40;
    /** Ticks after a hit's damage that a push from the server still counts as its knockback. */
    private static final int HIT_WINDOW = 15;
    /** Ticks to spare when a fall of your own is caught at the last moment it can be. */
    private static final int SPARE = 4;
    /** How far from a jump's path something to hold on to still counts as where it may be headed, in blocks. */
    private static final double HOLD_REACH = 4;
    /** Ticks one save may go without placing a block before it gives up. */
    private static final int TIMEOUT = 120;
    /** Ticks a step may be late, a normal one included, before the catch plans again from where the player is. */
    private static final int STEP_GRACE = 1;
    /** How far off its run you may drift on a hop before the run is gone by from where you are, in blocks. */
    private static final double ASTRAY = 0.05;
    /** Ticks there must be before your feet are down for a click to wait until the server has you past the face. */
    private static final int PAST_WAIT = 3;
    /** Ticks the catch keeps trying a block no run can be planned for before it lets go for Auto MLG. */
    private static final int STALL_LIMIT = 4;
    /** How fast the turn closes the gap (MouseSim's ease): 30 closes about 78% of it each tick, as Pearl Catch does. */
    private static final float EASE = 30f;
    /**
     * The ease of a turn that has time (see {@link #keepAim}). Its top speed is the lowest that arrives in time, so a
     * long tail would only make the rest of the turn faster: this one goes evenly and slows down just before the face.
     */
    private static final float PACED_EASE = 60f;
    /** The slowest a short turn to a run's next block goes, in degrees per second. */
    private static final double SLOWEST = 20;
    /** A turn of fewer degrees than this is a short one: from one block of a run to the next. */
    private static final double SHORT_TURN = 10;
    /** The ticks a short turn takes at most, with the ones kept back (see {@link #turnTime}). */
    private static final int SHORT_TURN_TICKS = 4;
    /** Degrees off the aim that still count as there when a turn is paced: well inside the face's edges. */
    private static final double PACED_TOL = 3;
    /** A turn at this speed (degrees a second) or less is easy on the eye: no need to put a block off for a slower one. */
    private static final double EASY_PACE = 450;
    /** The most ticks the first block is put off for an easier turn. */
    private static final int MAX_WAIT = 3;
    /** The look back: a gentle ease and slow end, and the seconds it takes, more for a bigger turn. */
    private static final float BACK_EASE = 12f;
    private static final float BACK_MIN = 40f;
    private static final double BACK_TOL = 5;
    private static final double BACK_SECONDS = 0.2;
    private static final double BACK_SECONDS_PER_DEGREE = 1 / 900.0;
    /**
     * Ticks after the last block's click before the slot and the view go back. NoCheatPlus's Scaffold check looks
     * at the held slot and the yaw on the server tick after each block under you, and a slot changed or a turn of
     * more than 90 degrees by then flags (ToolSwitch, Rotate) and silently cancels the next block placed within half
     * a second: the next catch's first block, or a spare one, stayed on your screen only and you fell through it.
     */
    private static final int SETTLE = 3;
    /**
     * Ticks after a block that the view and the slot wait for the next one while you bridge ({@link #bridgingOn}): two
     * hops, so a run that has ended still gives them back soon.
     */
    private static final int BRIDGE_HOLD = 24;
    /** Ticks the movement keys may be up without ending a bridge: the time between two taps. */
    private static final int KEY_GAP = 6;
    /** How far ahead the way you go has to be solid, in blocks, for a bridge to be over: a sprint jump's length. */
    private static final int BRIDGE_AHEAD = 4;
    /** Degrees of your own mouse movement, within a quarter of a second, that take the view back from a bridge. */
    private static final double HAND_BACK = 12;

    private static BlockClutch instance;

    private final NumberSetting minFall;
    private final ModeSetting ownFalls;
    private final ModeSetting timing;
    private final NumberSetting maxBlocks;
    private final BoolSetting spare;
    private final BoolSetting letGo;
    private final ModeSetting bridgeGuard;
    private final NumberSetting guardFor;
    private final RangeSetting turnSpeed;
    private final BoolSetting keepView;
    private final BoolSetting lookBack;
    private final BoolSetting swapBack;
    private final BoolSetting logCatches;

    private boolean active;
    private int ticks;
    /** Ticks since the catch started: plan step ticks count from here. */
    private int age;
    /** Tick age when the current plan was timed. */
    private int planStart;
    /** The run under way: its steps are kept in order even if a fresh plan from the air comes up short. */
    private BridgeMath.Plan catchPlan;
    /** The step of {@link #catchPlan} that goes in next. */
    private int nextStep;
    /** Ticks spent trying to place a step whose time has gone. */
    private int stalled;
    /** Whether the attack key was let go for this catch and must go back to how the player holds it. */
    private boolean attackHeldBack;
    private int originalSlot = -1;
    private int ourSlot = -1;
    private float startYaw, startPitch;
    private float aimYaw, aimPitch;
    private boolean turned;
    private boolean released;
    private boolean useHeldBack;
    /** The view is kept for this catch: Keep view is on. */
    private boolean viewKept;
    /** The keys-only save: your movement keys are held up until you land. */
    private boolean heldBack;
    /**
     * The push-back save after a knock: the movement keys held towards where you came from, when that alone lands you
     * back on the block, so nothing has to be turned to or placed. {@link #pushForward}/{@link #pushStrafe}: the keys.
     */
    private boolean pushBack;
    /** Whether a fall of your own is left to you this tick, with a save still to come. */
    private boolean holdingOff;
    private int pushForward;
    private int pushStrafe;
    private int pushTicks;
    /** Ticks the keys-only save has run: a stuck save ends and gives the keys back. */
    private int heldBackTicks;
    /** Whether the four movement keys were put up by the save (and must go back to how you hold them). */
    private boolean keysHeldBack;
    /** This catch holds the view; another module's held view is used without taking it from them. */
    private boolean viewOwned;
    /** Whether a finished catch still holds your view, between hops while you bridge on ({@link #bridgingOn}). */
    private boolean viewBridging;
    /** Ticks another module has held the hands while this catch waited for them. */
    private int handsLost;
    /** This catch is a fall of your own, not a knock: a lost run may be saved by holding the keys back. */
    private boolean ownCatch;
    private int placed;
    /** Ticks on the ground since touching down during a catch: the spare block gets a few. */
    private int downTicks;
    /** Whether this tick acts on a spare block, and how many have gone in this catch. */
    private boolean padding;
    private int spares;
    /** The player's tick count the bridge guard stays on until, after a catch: -1 when it isn't timed. */
    private int guardUntil = -1;
    /** Notices a respawn, which ends the guard after a catch: its tick is the old player's. */
    private final Life life = new Life();
    /** Whether the bridge guard is holding crouch down now. */
    private boolean guarding;
    /** Set by a knock (a hit's motion, an explosion), until you are down somewhere you stay. */
    private boolean knocked;
    /**
     * The knock has had the player off the ground. The motion comes in before the tick it moves them, while they still
     * stand where they were hit: a landing is only a landing once the knock has lifted them.
     */
    private boolean knockFlew;
    /** The tick the last knock came in. */
    private int knockAt;
    /** The feet height on the last tick on the ground: no run above it is placed. */
    private double takeOffY = Double.NaN;
    /** The on-ground state last tick: the tick after it is a take-off. */
    private boolean wasOnGround;
    /** The player's tick count at the last damage from something (a hit, a shot): -1 for none. */
    private int hitAt = -1;
    /** Knocks (a hit's motion, a blast) counted as they arrive; {@link #knocksHandled}: how many a decision saw. */
    private int knocks;
    private int knocksHandled;
    /** The player's tick count when a wind charge of their own (or Auto MLG's) was last on cooldown: -1 for none. */
    private int ownChargeAt = -1;
    /** The tick of the last block's click, for {@link #SETTLE}. */
    private int lastClickAt = Integer.MIN_VALUE / 2;
    /** The tick the server last moved you, and the ticks after it that no block is clicked. */
    private int movedAt = Integer.MIN_VALUE / 2;
    private static final int MOVED_WAIT = 2;
    /** The last answer to whether only a run above the take-off was left, and its tick (asked every 10 ticks). */
    private boolean tooHigh;
    private int tooHighAt = Integer.MIN_VALUE / 2;
    /** A slot and a view to go back to once the last block has settled ({@link #SETTLE}); -1 / false when none. */
    private int settleSlot = -1;
    private int settleOurSlot = -1;
    private boolean settleLook;
    /** The {@link #backYaw} of this catch so far, NaN before there is one. */
    private double wayBack = Double.NaN;
    /** Blocks a tick below which the way you move says nothing about where you are going. */
    private static final double WAY_SPEED = 0.05;
    /** The view the last catch turned away from: the movement keys mean it until the camera is back. */
    private float settleYaw, settlePitch;
    /** Whether the last catch was of a jump or step of your own: the next may follow at once ({@link #bridgingOn}). */
    private boolean bridging;
    /** Whether this catch came right behind another of your own hops ({@link #hopsOn}). */
    private boolean hopping;
    /** Whether this catch leaves the movement keys down: a hop along a bridge that works with them. */
    private boolean riding;
    /** The {@link #age} from which a catch that leaves the movement keys down lets go of them after all. */
    private int rideUntil;
    /** The turns sent to the server, so that no two blocks go in after the same one. */
    private final YawSteps yawSteps = new YawSteps();
    /** The tick a movement key was last held. */
    private int keysAt = Integer.MIN_VALUE / 2;
    /** The camera at the last tick the view waited, to see how far your own mouse has moved it since. */
    private float heldYaw, heldPitch;
    /** Built on first use: an ItemStack cannot be made before the item components are bound (unit tests load modules first). */
    private static ItemStack windCharge;

    private static ItemStack windCharge() {
        if (windCharge == null) windCharge = new ItemStack(Items.WIND_CHARGE);
        return windCharge;
    }
    /** One line per catch start and first air tick, with {@code -Derebus.clutch.debug=true}, to see what it decided. */
    private static final boolean DEBUG = Boolean.getBoolean("erebus.clutch.debug");
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("Erebus");
    private String why;
    /** The knock the catch log last wrote the surroundings for, so they go in once per knock. */
    private int loggedKnock = -1;
    /** Ticks after a knock the catch log follows it for, tick by tick. */
    private static final int TRACE_TICKS = 20;
    /** The tick the last catch finished on: the log follows the ticks after it, where the bridge guard takes over. */
    private int caughtAt = -1000;
    /** This tick's answers about cells, for the planner's many questions about the same few. */
    private final Long2ByteOpenHashMap cells = new Long2ByteOpenHashMap();

    public BlockClutch() {
        super("Block Clutch", "Saves you by placing blocks under you when you get knocked off a bridge or jump into "
                + "the void.", Category.MOVEMENT);
        instance = this;
        group("When");
        minFall = add(new NumberSetting("Min fall", "Minimum fall length in blocks (the void always counts). Falls of 4 "
                + "or more blocks hurt.", 6, 4, 40, 1).unit(" blocks"));
        ownFalls = add(new ModeSetting("Own falls", "Whether to save you when you walk or jump off yourself. Void: "
                + "over the void and falls that would kill you. Void and drops: also over drops of at least Min fall. "
                + "Off: only when you get knocked off. Only when nothing you press could save you.",
                "Void", "Void", "Void and drops", "Off"));
        timing = add(new ModeSetting("Catch timing", "When to start on a jump you can't make. Right away: as soon as "
                + "nothing you press would land it, placing blocks as you go. Last moment: as late as it can, all in "
                + "one go. It always waits while you're placing by hand, holding a pearl or wind charge, or wearing an "
                + "elytra.", "Right away", "Right away", "Last moment")
                .visibleWhen(() -> !ownFalls.is("Off")));
        group("Placing");
        maxBlocks = add(new NumberSetting("Max blocks", "Maximum blocks one catch can place. Six covers Knockback II "
                + "with room to spare.", 6, 1, 8, 1));
        spare = add(new BoolSetting("Spare block", "Place up to two extra blocks if you'd land close to the edge.",
                true));
        letGo = add(new BoolSetting("Let go of movement", "Release your movement keys while it saves you, so you "
                + "follow the planned path. While you bridge, it lets go of them for a moment when that helps "
                + "either way.", true));
        bridgeGuard = add(new ModeSetting("Bridge guard", "Sneaks for you so you can't walk off a bridge. Always: all "
                + "the time. After catches: only for a moment after a save. Off: never.",
                "Always", "Always", "After catches", "Off"));
        guardFor = add(new NumberSetting("Guard for", "How long the bridge guard stays active after a catch. Used only "
                + "with After catches.", 3, 0, 10, 0.5).unit(" s").visibleWhen(() -> bridgeGuard.is("After catches")));
        group("Camera");
        turnSpeed = add(new RangeSetting("Turn speed", "The fastest it may turn to the bridge, in degrees per "
                + "second. It turns slower when there's time.", 300, 2400, 60, 3600, 10).unit("°/s").logScale());
        keepView = add(new BoolSetting("Keep view", "Keep your screen where you're looking while your player turns to "
                + "place blocks.",
                false));
        lookBack = add(new BoolSetting("Look back", "Return to your original view afterwards.", true)
                .visibleWhen(() -> !keepView.get()));
        swapBack = add(new BoolSetting("Swap back", "Return to your original hotbar slot afterwards.", true));
        group("Troubleshooting");
        logCatches = add(new BoolSetting("Log catches", "Write what it does to logs/latest.log. Turn this on and send "
                + "the log if you want to report a missed save.",
                false));
        advanced("Catch timing", "Spare block", "Guard for", "Log catches");
    }

    /** Whether the catch log is written: Log catches, or the erebus.clutch.debug system property. */
    private boolean logging() {
        return DEBUG || logCatches.get();
    }

    @Override
    public void migrateSettings(com.google.gson.JsonObject saved) {
        ClutchSettings.migrate(saved);
    }

    /** Whether it is catching a fall now: Auto MLG waits for it. */
    public static boolean catching() {
        BlockClutch m = instance;
        return m != null && m.isEnabled() && m.active;
    }

    /**
     * Whether it still means to save this fall: catching it, pushing you back or holding the keys up, or holding off
     * because you can still steer back or a catch will still work a little later. Anti Void leaves it the first go.
     */
    public static boolean saving() {
        BlockClutch m = instance;
        return m != null && m.isEnabled() && (m.active || m.pushBack || m.heldBack || m.holdingOff);
    }

    /**
     * Whether it is saving a fall or in the middle of a bridge, between two hops too, when it holds no hands: Scaffold
     * and Fast Place leave the blocks to it meanwhile, as two modules placing at once are two sets of clicks to
     * explain.
     */
    public static boolean busy() {
        BlockClutch m = instance;
        if (m == null || !m.isEnabled()) return false;
        if (m.active || m.pushBack || m.heldBack || m.holdingOff) return true;
        LocalPlayer p = mc.player;
        int since = p == null ? Integer.MAX_VALUE : p.tickCount - m.lastClickAt;
        return m.bridging && since >= 0 && since <= BRIDGE_HOLD;
    }

    /**
     * Whether a catch or its keys-up save is steering the movement keys now: W Tap, Velocity, Wind Jump and Auto Mace
     * leave them alone meanwhile. The keys go back when the catch or the save ends.
     */
    public static boolean holdsMovementKeys() {
        BlockClutch m = instance;
        return m != null && m.isEnabled() && (m.active || m.keysHeldBack);
    }

    /**
     * The player took damage. The server sends the player's motion after any damage that isn't drowning
     * (LivingEntity.hurtServer marks them hurt), fall damage and a cactus included, so only damage from something (an
     * attacker, an arrow, a blast) makes the motion after it a knock.
     */
    public static void hurt(DamageSource source) {
        BlockClutch m = instance;
        if (m == null || !m.isEnabled() || mc.player == null) return;
        if (source.getEntity() != null || source.getDirectEntity() != null || source.getSourcePosition() != null) {
            m.hitAt = mc.player.tickCount;
        }
    }

    /**
     * The server set the player's motion: a knock if a hit came just before. A hit while the last one's hurt time still
     * shields you sends no damage of its own but still knocks, hence the window; the motion the game sends after your
     * own moves (a mace's bounce, a spear's lunge) comes with no damage at all.
     */
    public static void moved() {
        BlockClutch m = instance;
        if (m == null || !m.isEnabled() || mc.player == null || m.hitAt < 0) return;
        int since = mc.player.tickCount - m.hitAt;
        if (since >= 0 && since <= HIT_WINDOW) m.knock();
    }

    /**
     * An explosion pushed the player: a knock, unless it is the burst of their own wind charge (a wind charge jump).
     * A wind charge burst is told by its sound, so an enemy hit in the last few ticks cannot make the player's own burst
     * count as a knock; a blast that hurts (a crystal, an anchor) sends its damage first.
     */
    public static void blasted(ClientboundExplodePacket packet) {
        BlockClutch m = instance;
        if (m == null || !m.isEnabled() || mc.player == null) return;
        int now = mc.player.tickCount;
        boolean windBurst = packet.explosionSound().map(h -> h.value() == SoundEvents.WIND_CHARGE_BURST.value()).orElse(false);
        boolean ownCharge = m.ownChargeAt >= 0 && now - m.ownChargeAt >= 0 && now - m.ownChargeAt <= 30;
        if (windBurst && ownCharge) return;
        m.knock();
    }

    /** A knock came in: its flight is not one of the player's own until they have been in the air and come down. */
    private void knock() {
        knocked = true;
        knocks++;
        knockFlew = false;
        knockAt = mc.player.tickCount;
    }

    /**
     * Whether a knock may be called over because the player is down: once it has lifted them, or a few ticks on when
     * it never did (a ceiling, a knock with no lift). On its own tick they still stand where they were hit, and a
     * knock ended there left the flight to the own-fall rules: a strafe key held through it carried them off the
     * bridge, and the catch waited for the last moment, or never came with Own falls off. A knock from before a respawn
     * (which restarts the tick count) is long over.
     */
    private boolean knockSettled(LocalPlayer p) {
        int since = p.tickCount - knockAt;
        return knockFlew || since < 0 || since > 2;
    }

    @Override
    protected void onEnable() {
        reset();
        clearSettle();
        takeOffY = Double.NaN;
        wasOnGround = false;
        knocked = false;
        hitAt = -1;
        ownChargeAt = -1;
        heldBack = false;
        pushBack = false;
        keysHeldBack = false;
    }

    @Override
    protected void onDisable() {
        if (active) finish(true, false);
        if (viewBridging) {
            viewBridging = false;
            HeldView.release(this);
        }
        if (settleSlot >= 0 && mc.player != null && InputSim.selectedSlot() == settleOurSlot && mc.gui.screen() == null) {
            InputSim.scrollTo(settleSlot);
        }
        // a view still waiting to settle goes back now too, as Look back always did when the module was turned off
        if (settleLook && mc.player != null) lookBack();
        clearSettle();
        restoreAttackKey();
        if (heldBack || pushBack) {
            heldBack = false;
            pushBack = false;
            giveKeysBack();
        }
        stopGuarding();
        guardUntil = -1;
        InputLock.release(this);
    }

    @Override
    public String suffix() {
        return why;
    }

    @Override
    public void onPreTick() {
        tick();
        if (logging()) trace();
    }

    private void tick() {
        holdingOff = false;
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null) {
            clearSettle();
            if (active) finish(false, false);
            if (heldBack || pushBack) {
                heldBack = false;
                pushBack = false;
                giveKeysBack();
            }
            return;
        }
        if (life.renewed(p)) guardUntil = -1;
        if (InputSim.heldPhysically(mc.options.keyUp) || InputSim.heldPhysically(mc.options.keyDown)
                || InputSim.heldPhysically(mc.options.keyLeft) || InputSim.heldPhysically(mc.options.keyRight)) {
            keysAt = p.tickCount;
        }
        varyTurn(p);
        settle(p);
        if (MouseSim.returningFor(this)) { // your mouse may have moved the view it goes back to
            settleYaw = MouseSim.goal()[0];
            settlePitch = MouseSim.goal()[1];
        }
        if (settleLook || MouseSim.returningFor(this)) HeldViewKeys.heading(p, settleYaw);
        else if (active && turned && !viewKept && lookBack.get()) HeldViewKeys.heading(p, startYaw);
        else HeldViewKeys.headingOver();
        if (active) {
            holdAttackBack();
            age++; // elapsed ticks count even while another module holds the hands for a few ticks
        }
        if (heldBack && knocks != knocksHandled) {
            // hit while the keys were held up after a jump of your own: that save was for the arc you jumped, and the
            // knock has thrown it away. Give the keys back and catch the knock like any other, from where you are now
            if (logging()) LOG.info("Block Clutch: knocked during the keys-up save, catching the knock");
            heldBack = false;
            giveKeysBack();
        }
        if (heldBack) {
            // the keys-only save: hold the four movement keys up until you land (or the save has to end)
            // another module's hands (the camera, slot and use keys) do not stop the save: the four movement keys are
            // not part of that lock, and holding them up is the whole save
            if (p.isDeadOrDying() || mc.gui.screen() != null || Freecam.active() != null
                    || !saveEligible(p) || ++heldBackTicks > 200) {
                if (logging()) LOG.info("Block Clutch: keys-up save ended ({} ticks)", heldBackTicks);
                heldBack = false;
                giveKeysBack();
                why = null;
                return;
            }
            boolean down = stopped(p);
            if (down) {
                if (logging()) LOG.info("Block Clutch: keys-up save landed ({} ticks)", heldBackTicks);
                heldBack = false;
                giveKeysBack();
                why = "caught";
                guardEdge(p);
                return;
            }
            holdKeysBack();
            why = "held back";
            return;
        }
        if (pushBack && pushBackTick(p)) return;
        cells.clear();
        padding = false;
        if (knocks != knocksHandled) {
            knocksHandled = knocks;
            if (active) {
                // hit during a catch: its run was timed to the flight before the hit. Plan the knock's own catch from
                // where you are now, keys let go as for any knock
                if (logging()) LOG.info("Block Clutch: knocked during a catch (own={}), planning again", ownCatch);
                ownCatch = false;
                catchPlan = null;
                nextStep = 0;
                stalled = 0;
            }
        }
        // the feet height they leave the ground at, and the tick they leave it: the previous tick's end state. Water, a
        // ladder and lava count as standing for the height: a fall out of them starts at the new feet height
        boolean onGround = p.onGround();
        if (!active && (onGround || p.isInWater() || p.isInLava() || p.onClimbable())) takeOffY = p.getY();
        boolean leftGround = wasOnGround && !onGround;
        wasOnGround = onGround;
        if (knocked && !onGround) knockFlew = true;
        if (!active) {
            holdViewBetweenHops(p);
            guardEdge(p);
        }
        // the screen stays on your view while your player turns to place: renewed every tick of the catch
        else if (keepView.get() || viewKept) {
            if (viewOwned && HeldView.engaged() && HeldView.owner() != this) {
                // another module took the view: use its view as it is, do not fight for it or stop the catch (the keys
                // and the planner go by the player's own yaw, whichever view is held)
                if (logging()) LOG.info("Block Clutch: view taken by {}, using it", HeldView.owner());
                viewOwned = false;
            }
            if (!HeldView.engaged() || HeldView.owner() == this) {
                HeldView.hold(this, profile());
                viewOwned = true;
            }
            // else: another module holds the view; use it as it is and do not take it from them
        }
        // the throw's cooldown (WindChargeItem.use) outlasts the flight down to a burst at your feet
        if (p.getCooldowns().isOnCooldown(windCharge())) ownChargeAt = p.tickCount;
        boolean down = stopped(p);
        if (down && !p.onGround()) clearKnock(); // water, a ladder: the knock is over

        if (active && InputLock.lost(this)) { // another module took the hands: it handles slot and view now
            if (InputLock.holder() != null || !InputLock.tryClaim(this)) {
                if (++handsLost <= 3) {
                    if (logging()) LOG.info("Block Clutch: hands held by {}, waiting", InputLock.holderName());
                    return; // a totem swap or a quick action: wait, the fall goes on
                }
                if (logging()) LOG.info("Block Clutch: hands lost to {}", InputLock.holderName());
                if (ownCatch) { // a fall of your own: keep the keys up to the ground even with another's hands
                    letGoOfMovement();
                    released = false;
                    finish(false, false);
                    startHeldBack();
                    return;
                }
                finish(false, false);
                return;
            }
            handsLost = 0; // the lock is free again: take the hands back and go on
        } else if (active) {
            handsLost = 0;
        }
        if (active) {
            if (++ticks > TIMEOUT) {
                if (logging()) LOG.info("Block Clutch: gave up after {} ticks placed={} down={}", ticks,
                        placed, down);
                why = "gave up";
                if (ownCatch && !down) {
                    // hold the keys up to the ground instead of giving them back into the fall
                    letGoOfMovement();
                    released = false;
                    finish(true, false);
                    startHeldBack();
                    return;
                }
                finish(true, false);
                return;
            }
        }
        if (active && placed > 0 && down && p.getDeltaMovement().y <= 0) {
            // on the new blocks (or caught by something else): the spare block if it is due in the next few ticks, then
            // everything back, the bridge guard sees to the slide
            if (p.onGround() && ++downTicks <= BridgeMath.SPARE_TICKS + BridgeMath.MAX_SPARES) {
                boolean passing = passingBy(p);
                if (!passing) riding = false; // walked on into, the last block's edge comes before the block does
                int slot = blockSlot(p);
                BridgeMath.Plan extra = passing ? null : spareBlock(p, slot, body(p), world(p));
                int left = Math.max(0, BridgeMath.SPARE_TICKS + 1 - downTicks);
                if (extra != null && extra.first().tick() <= left) {
                    act(p, slot, extra);
                    return;
                }
                // the last block of a run can be the one the slide ends on: it goes in even though the feet are down.
                // Going on you need it only where the landing's own move already took you past the edge
                if (slot >= 0 && catchPlan != null && nextStep < catchPlan.steps().size()
                        && catchPlan.steps().get(nextStep).tick() - (age - planStart) <= left
                        && (passing ? overNothing(p)
                        : !safe(BridgeMath.fly(body(p), world(p), java.util.List.of(), FLIGHT), body(p), world(p),
                        false))) {
                    int before = placed;
                    BridgeMath.Step s = catchPlan.steps().get(nextStep);
                    act(p, slot, catchPlan, s, age - planStart >= s.tick());
                    if (placed > before) {
                        nextStep++;
                        // going on, this block is the landing's and the next hop is the next catch's: carried on, this
                        // catch kept its count of blocks from hop to hop, and with the movement keys held (Let go of
                        // movement off) a long bridge ran into Max blocks, or a plan made on the ground, and fell
                        var o = mc.options;
                        if (passing || pressed(o.keyUp, o.keyDown) != 0 || pressed(o.keyLeft, o.keyRight) != 0) {
                            why = "caught";
                            finish(true, true);
                            guardEdge(p);
                        }
                    }
                    return;
                }
            }
            why = "caught";
            finish(true, true);
            guardEdge(p);
            return;
        }
        // down on the edge you jumped from before a block went in: the crouch keeps you there. Going on with the catch
        // held the guard off and slid you off the edge at a walk, with the next block's cell already under your feet
        // (only with something still under you: the step you land with can already have taken you past the edge)
        if (active && ownCatch && placed == 0 && p.onGround() && p.getDeltaMovement().y <= 0 && guardOn(p)
                && !overNothing(p)) {
            why = null;
            finish(true, true);
            guardEdge(p);
            return;
        }
        if (!eligible(p)) {
            if (active) {
                finish(true, false);
                guardEdge(p);
            } else {
                why = null;
            }
            return;
        }
        int slot = blockSlot(p);
        BridgeMath.Body body = body(p);
        BridgeMath.World world = world(p);
        BridgeMath.Flight flight = BridgeMath.fly(body, world, java.util.List.of(), FLIGHT);
        boolean own = !knocked && !active;
        // steering yourself (a movement key down): you are moving on purpose, and the forecast cannot know the
        // correction you will make in the air or what you jump for (a pearl, a wind charge, a clutch of your own)
        boolean steering = pressed(mc.options.keyUp, mc.options.keyDown) != 0
                || pressed(mc.options.keyLeft, mc.options.keyRight) != 0;
        // about to jump off the edge with no way back: plan for the whole arc now instead of when steering back can no
        // longer save it, when the blocks that would give room to spare may not fit any more. Only a jump with no
        // movement key held, and only when nothing you can press in the air would bring you down safe (letting the
        // keys go, pushing back). A jump you steer (a diagonal jump off a lone block into open air, a hop along a
        // bridge) is never taken over as it leaves the ground: it stays yours until the last tick a catch still works
        boolean leap = false;
        double power = jumpPower(p);
        if (own && !steering && p.onGround() && mc.options.keyJump.isDown() && !p.isInWater() && !p.isInLava()
                && !p.isPassenger() && !p.onClimbable()
                && p.level().noCollision(p, p.getBoundingBox().move(0, power, 0))) {
            BridgeMath.Body jumped = jumpBody(p, body, power);
            BridgeMath.Flight f = BridgeMath.fly(jumped, world, java.util.List.of(), FLIGHT);
            if (dangerous(f) && !canSteerBack(p, jumped, world)) {
                body = jumped;
                flight = f;
                leap = true;
            }
        }
        // the first tick in the air: the velocity the game really left (0.3332 up after a jump's 0.42 impulse is spent)
        // starts the catch even when the jump key was not seen, and it plans from that real body
        if (!leap && !active && !steering && BridgeMath.tookOff(leftGround, p.getDeltaMovement().y, knocked,
                p.isInWater(), p.isInLava(), p.onClimbable(), p.isPassenger())) {
            BridgeMath.Flight real = BridgeMath.fly(body, world, java.util.List.of(), FLIGHT);
            boolean danger = dangerous(real) && !canSteerBack(p, body, world);
            if (logging()) LOG.info("Block Clutch: first air tick vy={} dangerous={} takeOffY={}",
                    p.getDeltaMovement().y, danger, takeOffY);
            if (danger) {
                flight = real;
                leap = true;
            }
        }
        if (!leap && goodEnough(p, flight, body, world, own)) {
            if (active && placed > 0) {
                BridgeMath.Plan extra = passingBy(p) ? null : spareBlock(p, slot, body, world);
                if (extra != null) { // a landing on the edge of the last block: one more past it
                    act(p, slot, extra);
                    return;
                }
                // the run is down: give everything back now if the keys you hold would still land you on it, else keep
                // still until you are down (a key held into the fall can push you past the end of the last block)
                if (!letsGo() || goodEnough(p, BridgeMath.fly(withHeldKeys(p, body), world, java.util.List.of(),
                        FLIGHT), body, world, false)) {
                    why = "caught";
                    finish(true, true);
                    guardEdge(p);
                    return;
                }
                letGoOfMovement();
                keepAim(SETTLE);
                return;
            }
            if (active) { // caught some other way before a block went down
                finish(true, true);
                guardEdge(p);
            }
            // a knock you come down from safely with the keys let go, but the keys you hold carry you off the edge (a
            // strafe through a hit along a bridge): hold them up until you land, the way a catch would let go of them
            // (from the knock's own tick: the keys push hardest on that last tick on the ground)
            if (!active && knocked && letGo.get() && !(p.onGround() && knockSettled(p)) && saveEligible(p)
                    && !safe(BridgeMath.fly(withHeldKeys(p, body), world, java.util.List.of(), FLIGHT), body, world,
                    false)) {
                if (logging()) LOG.info("Block Clutch: the held keys carry the knock off, keys up until landing");
                startHeldBack();
                return;
            }
            if (p.onGround() && knockSettled(p)) clearKnock(); // down where you stay: the knock is over
            why = null;
            return;
        }
        // A fall of your own is only caught once it is really a fall: not while you are still on the ground (stairs,
        // the edge before a step), and not while you are only stepping down a block, with a floor within a step below
        // the height you left the ground at. The floor lookup follows stair collision shapes, so the lower half of a
        // stair under the hitbox counts even though the block's upper step is above your feet.
        if (own && BridgeMath.ownFallIsWalked(p.onGround(), leap, body, world, takeOffY)) {
            why = null;
            return;
        }
        // the plan is for the flight it will steer: once it starts, the movement keys are let go
        BridgeMath.Body planned = BridgeMath.catchBody(body, letsGo());
        // your own fall: yours to stop while steering back still can, unless the catch has to start now or never
        // crouched on the ground (or Scaffold working the crouch key), vanilla's edge back-off keeps you on: the
        // forecast doesn't know that
        // steering yourself: the fall stays yours for as long as you could still save it. Once no key could land it
        // any more (a gap too wide) the catch starts at once, and the blocks go down one by one as you fly over them;
        // left to the last tick it could still work, they all went down in a burst, and often too late. Where that is
        // not sure yet, or you have a plan of your own (ownPlan), it does wait for that last tick (laterTurnTicks)
        // right behind another catch with the way on still held, you are bridging and won't turn back: waiting to see
        // took the first ticks of every hop, and the block then had to go in late, under a view of its own
        boolean goingOn = steering && !p.onGround() && bridgingOn(p);
        boolean steerable = own && (p.onGround() && (InputSim.sneakKeyDown() || AutoBridge.steering())
                || !goingOn && canSteerBack(p, body, world));
        // asked only where it decides anything (a plan is the costly part of a tick)
        boolean later = own && !leap && !p.onGround() && steering != steerable
                && (!steering || timing.is("Last moment") || ownPlan(p) || couldLand(p, body))
                && laterCatch(p, planned, world);
        // with a key still sending you off the edge, a fall you could steer out of is only left to you for as long as a
        // catch could be made after it: once turning back no longer worked there was often no time left for half a turn
        // of the camera and a block, or no block in reach
        if (steerable && steering && !p.onGround() && !laterCatch(p, planned, world)) steerable = false;
        boolean yours = !leap && own && (steerable || steering && later);
        if (yours && (p.onGround() || steering || later)) {
            holdingOff = !p.onGround() && (steerable || slot >= 0);
            why = null;
            return;
        }
        if (knocked && !active && startPushBack(p, body, world)) return;
        boolean voidBelow = !flight.lands() || flight.at(flight.land())[1] < mc.level.getMinY();
        double okFall = p.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) + 1;
        // a run under way keeps its next step: once the knock has lifted the player into the air, a fresh plan can be
        // shorter or gone, and dropping the run there is how a far catch comes up short
        if (active && catchPlan != null && nextStep < catchPlan.steps().size()) {
            followRun(p, slot, planned, world, okFall, down);
            return;
        }
        // with no block in the hotbar the keys-only save below is still possible: it needs no block
        BridgeMath.Plan plan = null;
        // hopping along a bridge the keys stay down for as long as that suits the next block: let go of for every one,
        // you slowed to a drift, the next face was still right under you when its block had to go in, and the camera
        // went down to it and back up on every hop
        // with Let go of movement off as well: the keys held through a whole hop kept speeding you up, so the block
        // under the landing could only go in a tick before it, from straight down, and Intave flagged about half of
        // such bridges as Scaffold; with the keys let go of for part of a hop where that helps, none was flagged
        if (slot >= 0 && !active && own && goingOn && passingBy(p)) {
            BridgeMath.Hop hop = hop(p, body, world, maxBlocks.get().intValue(), okFall);
            if (hop != null && hop.plan() == null) { // it comes down on the bridge once they are let go
                why = null;
                if (hop.keys() == 0) startHeldBack();
                return;
            }
            if (hop != null) {
                plan = hop.plan();
                planned = body.letGoAfter(hop.keys());
                riding = true;
                rideFor(hop.keys());
            }
        }
        if (plan == null && slot >= 0) plan = plan(p, planned, world, maxBlocks.get().intValue(), okFall);
        if (plan == null && slot >= 0 && riding) {
            riding = false;
            planned = coast(body);
            plan = plan(p, planned, world, maxBlocks.get().intValue(), okFall);
        }
        if (plan == null) {
            if (active) {
                // the catch has lost its run. A fall of your own ends with the movement keys up until the ground: a key
                // given back into the fall only pushes you further out, whether or not the shorter arc is forecast to
                // land well. (A knock's keys were let go by the catch and are given back as before.)
                if (ownCatch) {
                    BridgeMath.Body free = BridgeMath.coast(body);
                    BridgeMath.Flight f = BridgeMath.fly(free, world, java.util.List.of(), FLIGHT);
                    if (logging()) LOG.info("Block Clutch: plan lost, keys up (lands safely={})",
                            saveSafe(f, free, world, okFall));
                    letGoOfMovement();
                    released = false; // the keys stay up: finish must not give them back
                    finish(true, false);
                    startHeldBack();
                    return;
                }
                finish(false, false);
            }
            // lost on the way down: the view and slot stay where they got to, for another try or Auto MLG, instead
            // of turning back up for nothing
            // only a run above the take-off was left: say so, instead of looking like a plain failure. That takes a
            // second whole plan, so it is asked only now and then: a long fall out of reach planned twice every tick,
            // and the ticks it held up delayed the game's replies to the server's pings (a ping-spoof flag on Matrix)
            if (p.tickCount - tooHighAt < 0 || p.tickCount - tooHighAt >= 10) {
                tooHighAt = p.tickCount;
                tooHigh = !Double.isNaN(takeOffY) && BridgeMath.plan(planned, world, this::turnTicks,
                        maxBlocks.get().intValue(), okFall, p.blockInteractionRange(), HORIZON, FLIGHT,
                        spare.get() && spares == 0) != null;
            }
            why = slot < 0 ? "no blocks" : tooHigh ? "too high" : yours ? null : "out of reach";
            if (logging() && slot >= 0 && !yours && tracing(p)) {
                logMiss(p, planned, world, flight, okFall);
            }
            return;
        }
        if (!active) {
            if (!claim(voidBelow || flight.fall() >= p.getHealth() + p.getAbsorptionAmount())) return;
            ownCatch = own;
            hopping = own && goingOn; // asked before the last catch's end is forgotten
            start(p);
            if (logging()) {
                StringBuilder ys = new StringBuilder();
                for (BridgeMath.Step s : plan.steps()) ys.append(ys.length() == 0 ? "" : ",").append(s.y());
                LOG.info("Block Clutch: start takeOffY={} knock={} leap={} steps y=[{}]", takeOffY, knocked,
                        leap, ys);
            }
        }
        plan = riding ? eased(p, plan, planned, world) : own ? held(p, plan, planned, world)
                : BridgeMath.steady(unhurried(p, plan, planned, world), planned, world, p.blockInteractionRange(),
                FLIGHT);
        catchPlan = plan;
        nextStep = 0;
        stalled = 0;
        planStart = age;
        int before = placed;
        act(p, slot, plan, plan.first(), false);
        if (placed > before) nextStep++;
    }

    /**
     * Whether you are hopping along a bridge: right behind another catch of your own, and jump and the way on are still
     * held. Touching down is enough then: you are off again on the next tick, and the next catch goes on from there.
     */
    private boolean hopsOn(LocalPlayer p) {
        return walksOn(p) && InputSim.heldPhysically(mc.options.keyJump);
    }

    /**
     * Whether you go on from where you come down, off again at once or kept on its edge by the bridge guard: you need
     * no more room to stand on then. The next block is the next catch's. Placed from here it is right under your feet,
     * and the camera went straight down for it and back up.
     */
    private boolean passingBy(LocalPlayer p) {
        return hopsOn(p) || walksOn(p) && guardOn(p);
    }

    /** Whether nothing is under your feet, which the landing tick can say too: its sideways part comes after it. */
    private static boolean overNothing(LocalPlayer p) {
        return p.level().noCollision(p, p.getBoundingBox().move(0, -0.05, 0));
    }

    /** What you do where you come down, for the planner. */
    private BridgeMath.Onto onto(LocalPlayer p) {
        return hopsOn(p) ? BridgeMath.Onto.JUMP : passingBy(p) ? BridgeMath.Onto.WALK : BridgeMath.Onto.STAND;
    }

    /** Whether you go on along a bridge, right behind another catch of your own with the way on still held. */
    private boolean walksOn(LocalPlayer p) {
        // the keys as you hold them: the catch itself lets go of them
        var o = mc.options;
        return (active ? hopping : bridgingOn(p))
                && (InputSim.heldPhysically(o.keyUp) != InputSim.heldPhysically(o.keyDown)
                || InputSim.heldPhysically(o.keyLeft) != InputSim.heldPhysically(o.keyRight));
    }

    /** Whether a flight is one to leave alone: safe, or one you go on from, on blocks as high as you took off. */
    private boolean goodEnough(LocalPlayer p, BridgeMath.Flight f, BridgeMath.Body body, BridgeMath.World world,
                               boolean own) {
        return safe(f, body, world, own) || (own || active && placed > 0) && !Double.isNaN(takeOffY)
                && BridgeMath.goesOn(f, body, world, java.util.List.of(), takeOffY, onto(p));
    }

    /**
     * The run timed to where the camera already points, as you bridge by hand: the view stays and the blocks go in as
     * their faces come to it. Where none does the camera has to turn, and the run is timed for that
     * ({@link #unhurried}).
     */
    private BridgeMath.Plan held(LocalPlayer p, BridgeMath.Plan plan, BridgeMath.Body planned, BridgeMath.World world) {
        double[] view = view(p);
        double reach = p.blockInteractionRange();
        BridgeMath.Onto onto = onto(p);
        if (onto != BridgeMath.Onto.STAND) plan = BridgeMath.needed(plan, planned, world, reach, FLIGHT, onto);
        BridgeMath.Plan still = BridgeMath.steady(plan, planned, world, reach, FLIGHT, view, onto);
        return eased(p, still, planned, world);
    }

    /** The run as it is when the view meets its first block, else with the time the turn to it would like. */
    private BridgeMath.Plan eased(LocalPlayer p, BridgeMath.Plan still, BridgeMath.Body planned,
                                  BridgeMath.World world) {
        if (BridgeMath.meets(still, planned, view(p), p.blockInteractionRange())) return still;
        boolean had = turned;
        float yaw = aimYaw, pitch = aimPitch;
        BridgeMath.Plan eased = unhurried(p, still, planned, world);
        // that aimed at the run as it was: the aim is made afresh for the one it is now
        turned = had;
        aimYaw = yaw;
        aimPitch = pitch;
        return eased;
    }

    /**
     * The run with its first block up to {@link #MAX_WAIT} ticks later, when the camera would have to rush to it and the
     * catch is just as good that way ({@link BridgeMath#later}): half a turn in the two ticks a flick takes is what
     * makes the screen jump. No later than the turn needs to be an easy one.
     */
    private BridgeMath.Plan unhurried(LocalPlayer p, BridgeMath.Plan plan, BridgeMath.Body planned,
                                      BridgeMath.World world) {
        BridgeMath.Step s = plan.first();
        aimAt(p, s, plan, new BlockPos(s.sx(), s.sy(), s.sz()), Direction.from3DDataValue(s.face()), false);
        BridgeMath.Plan best = plan;
        for (int tick = s.tick(); tick <= s.tick() + MAX_WAIT; tick++) {
            BridgeMath.Plan q = tick == s.tick() ? plan
                    : BridgeMath.later(plan, planned, world, tick, p.blockInteractionRange(), FLIGHT);
            if (q == null) break;
            best = q;
            if (pace(tick, turnSpeed.high()) <= EASY_PACE) break;
        }
        return best;
    }

    /**
     * One tick of a catch that has a run under way: place the run's next block, and when its time has gone, plan again
     * from where the player really is, before the run falls behind. The first run is kept for what a new plan misses:
     * once the knock has lifted the player into the air, a fresh plan can be shorter or missing, and dropping the run
     * there is how a catch came up short. If no new run and no rest of this one can be timed, the block is kept for a
     * few ticks (a block a tick late may still catch), then the hands go back for Auto MLG.
     */
    private void followRun(LocalPlayer p, int slot, BridgeMath.Body planned, BridgeMath.World world, double okFall,
                           boolean down) {
        BridgeMath.Step s = catchPlan.steps().get(nextStep);
        if (!mc.level.getBlockState(new BlockPos(s.x(), s.y(), s.z())).canBeReplaced()) {
            nextStep++; // already there (another module, or a click a tick late): on to the next
            stalled = 0;
            return;
        }
        if (!world.support(s.sx(), s.sy(), s.sz())) {
            if (logging()) {
                LOG.info("Block Clutch: no support at {} {} {} for step {} ({}), stalled {}", s.sx(), s.sy(), s.sz(),
                        nextStep, mc.level.getBlockState(new BlockPos(s.sx(), s.sy(), s.sz())), stalled);
            }
            // the block before this one never went in (a click the game refused): try that one again, and after a few
            // ticks with the first support still missing let the fall go to Auto MLG
            if (nextStep > 0) {
                nextStep--;
            } else if (++stalled > STALL_LIMIT) {
                giveUpRun(down);
            }
            return;
        }
        int left = maxBlocks.get().intValue() - placed;
        if (left <= 0) {
            if (logging()) LOG.info("Block Clutch: no blocks left of {} placed {}, stalled {}", maxBlocks.get(), placed,
                    stalled);
            if (++stalled > STALL_LIMIT) giveUpRun(down);
            return;
        }
        // your keys are still yours on a hop: the run goes by where they take you, and where they no longer bring you
        // down on it, it is made afresh, and with none that does they are let go of
        BridgeMath.Plan rest = !riding ? null
                : BridgeMath.rest(catchPlan, nextStep, age - planStart, planned, world, HOP_FLIGHT);
        if (rest != null && BridgeMath.goesOn(rest.flight(), planned, world, rest.steps(), takeOffY, onto(p))) {
            double[] at = catchPlan.flight().at(age - planStart);
            if (Math.hypot(at[0] - p.getX(), at[2] - p.getZ()) > ASTRAY) {
                catchPlan = rest;
                nextStep = 0;
                planStart = age;
                s = rest.first();
            }
        } else if (rest != null) {
            // from the keys as they are down now, also on the tick they were to be let go of: planned without their
            // push, holding them on looked as good as anything, and you drifted off the run you were aiming along
            BridgeMath.Hop hop = hop(p, pushed(p, planned), world, left, okFall);
            BridgeMath.Plan other = null;
            if (hop != null) {
                planned = pushed(p, planned).letGoAfter(hop.keys());
                rideFor(hop.keys());
                if (hop.plan() != null) other = eased(p, hop.plan(), planned, world);
            } else {
                other = plan(p, coast(planned), world, left, okFall);
                if (other != null) {
                    riding = false;
                    planned = coast(planned);
                    other = held(p, other, planned, world);
                }
            }
            if (other != null) {
                catchPlan = other;
                nextStep = 0;
                planStart = age;
                s = other.first();
            }
        }
        int at = age - planStart;
        int before = placed;
        // the turn came out a little off and the face is only now under the crosshair, or not at all: with time left
        // the block waits for a turn that is right, instead of going in on a view the server doesn't have yet
        if (at >= s.tick() && nextStep + 1 == catchPlan.steps().size() && !readyFor(p, s)) {
            BridgeMath.Plan later = BridgeMath.putOff(catchPlan, planned, nextStep, at + BridgeMath.TURN_TICKS,
                    p.blockInteractionRange());
            if (later != null) {
                catchPlan = later;
                s = later.steps().get(nextStep);
            }
        }
        // on its own tick the click has already been checked against the camera as it was: the aim set now is for the
        // next tick's click, so it is made from where the eye will be then, as for a late step
        act(p, slot, catchPlan, s, at >= s.tick());
        if (placed > before) {
            nextStep++;
            stalled = 0;
            return;
        }
        if (at <= s.tick() + STEP_GRACE) return; // its turn has not come, or it is a normal tick late
        // its time has gone (a slow turn, a refused click): a run from where the player is now may still catch, and it
        // should be followed from here; the rest of this run is next, since a fresh plan from the air may be shorter or
        // missing; keeping the block is the last chance
        BridgeMath.Plan again = plan(p, planned, world, left, okFall);
        if (again == null && riding) { // not with the keys down: let go of them after all
            riding = false;
            planned = coast(planned);
            again = plan(p, planned, world, left, okFall);
        }
        if (again == null && catchPlan.steps().size() - nextStep <= left) {
            again = BridgeMath.retime(planned, world, this::turnTicks, catchPlan.steps(), nextStep,
                    p.blockInteractionRange(), FLIGHT);
            // a rest of the run too late to be stood on still lands, on whatever is at the bottom
            if (again != null && (again.flight().fall() >= okFall || BridgeMath.raised(again, takeOffY))) again = null;
        }
        if (again != null) {
            again = riding ? eased(p, again, planned, world) : ownCatch ? held(p, again, planned, world)
                    : BridgeMath.steady(again, planned, world, p.blockInteractionRange(), FLIGHT);
            catchPlan = again;
            nextStep = 0;
            stalled = 0;
            planStart = age;
            int had = placed;
            act(p, slot, again, again.first(), false);
            if (placed > had) nextStep++;
            return;
        }
        if (++stalled > STALL_LIMIT) giveUpRun(down);
    }

    /** The best run from a body, by the settings. */
    private BridgeMath.Plan plan(LocalPlayer p, BridgeMath.Body b, BridgeMath.World world, int most, double okFall) {
        return BridgeMath.plan(b, world, this::turnTicks, most, okFall, p.blockInteractionRange(), HORIZON, FLIGHT,
                spare.get() && spares == 0, takeOffY);
    }

    /** Whether this catch lets go of the movement keys: a hop along a bridge does once its keys' time is up. */
    private boolean letsGo() {
        return (letGo.get() || riding) && !(riding && age < rideUntil);
    }

    /** How to go on with a hop along a bridge ({@link BridgeMath#hop}). */
    private BridgeMath.Hop hop(LocalPlayer p, BridgeMath.Body body, BridgeMath.World world, int most, double okFall) {
        return BridgeMath.hop(body, world, this::turnTicks, Math.min(HOP_BLOCKS, most), okFall,
                p.blockInteractionRange(), HOP_HORIZON, HOP_FLIGHT, takeOffY, onto(p), view(p), backYaw(p));
    }

    /** Leaves the movement keys down for that many ticks from now. */
    private void rideFor(int ticks) {
        rideUntil = ticks == Integer.MAX_VALUE ? ticks : age + ticks;
    }

    /** The view the camera has, or is on its way to, as a unit vector. */
    private double[] view(LocalPlayer p) {
        Vec3 v = turned ? Vec3.directionFromRotation(aimPitch, aimYaw)
                : Vec3.directionFromRotation(p.getXRot(), p.getYRot());
        return new double[]{v.x, v.y, v.z};
    }

    /** Lets the fall go after a run can no longer be placed: Auto MLG can plan the rest with water or charges. */
    private void giveUpRun(boolean down) {
        why = "out of reach";
        if (ownCatch && !down) {
            letGoOfMovement();
            released = false;
            finish(true, false);
            startHeldBack();
            return;
        }
        finish(false, false);
    }

    /** Whether a fall can hurt here at all, and the module may act. */
    private boolean eligible(LocalPlayer p) {
        if (!fallsHurt(p) || mc.gui.screen() != null || Freecam.active() != null) return false;
        return active || knocked || !ownFalls.is("Off");
    }

    /** Whether you fall as usual and it can kill you: not flying, invulnerable, gliding, floating down or up. */
    static boolean fallsHurt(LocalPlayer p) {
        return !p.isCreative() && !p.isSpectator() && !p.getAbilities().mayfly && !p.getAbilities().invulnerable
                && !p.isFallFlying() && !p.hasEffect(MobEffects.SLOW_FALLING) && !p.hasEffect(MobEffects.LEVITATION);
    }

    /**
     * Whether letting the movement keys go lands you somewhere you stay: a keys-only save must also be well inside the
     * block, not on its very edge (the own-fall shortcut below takes any landing).
     */
    private boolean saveSafe(BridgeMath.Flight f, BridgeMath.Body body, BridgeMath.World world, double okFall) {
        if (ownFalls.is("Off") || !f.lands() || f.at(f.land())[1] < mc.level.getMinY()) return false;
        return f.fall() < okFall && (f.land() <= 1 || BridgeMath.holds(f, body, world, java.util.List.of()));
    }

    /**
     * Whether a flight ends somewhere it may: not in the void, and from a knock (or with Void and drops) not after a fall
     * of Min fall or more, nor on the very edge of a block, where the slide goes on off it.
     */
    private boolean safe(BridgeMath.Flight f, BridgeMath.Body body, BridgeMath.World world, boolean own) {
        if (own && grabs(f)) return true;
        if (!f.lands() || f.at(f.land())[1] < mc.level.getMinY()) return false;
        if (own && !ownFalls.is("Void and drops")) return !deadly(f);
        return !BridgeMath.fallsFar(f.fall(), minFall.get())
                && (f.land() <= 1 || BridgeMath.holds(f, body, world, java.util.List.of()));
    }

    /**
     * Whether a fall of your own that comes down on something counts as one into the void all the same, because it
     * would kill you: a deep pit, or land far below the void you are crossing. Any landing at all used to do, so a
     * bridge was given up as soon as the forecast met something, however far down. Not when you would come down in
     * water or on something else that takes the fall, nor when the fall looks to be your plan: a dive at someone with
     * a mace or a spear, or a water bucket in hand.
     */
    private boolean deadly(BridgeMath.Flight f) {
        LocalPlayer p = mc.player;
        double[] at = f.at(f.land());
        boolean onward = active && ownCatch || midBridge(p);
        double deadly = AntiVoid.deadlyFall(p);
        if (!BridgeMath.deepDrop(takeOffY, at[1], deadly, minFall.get(), onward)) return false;
        if (AutoClutch.softLanding(at)) return false;
        return onward || !AutoClutch.diving(p, f.path(), f.land()) && !landsByHand(p);
    }

    /** Whether the last catch of a jump of your own is only just behind you: the next hop goes on over the same gap. */
    private boolean midBridge(LocalPlayer p) {
        int since = p.tickCount - lastClickAt;
        return bridging && since >= 0 && since <= BRIDGE_HOLD;
    }

    /** Whether you hold something to land with: it says the jump down is meant. */
    private static boolean landsByHand(LocalPlayer p) {
        for (ItemStack s : new ItemStack[]{p.getMainHandItem(), p.getOffhandItem()}) {
            if (s.is(Items.WATER_BUCKET) || s.is(Items.POWDER_SNOW_BUCKET) || s.is(Items.COBWEB) || s.is(Items.LADDER)
                    || s.is(Items.VINE)) return true;
        }
        return false;
    }

    /**
     * Whether a jump of your own takes you onto a ladder or vines, or into a cobweb, before it is a fall of Min fall:
     * the forecast has no floor there, but it is what the jump is for.
     */
    private boolean grabs(BridgeMath.Flight f) {
        double low = (Double.isNaN(takeOffY) ? f.at(0)[1] : takeOffY) - minFall.get();
        for (double[] at : f.path()) {
            if (at[1] < low) return false;
            BlockState feet = mc.level.getBlockState(BlockPos.containing(at[0], at[1], at[2]));
            if (feet.is(BlockTags.CLIMBABLE) || feet.is(Blocks.COBWEB)) return true;
        }
        return false;
    }

    /**
     * Whether a fall of your own could still be stopped: by letting go of the keys, or by pushing back the way you came
     * (against a fall off an edge nothing you could press does better). On the ground it nearly always can, and the
     * block under an edge would have to go in before you are off it, so a walk off an edge is left to you; holding you
     * back there would get in the way of moving about.
     */
    private boolean canSteerBack(LocalPlayer p, BridgeMath.Body body, BridgeMath.World world) {
        // Player.getFlyingSpeed in the air, LivingEntity.getFrictionInfluencedSpeed on the ground; pressing back stops a
        // sprint
        double ground = Edges.groundSpeed(p) / (p.isSprinting() ? 1.3 : 1);
        return safe(BridgeMath.fly(coast(body), world, java.util.List.of(), FLIGHT), body, world, true) // letting go
                || safe(BridgeMath.steerBack(body, world, FLIGHT, 0.02, ground), body, world, true);
    }

    /**
     * Whether any use of the movement keys could still land this jump, no more than Min fall below where it left the
     * ground: a far side or a block beside the path that the keys held now miss, but others would reach. A ladder,
     * vines or a cobweb near the path count too.
     */
    private boolean couldLand(LocalPlayer p, BridgeMath.Body body) {
        AABB near = p.getBoundingBox().inflate(HOLD_REACH, 0, HOLD_REACH).expandTowards(0, -minFall.get(), 0);
        if (mc.level.getBlockStates(near).anyMatch(b -> b.is(BlockTags.CLIMBABLE) || b.is(Blocks.COBWEB))) return true;
        double from = Double.isNaN(takeOffY) ? body.y() : takeOffY;
        return VoidFall.reaches(body, LevelFooting.of(p), Math.max(mc.level.getMinY(), from - minFall.get()), FLIGHT,
                p.isSprinting() ? 0.026 : 0.02);
    }

    /**
     * Whether the player looks to have a landing of their own in mind for a jump into the open: placing blocks by hand
     * or with Scaffold, a pearl or a wind charge in hand, or an elytra on.
     */
    private boolean ownPlan(LocalPlayer p) {
        ItemStack hand = p.getMainHandItem();
        return AutoBridge.steering() || InputSim.heldPhysically(mc.options.keyUse) || ElytraFly.hasWings(p)
                || hand.is(Items.ENDER_PEARL) || hand.is(Items.WIND_CHARGE);
    }

    /** Whether a catch of this flight would still work if it started {@link #SPARE} ticks from now. */
    private boolean laterCatch(LocalPlayer p, BridgeMath.Body planned, BridgeMath.World world) {
        return BridgeMath.plan(planned, world, this::laterTurnTicks, maxBlocks.get().intValue(),
                p.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) + 1, p.blockInteractionRange(), HORIZON, FLIGHT,
                false, takeOffY) != null;
    }

    /**
     * {@link #turnTicks} {@link #SPARE} ticks later: a catch that would still work from then can wait. The spare ticks
     * cover a turn slower than the estimate (its easing, a low frame rate: the camera moves once a frame).
     */
    private int laterTurnTicks(int x, int y, int z, int face) {
        int t = turnTicks(x, y, z, face);
        return t < 0 ? -1 : t + SPARE;
    }

    /**
     * The movement keys' push at {@code speed} (Entity.getInputVector), read from the keys as they are down now: not the
     * previous tick's input, which is a tick stale when a key changed or another module let one go last tick.
     */
    private static double[] push(LocalPlayer p, double speed) {
        var o = mc.options;
        int[] k = HeldViewKeys.effective(p, (int) pressed(o.keyUp, o.keyDown), (int) pressed(o.keyLeft, o.keyRight));
        return Edges.push(k[0], k[1], p.getYRot(), speed);
    }

    /**
     * Takes the hands: when they are free, or over the void from anyone but Auto Totem, Auto MLG, a pearl catch or
     * Anti Void.
     */
    private boolean claim(boolean deadly) {
        if (InputLock.tryClaim(this)) return true;
        // a pearl catch is a throw and a teleport in the next few ticks: let it finish, then catch what is left. Anti
        // Void only throws once waiting for a catch would have cost the pearl's landing
        if (deadly && !(InputLock.holder() instanceof AutoTotem) && !(InputLock.holder() instanceof AutoClutch)
                && !(InputLock.holder() instanceof AutoPearlCatch) && !(InputLock.holder() instanceof AntiVoid)) {
            InputLock.take(this);
            return true;
        }
        why = "hands busy";
        return false;
    }

    private void start(LocalPlayer p) {
        stopGuarding(); // crouching lowers the eye the plan reaches from
        holdAttackBack(); // a held attack key would break the block the catch aims at and drop the use click
        guardUntil = -1;
        active = true;
        ticks = 0;
        age = 0;
        planStart = 0;
        catchPlan = null;
        nextStep = 0;
        stalled = 0;
        placed = 0;
        spares = 0;
        originalSlot = InputSim.playerSlot(); // yours, even if another module's picked slot was in hand when this took over
        ourSlot = -1;
        startYaw = p.getYRot();
        startPitch = p.getXRot();
        // the last catch's view never went back: it is still the one, and the camera still turned away from it, which
        // has to be known from the start: a block that can go in as the camera is needs no turn of this catch's own
        turned = settleLook || MouseSim.returningFor(this);
        if (turned) {
            startYaw = settleYaw;
            startPitch = settlePitch;
            aimYaw = p.getYRot();
            aimPitch = p.getXRot();
        }
        clearSettle(); // the slot to go back to is the player's own either way (originalSlot above)
        handsLost = 0;
        viewKept = viewKept || keepView.get();
        if (viewKept) {
            if (HeldView.engaged() && HeldView.owner() != this) {
                viewOwned = false; // use the view another module holds as it is: do not take it from them
            } else {
                HeldView.hold(this, profile()); // from your view as it is now
                viewOwned = true;
            }
        } else {
            viewOwned = false;
        }
    }

    /**
     * Notes the turn this tick's movement sends, and while bridging makes it a mouse count larger where it would be the
     * same as before the last block ({@link YawSteps}). Before anything is clicked: the click goes by the view as it is
     * then.
     */
    private void varyTurn(LocalPlayer p) {
        float turn = p.getYRot() - ((LocalPlayerAccess) p).erebus$yRotLast();
        double count = MouseSim.degreesPerCount();
        int more = active || bridging ? yawSteps.counts(Math.abs(turn), count) : 0;
        if (more > 0) {
            if (logging()) LOG.info("Block Clutch: a turn of {} again, {} more", turn, more);
            MouseSim.turnNow(turn < 0 ? -more : more);
        }
        yawSteps.sent(Math.abs(p.getYRot() - ((LocalPlayerAccess) p).erebus$yRotLast()));
    }

    /** One tick of a plan: the keys, the slot, the camera, and the click when the crosshair is on the face. */
    private void act(LocalPlayer p, int slot, BridgeMath.Plan plan) {
        act(p, slot, plan, plan.first(), false);
    }

    /** One tick of a plan, for one of its steps, late when that step's tick has come (its click is checked already). */
    private void act(LocalPlayer p, int slot, BridgeMath.Plan plan, BridgeMath.Step s, boolean late) {
        holdAttackBack();
        if (letsGo()) letGoOfMovement();
        if (p.isUsingItem() || mc.options.keyUse.isDown()) {
            // a held use key eats clicks (Minecraft.handleKeybinds drops them while an item is in use): let go of it
            if (mc.options.keyUse.isDown()) {
                mc.options.keyUse.setDown(false);
                useHeldBack = true;
            }
            if (p.isUsingItem()) return;
        }
        BlockPos support = new BlockPos(s.sx(), s.sy(), s.sz());
        BlockPos cell = new BlockPos(s.x(), s.y(), s.z());
        Direction face = Direction.from3DDataValue(s.face());
        // the click goes out before this tick's move (Minecraft.tick: handleKeybinds, then tickEntities), so it is
        // checked against the hitbox where it is now: the game refuses a block that would go into it
        boolean hit = Crosshair.hits(Crosshair.current(), support, face);
        boolean free = mc.level.getBlockState(cell).canBeReplaced() && !p.getBoundingBox().intersects(new AABB(cell));
        // about to click: the aim is good as it is, and one made now would only be for a click a tick later
        if (!hit || !free || mc.gameMode.isDestroying()) aimAt(p, s, plan, support, face, late);
        keepAim(late ? 1 : s.tick() - at(plan));
        why = String.format(Locale.ROOT, "%d block%s", plan.steps().size(), plan.steps().size() == 1 ? "" : "s");
        if (logging()) LOG.info("Block Clutch: act steps={} tick={} hit={} free={} placed={}", plan.steps().size(),
                s.tick(), hit, free, placed);
        if (!hit || !free) return;
        // a break in progress makes Minecraft.startUseItem drop the click: wait for the attack key, now up, to stop it
        if (mc.gameMode.isDestroying()) return;
        // put back by the server a moment ago: Grim refuses blocks until that is answered, and a block that comes in
        // before a movement it counts, with sprinting started or stopped on the way, is a PacketOrderF
        if (p.tickCount - movedAt >= 0 && p.tickCount - movedAt < MOVED_WAIT) {
            why = "moved by the server";
            return;
        }
        // Grim checks the block against the view sent after it, but takes the one it has when that comes in more than
        // 15 ms later, as an uneven connection makes it do, and refuses the block when that misses (RotationPlace). The
        // next block then goes against air (AirLiquidPlace), and you fall through blocks only your screen has. The view
        // it has is this tick's by the next one: wait for that while the block can still go in then, as it can before
        // the tick it is planned for. The same goes for where you are: NoCheatPlus refuses a side face with you still
        // in that block's own column (BLOCKINTERACT_DIRECTION), and the server can be a move behind
        boolean past = wasPast(p, support, face);
        if (!(serverSees(p, support) && past) && (!late && at(plan) < s.tick() || staysOn(p, support, cell, face))) {
            why = "aiming";
            return;
        }
        // the first block off an edge is planned for the tick you are just past the face, so it waits past its tick as
        // well, the camera turning on to where the face is then. Only with time for that turn to come a tick late too:
        // a block refused now and then is better than one that misses the landing. Not along a bridge, where the
        // clicks are planned later and the extra turns would be the small pitch changes Intave counts
        if (!past && !passingBy(p) && at(plan) + PAST_WAIT <= plan.flight().touch()) {
            aimAt(p, s, plan, support, face, true);
            why = "aiming";
            return;
        }
        // pick the block's slot only on the tick of the click: a slot key queued on a tick with no click would compete
        // with a slot pick another module makes after this one; the number key is handled before the use key
        if (InputSim.selectedSlot() != slot) {
            InputSim.selectSlot(slot);
            ourSlot = slot;
        }
        if (InputSim.use()) {
            placed++;
            lastClickAt = p.tickCount;
            yawSteps.placed();
            ticks = 0; // the timeout is for a catch that makes no progress
            if (padding) spares++;
            why = "placing";
            aimNext(p, plan, s);
        }
    }

    /**
     * The server moved you (called on the game thread): a run under way was planned from somewhere else. A correction
     * leaves your view alone. A teleport that turned you as well makes the view from before it mean nothing: going back
     * to that one ran you off the way you had come.
     *
     * @param yaw   your view before the server moved you
     * @param pitch the same
     */
    public static void teleported(float yaw, float pitch) {
        BlockClutch m = instance;
        LocalPlayer p = mc.player;
        if (m == null || p == null) return;
        m.movedAt = p.tickCount;
        m.catchPlan = null;
        m.nextStep = 0;
        if (Math.hypot(Mth.wrapDegrees(p.getYRot() - yaw), p.getXRot() - pitch) <= HAND_BACK) return;
        m.settleLook = false;
        m.bridging = false;
        m.turned = false;
        m.startYaw = p.getYRot();
        m.startPitch = p.getXRot();
        MouseSim.stopReturn(m);
    }

    /** Whether a step's block can be clicked now, or on the next tick as things are, with a view the server has. */
    private boolean readyFor(LocalPlayer p, BridgeMath.Step s) {
        BlockPos support = new BlockPos(s.sx(), s.sy(), s.sz()), cell = new BlockPos(s.x(), s.y(), s.z());
        Direction face = Direction.from3DDataValue(s.face());
        return staysOn(p, support, cell, face)
                || Crosshair.hits(Crosshair.current(), support, face) && serverSees(p, support);
    }

    /** Whether the view the server already has, from where it has you, crosses the block a click would go on. */
    private static boolean serverSees(LocalPlayer p, BlockPos support) {
        LocalPlayerAccess sent = (LocalPlayerAccess) p;
        Vec3 eye = p.getEyePosition(), v = Vec3.directionFromRotation(sent.erebus$xRotLast(), sent.erebus$yRotLast());
        return BridgeMath.crosses(eye.x, eye.y, eye.z, new double[]{v.x, v.y, v.z}, support.getX(), support.getY(),
                support.getZ(), p.blockInteractionRange());
    }

    /** Whether you were already out past a face one move ago, off the column its block is in. */
    private static boolean wasPast(LocalPlayer p, BlockPos support, Direction face) {
        if (face.getAxis().isVertical()) return true;
        int off = face.getAxis() == Direction.Axis.X ? Mth.floor(p.xo) - support.getX()
                : Mth.floor(p.zo) - support.getZ();
        return off * face.getAxisDirection().getStep() > 0;
    }

    /** Whether the view as it is still meets the face after this tick's move, with the cell still clear of you. */
    private static boolean staysOn(LocalPlayer p, BlockPos support, BlockPos cell, Direction face) {
        Vec3 move = p.getDeltaMovement(), eye = p.getEyePosition().add(move);
        Vec3 v = Vec3.directionFromRotation(p.getXRot(), p.getYRot());
        BridgeMath.Sight sight = new BridgeMath.Sight(eye.x, eye.y, eye.z, support.getX(), support.getY(),
                support.getZ(), face.get3DDataValue(), p.blockInteractionRange());
        return !p.getBoundingBox().move(move).intersects(new AABB(cell))
                && BridgeMath.onFace(sight, v.x, v.y, v.z, 0.02);
    }

    /**
     * Turns on to the run's next block as soon as this one is clicked: the camera turns between ticks, so an aim made
     * only on the next block's own tick reaches it a tick later, and every block of a run after the first took two
     * ticks instead of one; a far knock outran the run that way.
     */
    private void aimNext(LocalPlayer p, BridgeMath.Plan plan, BridgeMath.Step s) {
        int i = plan.steps().indexOf(s);
        if (i < 0 || i + 1 >= plan.steps().size()) return;
        BridgeMath.Step next = plan.steps().get(i + 1);
        // its click comes on the next tick at the soonest: from that tick's eye, the plan's if the step is still to
        // come, else where the eye really is moved on by this tick's motion
        aimAt(p, next, plan, new BlockPos(next.sx(), next.sy(), next.sz()), Direction.from3DDataValue(next.face()),
                next.tick() <= at(plan));
        keepAim(next.tick() - at(plan));
    }

    /** The tick a plan is at: a run under way counts from when it was timed, a spare block's plan is made afresh. */
    private int at(BridgeMath.Plan plan) {
        return plan == catchPlan ? age - planStart : 0;
    }

    /**
     * The yaw straight back along the way your movement keys send you. A catch lets go of them while it lines a block
     * up, and between two taps none is down: it is the last way they sent you then, or the way you move. NaN with
     * neither.
     */
    private double backYaw(LocalPlayer p) {
        var o = mc.options;
        double forward = pressed(o.keyUp, o.keyDown), left = pressed(o.keyLeft, o.keyRight);
        if (forward == 0 && left == 0) {
            Vec3 v = p.getDeltaMovement();
            if (Double.isNaN(wayBack) && Math.hypot(v.x, v.z) > WAY_SPEED) {
                wayBack = Math.toDegrees(Math.atan2(v.x, -v.z));
            }
            return wayBack;
        }
        // the keys mean the view from before the turn for as long as it lasts (HeldViewKeys)
        double yaw = Math.toRadians(HeldViewKeys.active(p) ? HeldViewKeys.yaw() : p.getYRot());
        double x = left * Math.cos(yaw) - forward * Math.sin(yaw), z = forward * Math.cos(yaw) + left * Math.sin(yaw);
        return wayBack = Math.toDegrees(Math.atan2(x, -z));
    }

    /**
     * Aims at the face the block goes on, moving the view no more than the run needs ({@link
     * BridgeMath#steadyView}), from where the eye will be when the click can come: the next
     * tick at the soonest, since the camera turns between ticks and the click is checked at the next one. Flying out
     * from the bridge, the view to the face gets flatter every tick; a view worked out from where the eye is now is a
     * tick late and passes under the bridge, and the edge of the face nearest the view is the first part it misses.
     * A late step aims from where the eye really is, moved on by this tick's motion (LivingEntity.travel moves by the
     * motion first): aimed from the eye as it is now, it was a tick behind, and the camera swung back and forth between
     * that aim and the next plan's, missing a block each time.
     */
    private void aimAt(LocalPlayer p, BridgeMath.Step s, BridgeMath.Plan plan, BlockPos support, Direction face,
                       boolean late) {
        double[] feet = plan.flight().at(Math.max(1, s.tick()));
        Vec3 eye = late ? p.getEyePosition().add(p.getDeltaMovement())
                : new Vec3(feet[0], feet[1] + p.getEyeHeight(), feet[2]);
        java.util.List<BridgeMath.Sight> run = new java.util.ArrayList<>();
        run.add(new BridgeMath.Sight(eye.x, eye.y, eye.z, support.getX(), support.getY(), support.getZ(),
                face.get3DDataValue(), p.blockInteractionRange()));
        for (int i = Math.max(0, plan.steps().indexOf(s)) + 1; i < plan.steps().size(); i++) {
            BridgeMath.Step next = plan.steps().get(i);
            double[] at = plan.flight().at(Math.max(1, next.tick()));
            run.add(new BridgeMath.Sight(at[0], at[1] + p.getEyeHeight(), at[2], next.sx(), next.sy(), next.sz(),
                    next.face(), p.blockInteractionRange())); // where the eye is planned to be then
        }
        // from the aim there is, not from wherever the camera is on its way to it: a turn under way keeps its end
        Vec3 view = turned ? Vec3.directionFromRotation(aimPitch, aimYaw)
                : Vec3.directionFromRotation(p.getXRot(), p.getYRot());
        double most = maxTurn(late ? 1 : s.tick() - at(plan)), back = ownCatch ? backYaw(p) : Double.NaN;
        double[] to = Double.isNaN(back) ? BridgeMath.steadyView(run, view.x, view.y, view.z, most, late)
                : BridgeMath.bridgingView(run, view.x, view.y, view.z, most, late, back);
        double flat = Math.sqrt(to[0] * to[0] + to[2] * to[2]);
        if (!turned || Math.abs(to[0] - view.x) + Math.abs(to[1] - view.y) + Math.abs(to[2] - view.z) > 1e-6) {
            aimYaw = flat < 0.02 ? p.getYRot() : (float) Math.toDegrees(Math.atan2(-to[0], to[2]));
            aimPitch = (float) Math.clamp(Math.toDegrees(-Math.atan2(to[1], flat)), -90, 90);
            float beside = (float) YawSteps.offSeam(aimYaw, Math.toDegrees(Math.atan2(-view.x, view.z)));
            Vec3 v = Vec3.directionFromRotation(aimPitch, beside);
            if (BridgeMath.onFace(run.get(0), v.x, v.y, v.z, 0.02)) aimYaw = beside;
        }
        turned = true;
    }

    /**
     * Turns to the aim in the ticks there are until its click, and no faster than that takes: a block that can only go
     * in three ticks from now (your eye has to be past its face first) needs no flick. Half a tick is kept back, since
     * the camera moves once a frame and the last one comes a little before the tick. With no time left it goes at
     * the top of Turn speed.
     */
    private void keepAim(int ticksLeft) {
        if (!turned || mc.player == null) return;
        float yaw = mc.player.getYRot();
        double pace = pace(ticksLeft, topSpeed());
        float slowest = (float) slowest(ticksLeft);
        MouseSim.aim(yaw + Mth.wrapDegrees(aimYaw - yaw), aimPitch, new MouseSim.Profile((float) pace, slowest,
                PACED_EASE, 0.05f, 0f, 0f, 1e9f).promptly(), true);
        MouseSim.retime((float) pace, slowest); // a turn whose aim stood still keeps its speeds otherwise
    }

    /** How far the camera can turn in this many ticks at the top of Turn speed, with the same time kept back. */
    private double maxTurn(int ticksLeft) {
        double time = ticksLeft > 1 ? (ticksLeft - 1.5) / 20 : 0.025, low = 0, high = 180;
        for (int i = 0; i < 12; i++) {
            double mid = (low + high) / 2;
            if (TurnPace.seconds(mid, PACED_TOL, PACED_EASE, turnSpeed.low(), turnSpeed.high()) <= time) low = mid;
            else high = mid;
        }
        return low;
    }

    /** The top speed, up to {@code high}, that turns the camera to the aim in this many ticks. */
    private double pace(int ticksLeft, double high) {
        return TurnPace.topSpeed(aimAngle(), PACED_TOL, turnTime(ticksLeft), PACED_EASE, slowest(ticksLeft), high);
    }

    /**
     * The speed the turn slows down to: the bottom of Turn speed, or less for a short turn with time for it. At that
     * speed the few degrees from one block of a run to the next were a jerk in a single tick, however long the next
     * click was away.
     */
    private double slowest(int ticksLeft) {
        return Math.min(turnSpeed.low(), Math.max(SLOWEST, aimAngle() / turnTime(ticksLeft) / 2));
    }

    /**
     * The seconds a turn has until its click: half a tick is kept back, and one more where there is one, for the view
     * to be sent before the click. A short turn takes no longer than {@link #SHORT_TURN_TICKS}: spread over all the
     * ticks there are it was a slow drift under way most of the time, where a hand moves once and holds still.
     */
    private double turnTime(int ticksLeft) {
        int ticks = aimAngle() < SHORT_TURN ? Math.min(ticksLeft, SHORT_TURN_TICKS) : ticksLeft;
        return ticks > 1 ? (ticks - 1.5) / 20 : 0.025;
    }

    private double aimAngle() {
        return Math.hypot(Mth.wrapDegrees(aimYaw - mc.player.getYRot()), aimPitch - mc.player.getXRot());
    }

    /** Glides back to the view the catch turned away from; your own mouse moves that view along instead of ending it. */
    private void lookBack() {
        double angle = Math.hypot(Mth.wrapDegrees(settleYaw - mc.player.getYRot()), settlePitch - mc.player.getXRot());
        double pace = TurnPace.topSpeed(angle, BACK_TOL, BACK_SECONDS + angle * BACK_SECONDS_PER_DEGREE, BACK_EASE,
                BACK_MIN, topSpeed());
        MouseSim.returnWithHand(settleYaw, settlePitch, new MouseSim.Profile((float) pace, BACK_MIN, BACK_EASE, 0.05f,
                0f, 0f, 1e9f), this);
    }

    /**
     * Ticks the camera needs to turn until the crosshair is on a face, from the view now: the turn the simulated mouse
     * really makes ({@link BridgeMath#turnTicks}), with the shape the turn will have (the player's recorded camera
     * style when that is on) and its top speed without the jitter; 0 when it is already there. The angle is the one
     * between the two directions: looking nearly straight down, a point a little behind you is a yaw of 180 degrees
     * away but only a few degrees of turn. A plan timed on a faster turn than the real one has every block late, and a
     * far catch falls behind it.
     */
    /** Whether the catch log follows this tick: in the first ticks after a knock or a catch, and during a catch. */
    private boolean tracing(LocalPlayer p) {
        int since = p.tickCount - knockAt;
        int after = p.tickCount - caughtAt;
        return active || knocked && since >= 0 && since <= TRACE_TICKS || after >= 0 && after <= TRACE_TICKS;
    }

    /**
     * One line of the catch log a tick, after a knock, during a catch and after it: what the catch and the bridge guard
     * are doing and where the player is, so a miss can be followed from the knock on.
     */
    private void trace() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || !tracing(p)) return;
        Vec3 v = p.getDeltaMovement();
        LOG.info(String.format(Locale.ROOT, "Block Clutch log: +%d why=%s active=%b placed=%d ground=%b "
                        + "pos=(%.3f %.3f %.3f) v=(%.4f %.4f %.4f) yaw=%.1f pitch=%.1f keys=%d/%d jump=%b sneak=%b "
                        + "sprint=%b guard=%b/%b hands=%s",
                p.tickCount - knockAt, why, active, placed, p.onGround(), p.getX(), p.getY(), p.getZ(), v.x, v.y, v.z,
                p.getYRot(), p.getXRot(), (int) pressed(mc.options.keyUp, mc.options.keyDown),
                (int) pressed(mc.options.keyLeft, mc.options.keyRight), mc.options.keyJump.isDown(), p.isShiftKeyDown(),
                p.isSprinting(), guarding, guardOn(p), InputLock.holderName()));
    }

    /**
     * The catch log for a tick no run could be planned on: the forecast, and why each cell and run was left out
     * (planned again, with counting, only while the log is on). Once a knock, the settings, the blocks around the
     * player and anything in the way go in too: what the planner saw, for a miss that only happens on someone else's
     * server.
     */
    private void logMiss(LocalPlayer p, BridgeMath.Body planned, BridgeMath.World world, BridgeMath.Flight flight,
                         double okFall) {
        BridgeMath.Stats stats = new BridgeMath.Stats();
        BridgeMath.plan(planned, world, this::turnTicks, maxBlocks.get().intValue(), okFall, p.blockInteractionRange(),
                HORIZON, FLIGHT, spare.get() && spares == 0, takeOffY, stats);
        BridgeMath.Flight f = BridgeMath.fly(planned, world, java.util.List.of(), FLIGHT);
        double[] rest = f.at(f.lands() ? f.land() : f.path().length - 1);
        LOG.info(String.format(Locale.ROOT, "Block Clutch log: no plan +%d knocked=%b takeOffY=%.3f okFall=%.1f "
                        + "body=(%.3f %.3f %.3f) v=(%.4f %.4f %.4f) ground=%b eye=%.2f flight lands=%b land=%d "
                        + "touch=%d fall=%.2f holds=%b end=(%.3f %.3f %.3f) heldKeysFlight lands=%b fall=%.2f | %s",
                p.tickCount - knockAt, knocked, takeOffY, okFall, planned.x(), planned.y(), planned.z(), planned.vx(),
                planned.vy(), planned.vz(), planned.onGround(), planned.eye(), f.lands(), f.land(), f.touch(), f.fall(),
                BridgeMath.holds(f, planned, world, java.util.List.of()), rest[0], rest[1], rest[2], flight.lands(),
                flight.fall(), stats));
        if (loggedKnock == knocks) return;
        loggedKnock = knocks;
        MouseSim.Profile shape = CameraStyle.shaped(turnProfile(turnSpeed.highFloat()));
        LOG.info(String.format(Locale.ROOT, "Block Clutch log: settings turn=%.0f-%.0f ease=%.1f cameraStyle=%b "
                        + "maxBlocks=%d minFall=%.0f ownFalls=%s spare=%b letGo=%b keepView=%b reach=%.2f "
                        + "safeFall=%.1f slot=%d item=%s camera=%s", turnSpeed.low(), turnSpeed.high(), shape.ease(),
                CameraStyle.enabled(),
                maxBlocks.get().intValue(), minFall.get(), ownFalls.get(), spare.get(), letGo.get(), keepView.get(),
                p.blockInteractionRange(), p.getAttributeValue(Attributes.SAFE_FALL_DISTANCE),
                p.getInventory().getSelectedSlot(), p.getMainHandItem().getItem(), mc.options.getCameraType()));
        // the blocks around: one row per z, one character per x, a layer per y, with a key to the characters
        int bx = Mth.floor(p.getX()), by = Mth.floor(p.getY()), bz = Mth.floor(p.getZ());
        java.util.Map<BlockState, Character> key = new java.util.LinkedHashMap<>();
        java.util.Map<BlockState, BlockPos> seenAt = new java.util.HashMap<>();
        String chars = "#%&*+=@$ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        StringBuilder layers = new StringBuilder();
        for (int y = by + 1; y >= by - 4; y--) {
            layers.append(" y").append(y).append(':');
            for (int z = bz - 5; z <= bz + 5; z++) {
                layers.append(z == bz - 5 ? "" : "|");
                for (int x = bx - 5; x <= bx + 5; x++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    BlockState st = mc.level.getBlockState(pos);
                    seenAt.putIfAbsent(st, pos);
                    char c = st.isAir() ? '.' : key.computeIfAbsent(st,
                            k -> key.size() < chars.length() ? chars.charAt(key.size()) : '?');
                    layers.append(c);
                }
            }
        }
        StringBuilder legend = new StringBuilder();
        key.forEach((st, c) -> legend.append(' ').append(c).append('=').append(st)
                .append(supports(st, seenAt.get(st)) ? "" : "(no support)"));
        LOG.info("Block Clutch log: blocks from x" + (bx - 5) + " z" + (bz - 5) + ", rows z, columns x:" + layers
                + " | key:" + legend);
        StringBuilder in = new StringBuilder();
        for (var e : mc.level.getEntities(p, new AABB(p.blockPosition()).inflate(6), e -> e.blocksBuilding)) {
            in.append(String.format(Locale.ROOT, " %s(%.1f %.1f %.1f)", e.getType().toShortString(), e.getX(), e.getY(),
                    e.getZ()));
        }
        LOG.info("Block Clutch log: entities that block placing nearby:" + (in.length() == 0 ? " none" : in));
    }

    private int turnTicks(int x, int y, int z, int face) {
        LocalPlayer p = mc.player;
        Direction d = Direction.from3DDataValue(face);
        Vec3 to = new Vec3(x + 0.5 + d.getStepX() * 0.5, y + 0.5 + d.getStepY() * 0.5, z + 0.5 + d.getStepZ() * 0.5)
                .subtract(p.getEyePosition());
        Vec3 view = Vec3.directionFromRotation(p.getXRot(), p.getYRot());
        double cos = Math.clamp(view.dot(to.normalize()), -1, 1);
        double angle = Math.toDegrees(Math.acos(cos));
        // how far off the middle of the face the crosshair is still on it: a little inside its half width, as the face
        // is seen (a side face looked down at shows only a sliver of itself)
        double facing = Math.abs(to.normalize().dot(new Vec3(d.getStepX(), d.getStepY(), d.getStepZ())));
        double tol = Math.clamp(Math.toDegrees(Math.atan2(0.3 * Math.max(0.2, facing), Math.max(to.length(), 0.5))), 1,
                10);
        MouseSim.Profile shape = CameraStyle.shaped(turnProfile(turnSpeed.highFloat()));
        return BridgeMath.turnTicks(angle, tol, shape.ease(), shape.minSpeed(), shape.maxSpeed());
    }

    /** The turn of a catch: its top speed a little different every time, as a hand's is. */
    private MouseSim.Profile profile() {
        return turnProfile((float) topSpeed());
    }

    /** The fastest a turn may go this time: the top of Turn speed, or a little less. */
    private double topSpeed() {
        double top = turnSpeed.high() * (1 + ThreadLocalRandom.current().nextGaussian() * 0.04);
        return Math.clamp(top, turnSpeed.low(), turnSpeed.high());
    }

    /**
     * The quickest turn there is: most of the gap closed in the first tick ({@link #EASE}), with no overshoot to come
     * back from, and prompt, so it takes the ticks {@link #turnTicks} plans. A catch that has more time than that paces
     * its turn instead ({@link #pace}).
     */
    private MouseSim.Profile turnProfile(float top) {
        return new MouseSim.Profile(top, turnSpeed.lowFloat(), EASE, 0.05f, 0f, 0f, 1e9f).promptly();
    }

    /**
     * The spare blocks for a run that is down, if the landing leaves less than {@link BridgeMath#GOOD_MARGIN}: up to
     * {@link BridgeMath#MAX_SPARES} of them, within Max blocks. Null if they needn't or can't.
     */
    private BridgeMath.Plan spareBlock(LocalPlayer p, int slot, BridgeMath.Body body, BridgeMath.World world) {
        int left = maxBlocks.get().intValue() - placed;
        if (!spare.get() || spares >= BridgeMath.MAX_SPARES || slot < 0 || left <= 0) return null;
        BridgeMath.Plan extra = BridgeMath.pad(body, world, this::turnTicks,
                p.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) + 1, p.blockInteractionRange(), FLIGHT,
                Math.min(left, BridgeMath.MAX_SPARES - spares), takeOffY);
        padding = extra != null;
        return extra;
    }

    /**
     * The bridge guard: crouch on a tick your next step on the ground would go off an edge with a drop of Min fall below,
     * so vanilla's edge back-off stops you on the block; crouch as you hold it otherwise. It is on always, or for a
     * while after a catch, by the setting, and never while jumping (crouching doesn't stop a jump), while Scaffold
     * works the crouch key, or while another module has the hands. Off a short drop (ordinary ground) it never acts.
     *
     * <p>It crouches on the ground ticks between hops too: the crouch only clips that tick's step at the edge and keeps
     * the speed, so the jump after it still carries its momentum, while a hop that lands near an edge with the keys
     * still held walks off at sprint speed the tick after, too close under the edge for any block to go in. A sprint is
     * held at the edge for the same reason: a sprint walked off it cannot be caught (measured: it fell every time),
     * while held there it becomes a jump, which can.
     */
    private void guardEdge(LocalPlayer p) {
        if (guardUntil >= 0 && p.tickCount > guardUntil) guardUntil = -1;
        if (AutoBridge.steering()) { // Scaffold works the crouch key now
            guarding = false;
            return;
        }
        if (InputLock.heldByOther(this)) return; // another module's hands: leave the crouch key as it is
        boolean want = guardWants(p);
        if (want) {
            // take the key back if another module or a screen let it go while the guard was holding it
            if (!guarding || !InputSim.sneakKeyDown()) InputSim.sneak(true);
            guarding = true;
        } else if (guarding) {
            InputSim.sneak(InputSim.sneakHeldPhysically());
            guarding = false;
        }
    }

    /**
     * Whether the jump key takes the player off the ground this tick. Held down, it does nothing for ten ticks after
     * the last jump: a hop cut short (a ceiling, the server putting you back) then walks on along the ground, and off
     * an edge the guard took for one you were about to jump from.
     */
    private static boolean jumpsNow(LocalPlayer p) {
        return mc.options.keyJump.isDown() && ((JumpDelayAccessor) p).erebus$jumpDelay() <= 1; // counted down first
    }

    /** Whether the bridge guard would crouch here now, leaving Scaffold's crouch out of it. */
    private boolean guardWants(LocalPlayer p) {
        if (active || mc.gui.screen() != null || Freecam.active() != null || InputLock.heldByOther(this) || !guardOn(p)
                || !p.onGround() || jumpsNow(p) || !steady(p) || InputSim.sneakHeldPhysically()) {
            return false;
        }
        // a drop of exactly Min fall is one to keep off, as it is one to catch (BridgeMath.fallsFar): the edge test
        // alone lets a floor at exactly the depth hold you, and the guard let a sprint off the end of a new run
        double depth = minFall.get() - BridgeMath.FALL_SLACK;
        if (Edges.walksOff(p, Edges.step(p), depth)) return true;
        // while the view is held or being caught up with, also the step the way the screen looks: the player's yaw is
        // turning under the translated keys, and a step forecast from it alone walked off the end of a new run
        double[] seen = Edges.stepOnScreen(p);
        return seen != null && Edges.walksOff(p, seen, depth);
    }

    /** Whether the bridge guard keeps the edge here: Scaffold hands a crouch it is giving up over to it. */
    static boolean guardHolds(LocalPlayer p) {
        BlockClutch m = instance;
        if (m == null || !m.isEnabled()) return false;
        if (m.guardUntil >= 0 && p.tickCount > m.guardUntil) m.guardUntil = -1;
        return m.guardWants(p);
    }

    /** Whether the bridge guard is on now: always, or for a while after a catch. */
    private boolean guardOn(LocalPlayer p) {
        if (bridgeGuard.is("Off")) return false;
        return bridgeGuard.is("Always") || guardUntil >= 0 && p.tickCount <= guardUntil;
    }

    /** Whether the player is somewhere the crouch key does anything for the guard: standing, not flying or riding, and
     * not in water or on a ladder, where crouching does nothing. */
    private static boolean steady(LocalPlayer p) {
        return !p.getAbilities().flying && !p.isPassenger() && !p.isInWater() && !p.isInLava() && !p.onClimbable();
    }

    private void stopGuarding() {
        if (!guarding) return;
        if (mc.player != null && !AutoBridge.steering()) InputSim.sneak(InputSim.sneakHeldPhysically());
        guarding = false;
    }

    /**
     * The vertical speed the player's next jump would start with (LivingEntity.getJumpPower): the jump strength of the
     * block under them or in them (the one they stand in wins unless it is the usual 1), and Jump Boost.
     */
    static double jumpPower(LocalPlayer p) {
        float inBlock = mc.level.getBlockState(p.blockPosition()).getBlock().getJumpFactor();
        double below = mc.level.getBlockState(p.getBlockPosBelowThatAffectsMyMovement()).getBlock().getJumpFactor();
        return p.getAttributeValue(Attributes.JUMP_STRENGTH) * (inBlock == 1f ? below : inBlock)
                + p.getJumpBoostPower();
    }

    /**
     * The body at the take-off of the jump the player is about to make: the game's jump power up, the keys they hold
     * pushing at the ground's speed on that tick and the air's after, and a sprint's boost along the player's yaw.
     */
    private BridgeMath.Body jumpBody(LocalPlayer p, BridgeMath.Body b, double power) {
        var o = mc.options;
        // the keys as the game will read them: the states the keys have now, translated for a held view (HeldViewKeys)
        int[] k = HeldViewKeys.effective(p, (int) pressed(o.keyUp, o.keyDown), (int) pressed(o.keyLeft, o.keyRight));
        float forward = k[0], strafe = k[1];
        // the sneak key this tick, not p.isMovingSlowly() (the previous tick's crouch): the bridge guard let go of
        // crouch on the jump tick, and the forecast would then come up 0.3x short and place the blocks too close
        double slow = InputSim.sneakKeyDown() ? p.getAttributeValue(Attributes.SNEAKING_SPEED) : 1;
        // a sprint jump's 0.2 boost goes along the player's own yaw (LivingEntity.jumpFromGround)
        return BridgeMath.jump(b, forward, strafe, p.getYRot(), p.isSprinting(), Edges.groundSpeed(p) * slow,
                p.isSprinting() ? 0.026 : 0.02, power);
    }

    /** Whether a flight ends somewhere you don't stay: in the void, below the world, or (with Void and drops) after a
     * fall of Min fall, when that is what a fall of your own is caught for. */
    private boolean dangerous(BridgeMath.Flight f) {
        if (!f.lands() || f.at(f.land())[1] < mc.level.getMinY()) return true;
        return ownFalls.is("Void and drops") ? BridgeMath.fallsFar(f.fall(), minFall.get()) : deadly(f);
    }

    /**
     * The body with the movement keys the player holds pushing it, from the view it will have once handed back: what
     * the flight would be if the keys went back now.
     */
    private BridgeMath.Body withHeldKeys(LocalPlayer p, BridgeMath.Body b) {
        var o = mc.options;
        float forward = held(o.keyUp, o.keyDown), strafe = held(o.keyLeft, o.keyRight);
        // handed back, your player turns onto the held view (this module's or another's), or back where it was with
        // Look back; meanwhile the keys are translated to walk about where the held view looks (HeldViewKeys)
        float yaw;
        if (HeldView.engaged()) {
            int[] k = HeldViewKeys.effective(p, (int) forward, (int) strafe);
            forward = k[0];
            strafe = k[1];
            yaw = p.getYRot();
        } else {
            yaw = turned && lookBack.get() ? startYaw : p.getYRot();
        }
        double[] a = Edges.push(forward, strafe, yaw, p.isSprinting() ? 0.026 : 0.02);
        return new BridgeMath.Body(b.x(), b.y(), b.z(), b.vx(), b.vy(), b.vz(), b.gravity(), b.halfWidth(), b.height(),
                b.eye(), b.fallSoFar(), b.onGround(), b.groundDrag(), a[0], a[1]);
    }

    /** The movement keys as the player holds them, for the flight once Block Clutch hands them back. */
    private static float held(KeyMapping plus, KeyMapping minus) {
        boolean a = InputSim.heldPhysically(plus), b = InputSim.heldPhysically(minus);
        return a == b ? 0 : a ? 1 : -1;
    }

    /** The movement keys as the game will read them this tick. */
    private static float pressed(KeyMapping plus, KeyMapping minus) {
        boolean a = plus.isDown(), b = minus.isDown();
        return a == b ? 0 : a ? 1 : -1;
    }

    private void letGoOfMovement() {
        KeyMapping[] keys = {mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight};
        for (KeyMapping k : keys) {
            if (k.isDown()) k.setDown(false);
        }
        released = true;
    }

    /**
     * Holds the attack key up while the catch aims and places: with it down, Minecraft breaks the bridge block the
     * crosshair is on and then drops the use click while the block is being broken (startUseItem returns early).
     */
    private void holdAttackBack() {
        KeyMapping attack = mc.options.keyAttack;
        attackHeldBack = true;
        if (attack.isDown()) attack.setDown(false);
    }

    /** Gives the attack key back to the player's real button state when the catch is over. */
    private void restoreAttackKey() {
        if (!attackHeldBack) return;
        attackHeldBack = false;
        if (mc.options != null) mc.options.keyAttack.setDown(InputSim.heldPhysically(mc.options.keyAttack));
    }

    /** The keys-only save: hold the four movement keys up until you land, so the shorter arc lands safely. */
    private void startHeldBack() {
        LocalPlayer p = mc.player;
        if (p == null || !saveEligible(p)) {
            why = null;
            restoreMovementKeys();
            return;
        }
        // no InputLock check: the lock is the camera, slot and use keys; holding the movement keys up needs no hands
        heldBack = true;
        heldBackTicks = 0;
        knocksHandled = knocks; // a knock from now on ends this save (see onPreTick)
        keysHeldBack = true;
        holdKeysBack();
        why = "held back";
        if (logging()) LOG.info("Block Clutch: keys up until landing");
    }

    /**
     * The keys that push you back the way you came, if pushing back lands you somewhere you stay: the one of the eight
     * key directions nearest straight against your motion. Null when pushing back would not save you.
     *
     * <p>A hit the server takes while you are in the air keeps your vertical speed and only adds its push sideways
     * (LivingEntity.knockback): after a jump that is often just as you land on your screen, so there is no lift and you
     * slide flat off the edge and drop right beside it. A block for that needs a turn of most of a right angle
     * down to the bridge's side, and by the time it is on the face you are falling through the cell it had to go in.
     * Pushing back is enough: on the ground it stops the slide within a few tenths of a block, and in the air a
     * fraction of a block back in those ticks lands you on the bridge you were hit off.
     */
    private int[] pushBackKeys(LocalPlayer p, BridgeMath.Body body, BridgeMath.World world) {
        double h = Math.sqrt(body.vx() * body.vx() + body.vz() * body.vz());
        if (h < 1.0E-3) return null;
        // pushing straight back, on the ground (where it bites hardest) and in the air, as canSteerBack forecasts it
        double ground = Edges.groundSpeed(p) / (p.isSprinting() ? 1.3 : 1);
        if (!safe(BridgeMath.steerBack(body, world, FLIGHT, 0.02, ground), body, world, false)) return null;
        // the eight key directions come in 45 degree steps: take the one nearest straight back
        double ux = -body.vx() / h, uz = -body.vz() / h;
        int[] best = null;
        double bestDot = Math.cos(Math.toRadians(30)); // within 22.5 degrees there is always one
        for (int f = -1; f <= 1; f++) {
            for (int st = -1; st <= 1; st++) {
                if (f == 0 && st == 0) continue;
                int[] k = HeldViewKeys.effective(p, f, st);
                double[] a = Edges.push(k[0], k[1], p.getYRot(), 1);
                double len = Math.hypot(a[0], a[1]);
                if (len < 1.0E-6) continue;
                double dot = (a[0] * ux + a[1] * uz) / len;
                if (dot <= bestDot) continue;
                bestDot = dot;
                best = new int[]{f, st};
            }
        }
        return best;
    }

    /** Starts the push-back save for a knock if one lands you back; see {@link #pushBackKeys}. */
    private boolean startPushBack(LocalPlayer p, BridgeMath.Body body, BridgeMath.World world) {
        if (mc.gui.screen() != null || Freecam.active() != null || !saveEligible(p)) return false;
        int[] k = pushBackKeys(p, body, world);
        if (k == null) return false;
        if (logging()) LOG.info("Block Clutch: push-back save, keys forward={} strafe={}", k[0], k[1]);
        pushBack = true;
        pushTicks = 0;
        pushForward = k[0];
        pushStrafe = k[1];
        knocksHandled = knocks; // a knock from now on ends this save
        pressPushKeys();
        why = "pushing back";
        return true;
    }

    /**
     * One tick of the push-back save. True when it handled the tick; false when it ended and the catch should look at
     * this tick as usual (a new knock, or a forecast that no longer lands).
     */
    private boolean pushBackTick(LocalPlayer p) {
        if (p.isDeadOrDying() || mc.gui.screen() != null || Freecam.active() != null || !saveEligible(p)
                || ++pushTicks > 60) {
            endPushBack();
            why = null;
            return true;
        }
        if (stopped(p) && pushTicks > 1 && lettingGoHolds(p)) {
            if (logging()) LOG.info("Block Clutch: push-back save landed ({} ticks)", pushTicks);
            endPushBack();
            clearKnock();
            why = "caught";
            guardEdge(p);
            return true;
        }
        if (knocks != knocksHandled) { // hit again: plan for the new knock from here
            endPushBack();
            return false;
        }
        // once letting go lands you, the keys stay up: the motion has turned back towards the block, and a push
        // "against the motion" would now push you off it again
        BridgeMath.Body now = body(p);
        BridgeMath.World world = world(p);
        BridgeMath.Body free = BridgeMath.coast(now);
        if (safe(BridgeMath.fly(free, world, java.util.List.of(), FLIGHT), free, world, false)) {
            pushForward = 0;
            pushStrafe = 0;
            pressPushKeys();
            why = "pushing back";
            return true;
        }
        // the keys again from the body now: the yaw may have moved, and the push keeps against the motion until the
        // flight lands. If no key lands it any more, a block catch takes over on this same tick
        int[] k = pushBackKeys(p, now, world);
        if (k == null) {
            if (logging()) LOG.info("Block Clutch: push-back save no longer lands, catching");
            endPushBack();
            return false;
        }
        pushForward = k[0];
        pushStrafe = k[1];
        pressPushKeys();
        why = "pushing back";
        return true;
    }

    /** Whether letting go of the keys now leaves you somewhere you stay: the slide is over or ends on the block. */
    private boolean lettingGoHolds(LocalPlayer p) {
        BridgeMath.Body free = BridgeMath.coast(body(p));
        BridgeMath.World world = world(p);
        return safe(BridgeMath.fly(free, world, java.util.List.of(), FLIGHT), free, world, false);
    }

    private void pressPushKeys() {
        var o = mc.options;
        o.keyUp.setDown(pushForward > 0);
        o.keyDown.setDown(pushForward < 0);
        o.keyLeft.setDown(pushStrafe > 0);
        o.keyRight.setDown(pushStrafe < 0);
        keysHeldBack = true;
    }

    private void endPushBack() {
        pushBack = false;
        giveKeysBack();
    }

    private void holdKeysBack() {
        for (KeyMapping k : new KeyMapping[]{mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight}) {
            k.setDown(false);
        }
        keysHeldBack = true;
    }

    private void giveKeysBack() {
        if (!keysHeldBack) return;
        restoreMovementKeys();
    }

    /** Whether the player is on something that ends a fall: the keys-up save stops there. */
    private static boolean stopped(LocalPlayer p) {
        BlockState feet = p.level().getBlockState(p.blockPosition());
        return p.onGround() || p.isInWater() || p.isInLava() || p.onClimbable() || p.isPassenger()
                || feet.getBlock() instanceof PowderSnowBlock || feet.is(Blocks.COBWEB);
    }

    /** Whether a keys-up save can run: really falling, not in a state where the fall is already handled. */
    private boolean saveEligible(LocalPlayer p) {
        return !p.isCreative() && !p.isSpectator() && !p.getAbilities().mayfly && !p.getAbilities().invulnerable
                && !p.isFallFlying() && !p.hasEffect(MobEffects.SLOW_FALLING) && !p.hasEffect(MobEffects.LEVITATION)
                && mc.gui.screen() == null && Freecam.active() == null;
    }

    private void restoreMovementKeys() {
        for (KeyMapping k : new KeyMapping[]{mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight}) {
            k.setDown(InputSim.heldPhysically(k));
        }
        keysHeldBack = false;
    }

    /**
     * Ends a knock that was marked: down somewhere you stay, or caught on blocks. The hit window ends with it, so the
     * player's own next bounce or lunge is not taken for another knock; a hit still waiting for its motion keeps it.
     */
    private void clearKnock() {
        if (!knocked) return;
        knocked = false;
        hitAt = -1;
    }

    /**
     * Done or called off: keys as the player holds them, slot and view back, the hands let go. {@code caught} is a save
     * that finished (on blocks or somewhere safe), not a run that was dropped.
     */
    private void finish(boolean giveBack, boolean caught) {
        if (logging()) LOG.info("Block Clutch: finish caught={} placed={} ticks={} why={} viewOwned={}", caught,
                placed, ticks, why, viewOwned);
        // the keys go back even with a screen open: the game ignores them there, and closing it must not leave W stuck up;
        // a movement key another module dropped during the catch comes back as the player holds it, not as that module left it
        for (KeyMapping k : new KeyMapping[]{mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight}) {
            k.setDown(InputSim.heldPhysically(k)); // held keys walk on at once, the bridge guard keeps you on
        }
        restoreAttackKey();
        if (useHeldBack) mc.options.keyUse.setDown(InputSim.heldPhysically(mc.options.keyUse));
        released = false;
        useHeldBack = false;
        boolean heldView = HeldView.owner() == this;
        // bridging on, the view stays held to the next hop: let go after every block, your player turned back towards
        // your screen at each landing and round again for the next block, some 45 degrees of yaw each way a hop
        viewBridging = heldView && giveBack && ownCatch && caught && placed > 0 && mc.player != null;
        if (heldView) {
            if (turned && MouseSim.aimingAt(aimYaw, aimPitch)) MouseSim.stop();
            // else your player turns back onto your view (HeldView's catch-up), whatever the outcome
            if (!viewBridging) HeldView.release(this);
        }
        if (giveBack && mc.player != null) {
            boolean slotBack = swapBack.get() && originalSlot >= 0 && ourSlot >= 0 && InputSim.selectedSlot() == ourSlot
                    && originalSlot != ourSlot && mc.gui.screen() == null;
            boolean lookBackNow = turned && !heldView && lookBack.get();
            bridging = ownCatch && caught && placed > 0;
            if ((mc.player.tickCount - lastClickAt < SETTLE || bridgingOn(mc.player)) && (slotBack || lookBackNow)) {
                // the last block is too fresh: both go back once it has settled (see SETTLE), the camera holding still
                settleSlot = slotBack ? originalSlot : -1;
                settleOurSlot = ourSlot;
                settleLook = lookBackNow;
                settleYaw = startYaw;
                settlePitch = startPitch;
                heldYaw = mc.player.getYRot();
                heldPitch = mc.player.getXRot();
                // a turn on to a block that is no longer needed ends here: left to run on, it was taken for a teleport
                // (see settle), the view never went back and the keys ran you back the way you came
                if (turned && !heldView && MouseSim.aimingAt(aimYaw, aimPitch)) MouseSim.stop();
            } else {
                // as the scroll wheel does: at once, so a module that acts later this tick reads the right slot and its
                // own pick is not queued beside this one
                if (slotBack) InputSim.scrollTo(originalSlot);
                if (lookBackNow) {
                    settleYaw = startYaw;
                    settlePitch = startPitch;
                    lookBack();
                }
            }
            if (turned && !heldView && !lookBack.get() && MouseSim.aimingAt(aimYaw, aimPitch)) MouseSim.stop();
        } else if (turned && !heldView && MouseSim.aimingAt(aimYaw, aimPitch)) {
            MouseSim.stop();
        }
        InputLock.release(this);
        if (caught) {
            if (mc.player != null) caughtAt = mc.player.tickCount;
            clearKnock(); // a catch is one save: the next needs another knock
            if (placed > 0 && bridgeGuard.is("After catches") && guardFor.get() > 0 && mc.player != null) {
                guardUntil = mc.player.tickCount + (int) Math.round(guardFor.get() * 20);
            }
        }
        reset();
    }

    /**
     * The slot and the view a finished catch left to go back once its last block has settled ({@link #SETTLE}). Not if
     * the player has picked another slot meanwhile, nor while another module has the hands: it sees to them then.
     */
    private void settle(LocalPlayer p) {
        if (settleSlot < 0 && !settleLook) return;
        int since = p.tickCount - lastClickAt;
        if (settleLook) { // your own mouse moves the view it goes back to, as it does during the look back
            float yaw = p.getYRot() - heldYaw, pitch = p.getXRot() - heldPitch;
            if (Math.hypot(Mth.wrapDegrees(yaw), pitch) > HAND_BACK && !MouseSim.userMoved(HAND_BACK / 2.0, 250)) {
                // a teleport turned you: the view from before it means nothing here, nor do the keys go by it
                settleLook = false;
                bridging = false;
                if (settleSlot < 0) return;
            }
            settleYaw += yaw;
            settlePitch = Math.clamp(settlePitch + pitch, -90, 90);
            heldYaw = p.getYRot();
            heldPitch = p.getXRot();
        }
        if (since >= 0 && since < SETTLE) return; // (a respawn restarts the tick count: nothing to wait for then)
        if (bridgingOn(p)) return;
        if (InputLock.holder() == null) {
            if (settleSlot >= 0 && InputSim.selectedSlot() == settleOurSlot && mc.gui.screen() == null) {
                InputSim.scrollTo(settleSlot);
            }
            if (settleLook) lookBack();
        }
        clearSettle();
    }

    /**
     * Whether the next catch is likely right behind the last one: you jumped or walked off yourself, still hold the way
     * on, and it leads off an edge again. The view and the slot then stay as the catch left them. Going back after
     * every block swung the camera up and down once a hop, and the hotbar with it: crossing a gap this way turned it
     * some 300 degrees a second. A knock, a hit of your own, another slot, a turn of your own mouse or solid ground
     * ahead end it, and so does {@link #BRIDGE_HOLD} without a block.
     */
    private boolean bridgingOn(LocalPlayer p) {
        int since = p.tickCount - lastClickAt;
        if (!bridging || since < 0 || since > BRIDGE_HOLD || p.tickCount - keysAt > KEY_GAP || knocked
                || mc.gui.screen() != null || InputLock.heldByOther(this) || InputSim.heldPhysically(mc.options.keyAttack)
                || settleSlot >= 0 && InputSim.selectedSlot() != settleOurSlot
                || MouseSim.userMoved(HAND_BACK, 250)) {
            return false;
        }
        double[] way = push(p, 1);
        double length = Math.hypot(way[0], way[1]);
        if (length < 1e-6) return true; // between two taps
        for (int blocks = 1; blocks <= BRIDGE_AHEAD; blocks++) {
            if (Edges.leaves(p, way[0] / length * blocks, way[1] / length * blocks,
                    minFall.get() - BridgeMath.FALL_SLACK)) return true;
        }
        return false;
    }

    private void clearSettle() {
        settleSlot = -1;
        settleOurSlot = -1;
        settleLook = false;
    }

    /**
     * Between two hops, renews the view a finished catch held for as long as you bridge on; after that your player
     * turns back onto your view as at the end of any catch. Another module that took the view meanwhile keeps it.
     */
    private void holdViewBetweenHops(LocalPlayer p) {
        if (!viewBridging) return;
        if (HeldView.owner() != this) {
            viewBridging = false;
            return;
        }
        if (bridgingOn(p)) {
            HeldView.hold(this, profile());
            return;
        }
        viewBridging = false;
        HeldView.release(this);
    }

    private void reset() {
        restoreAttackKey();
        active = false;
        ticks = 0;
        age = 0;
        planStart = 0;
        catchPlan = null;
        nextStep = 0;
        wayBack = Double.NaN;
        stalled = 0;
        originalSlot = -1;
        ourSlot = -1;
        turned = false;
        placed = 0;
        spares = 0;
        downTicks = 0;
        viewKept = false;
        viewOwned = false;
        ownCatch = false;
        riding = false;
        handsLost = 0;
    }

    // =====================================================================================================
    // The player and the world, for the planner
    // =====================================================================================================

    private BridgeMath.Body body(LocalPlayer p) {
        Vec3 v = p.getDeltaMovement();
        // the tick that starts on the ground takes the block's slipperiness (LivingEntity.travelInAir)
        double groundDrag = p.level().getBlockState(p.getBlockPosBelowThatAffectsMyMovement()).getBlock().getFriction() * 0.91;
        double ax = 0, az = 0;
        if (!letsGo() || !active && !knocked) {
            // the input keeps pushing the way it does now while in the air (Player.getFlyingSpeed)
            double[] a = push(p, p.isSprinting() ? 0.026 : 0.02);
            ax = a[0];
            az = a[1];
        }
        return new BridgeMath.Body(p.getX(), p.getY(), p.getZ(), v.x, v.y, v.z, p.getGravity(), p.getBbWidth() / 2,
                p.getBbHeight(), p.getEyeHeight(), p.fallDistance, p.onGround(), groundDrag, ax, az,
                riding && active && rideUntil != Integer.MAX_VALUE ? rideUntil - age : Integer.MAX_VALUE);
    }

    /** The body with the push of the movement keys that are down, for as long as they stay so. */
    private BridgeMath.Body pushed(LocalPlayer p, BridgeMath.Body b) {
        double[] a = push(p, p.isSprinting() ? 0.026 : 0.02);
        return new BridgeMath.Body(b.x(), b.y(), b.z(), b.vx(), b.vy(), b.vz(), b.gravity(), b.halfWidth(), b.height(),
                b.eye(), b.fallSoFar(), b.onGround(), b.groundDrag(), a[0], a[1]);
    }

    /** The body with nothing pressed: the flight once the movement keys are let go. */
    private static BridgeMath.Body coast(BridgeMath.Body b) {
        return BridgeMath.coast(b);
    }

    private BridgeMath.World world(LocalPlayer p) {
        Footing footing = LevelFooting.of(p);
        return new BridgeMath.World() {
            @Override
            public boolean empty(int x, int y, int z) {
                return (cell(x, y, z) & 1) != 0;
            }

            @Override
            public boolean support(int x, int y, int z) {
                return (cell(x, y, z) & 2) != 0;
            }

            @Override
            public double floor(double minX, double minZ, double maxX, double maxZ, double fromY, double toY) {
                return footing.below(minX, minZ, maxX, maxZ, fromY, toY);
            }

            /**
             * A jump that comes up short goes down the side of the far platform: without its sides, the forecast came
             * down on a block inside it and took the jump for a safe one.
             */
            @Override
            public double slide(int axis, double[] box, double by) {
                return footing.slide(axis, box, by);
            }

            @Override
            public double bottom() {
                return mc.level.getMinY() - 1;
            }
        };
    }

    /** Bit 1: a block can be placed in this cell. Bit 2: a block can be placed on this one's faces. */
    private byte cell(int x, int y, int z) {
        long key = BridgeMath.pack(x, y, z);
        if (cells.containsKey(key)) return cells.get(key);
        BlockPos pos = new BlockPos(x, y, z);
        byte v = 0;
        if (mc.level.isInWorldBounds(pos)) {
            BlockState state = mc.level.getBlockState(pos);
            if (state.canBeReplaced()) {
                // nobody else in the way: the game refuses a block that would go into any entity (isUnobstructed)
                boolean free = mc.level.getEntities(mc.player, new AABB(pos),
                        e -> e.blocksBuilding && !e.isRemoved()).isEmpty();
                if (free) v |= 1;
            } else if (supports(state, pos)) {
                v |= 2;
            }
        }
        cells.put(key, v);
        return v;
    }

    /**
     * A full block a click places against rather than uses: one with a menu (a crafting table, a chest) or a reaction
     * (a note block, a respawn anchor) would take the click instead.
     */
    public static boolean supports(BlockState state, BlockPos pos) {
        if (!state.isCollisionShapeFullBlock(mc.level, pos) || state.hasBlockEntity()) return false;
        Block b = state.getBlock();
        if (b instanceof NoteBlock || b instanceof RespawnAnchorBlock) return false;
        return state.getMenuProvider(mc.level, pos) == null;
    }

    /**
     * The hotbar slot of a block to catch with: a full solid block that stays where it is put (not sand or gravel) and
     * you stop on (not slime or ice) safely (not magma). The one in hand first, then the biggest stack.
     */
    private static int blockSlot(LocalPlayer p) {
        int sel = p.getInventory().getSelectedSlot();
        if (usable(p.getInventory().getItem(sel))) return sel;
        int best = -1, count = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (usable(s) && s.getCount() > count) {
                best = i;
                count = s.getCount();
            }
        }
        return best;
    }

    public static boolean usable(ItemStack s) {
        if (s.isEmpty() || !(s.getItem() instanceof BlockItem bi)) return false;
        Block b = bi.getBlock();
        if (b instanceof FallingBlock || b instanceof TntBlock || b instanceof MagmaBlock) return false;
        // slime bounces you and ice slides you on: either can throw you off the end of the new blocks
        if (b.getFriction() > 0.6f) return false;
        BlockState state = b.defaultBlockState();
        return !state.hasBlockEntity() && state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }
}
