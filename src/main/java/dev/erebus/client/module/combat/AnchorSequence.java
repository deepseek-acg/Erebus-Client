package dev.erebus.client.module.combat;

import dev.erebus.client.debug.Debuggable;
import dev.erebus.client.debug.Trace;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.HeldView;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.input.PlayerKeys;
import dev.erebus.client.input.ViewHistory;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.crystal.FriendBlast;
import dev.erebus.client.module.combat.crystal.LootWatch;
import dev.erebus.client.module.WorldRender;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ColorSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.util.ExplosionDamage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CartographyTableBlock;
import net.minecraft.world.level.block.CaveVinesBlock;
import net.minecraft.world.level.block.CaveVinesPlantBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DragonEggBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.GrindstoneBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.LoomBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.StonecutterBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The respawn anchor sequence shared by Safe Anchor and Anchor Aura: place an anchor, charge it with
 * glowstone, wall the blast off with a shield block, detonate, check it went off. Ported from Mist, stage for stage.
 *
 * <p>Everything is simulated input, never hand-built interactions or packets: the hotbar slot is picked with its
 * number key, the camera turns through synthetic mouse movement ({@link MouseSim}), crouching is the sneak key,
 * and every click is the use key on whatever the game's own crosshair hits. Before each click the crosshair is
 * predicted with the game's raycast ({@link Crosshair}), so snow layers, plants, berry bushes or entities in the
 * way are aimed around rather than clicked, and a click only goes out once the crosshair has stayed on the target
 * long enough that the server already has the view.
 */
public abstract class AnchorSequence extends Module implements Debuggable {
    // timing
    protected NumberSetting startDelay;
    protected NumberSetting placeDelay;
    protected NumberSetting chargeDelay;
    protected NumberSetting shieldDelay;
    protected NumberSetting noShieldDelay;
    protected NumberSetting swapDelay;
    protected NumberSetting settleTicks;
    protected NumberSetting sneakDelay;
    protected NumberSetting standDelay;
    protected NumberSetting randomExtra;
    protected NumberSetting randomExtraChance;
    protected ModeSetting randomMode;
    protected NumberSetting verifyDelay;
    protected NumberSetting chargeRetries;
    protected NumberSetting detonateRetries;
    protected NumberSetting timeout;
    // camera
    protected RangeSetting turnSpeed;
    protected NumberSetting easing;
    protected NumberSetting curve;
    protected NumberSetting overshootChance;
    protected NumberSetting overshootAmount;
    protected ModeSetting aimPoint;
    protected NumberSetting edgeMargin;
    protected NumberSetting pull;
    /**
     * The player flicked away from a spot in this sequence (or this held streak), or held the key, where the camera
     * is theirs all along: the look back is skipped, so the camera isn't dragged back to where they were before it.
     */
    private boolean lookBackForfeited;
    protected BoolSetting lookBack;
    protected NumberSetting lookBackDelay;
    protected RangeSetting lookBackSpeed;
    // shield
    protected ModeSetting shieldMode;
    protected NumberSetting shieldThreshold;
    protected ModeSetting shieldBlock;
    protected BoolSetting crouchPlace;
    protected NumberSetting shieldRange;
    protected NumberSetting shieldRetries;
    protected BoolSetting detonateUnshielded;
    // items
    protected ModeSetting detonateWith;
    protected NumberSetting detonateSlot;
    protected BoolSetting swapBack;
    /** After a sequence, go to the pearl slot instead of the player's, so the pearl is ready again. */
    protected BoolSetting pearlBack;
    /** How far the opponent must have moved since the blast before the pearl is worth going back to. */
    protected NumberSetting pearlBackRange;
    // safety
    protected BoolSetting antiSuicide;
    protected NumberSetting safetyMargin;
    private BoolSetting protectFriends;
    private NumberSetting maxFriendDamage;
    private BoolSetting protectLoot;
    private NumberSetting lootTime;
    protected ModeSetting usingItem;
    protected BoolSetting onlyOnGround;
    protected BoolSetting warnings;
    // render
    protected BoolSetting showTarget;
    protected ColorSetting anchorColor;
    protected ColorSetting shieldColor;

    protected enum Stage { PLACE, CHARGE, SHIELD, SNEAK_PLACE, UNSNEAK, SHIELD_CHECK, DETONATE, VERIFY, DONE }

    /** What a stage's click managed: sent, still turning or waiting, or impossible. */
    protected enum Action { CLICKED, AIMING, REFUSED }

    private record ShieldPlan(BlockPos pos, Direction supportSide, boolean needsSneak, boolean replace) {
    }

    // ---- sequence state ----
    protected Stage stage;
    protected BlockPos anchorPos;
    private BlockHitResult lookHit;
    private ShieldPlan pendingShield;
    private int wait;
    protected int ticksRunning;
    private boolean actedThisTick;
    private boolean pressedSneak;
    private boolean forcedStand;
    private int standTick = -100;
    private int sneakTick = -100;
    private int swapTick = -100;
    private int chargeAttempts;
    private int detonateAttempts;
    private int detonateTick;
    /** The sub-tick jitter on the times checked every tick, each rolled once per swap, crouch, stand, detonate or target. */
    private final Jitter.Held settleRoll = new Jitter.Held(), swapRoll = new Jitter.Held(), sneakRoll = new Jitter.Held(),
            standRoll = new Jitter.Held(), verifyRoll = new Jitter.Held();
    /** The anchor's charges when the last detonate click went out, to tell a click that charged it from a dropped one. */
    private int detonateCharges;
    private int placeChecks;
    private boolean chargeClicked;
    private BlockPos chargeFacePos;
    private boolean glowstoneBeforeCharge;
    private BlockPos shieldTarget;
    private int shieldAttempts;
    private int shieldClickTick = -1;
    private int shieldCheckWaits;
    private final Set<BlockPos> failedShields = new HashSet<>();

    // ---- the terminal's recording and counters ----
    private final Trace trace = new Trace();
    private int statStarted;
    private int statCompleted;
    private int statTicksSum;
    private int statTicksMin = Integer.MAX_VALUE;
    private int statTicksMax;
    /** Per stage, the clicks made and the sum of the sequence tick each was made on. */
    private final java.util.EnumMap<Stage, int[]> statClicks = new java.util.EnumMap<>(Stage.class);
    private final java.util.Map<String, Integer> statAborts = new java.util.HashMap<>();
    // reasons a press couldn't start one, counted per tick refused (a held key is refused every tick)
    private final java.util.Map<String, Integer> statRefusals = new java.util.HashMap<>();

    // ---- input state ----
    private int originalSlot = -1;
    private boolean restorePending;
    /** The opponent the anchor was for, and where they were when it went off. */
    private LivingEntity backWho;
    private Vec3 backWhere;
    private float startYaw;
    private float startPitch;
    private Crosshair.Aim aim;
    private BlockPos aimBlock;
    private Direction aimFace;
    /**
     * Times in a row the view for the same target had to be solved again because the last one stopped landing, with
     * the crosshair never reaching the target in between. A target the crosshair lands on and slips off again (circling
     * a block close by) is still being reached and keeps its chase.
     */
    private int chaseTicks;
    /**
     * How many times in a row a target may slip out from under its view, without the crosshair reaching it, before it
     * is given up. Moving (a strafe circles you round a block at your feet at ~12° a tick) could keep a target running
     * ahead of the camera; this stops such a chase from holding the camera until the sequence times out four seconds
     * later.
     */
    static final int CHASE_LIMIT = 10;
    /** Ticks a click was due in a held spam with the crosshair off the anchor and no turn to it. */
    private int offTicks;
    /** Ticks this anchor has taken in hidden turns. */
    private int turnedTicks;
    /** The last client tick the player was turned away from their view for an anchor, or on the way back to it. */
    private long hiddenTurnAt = -100;
    /** Why no anchor starts with the crosshair on nothing. */
    protected static final String NOT_LOOKING = "you are not looking at a block";

    protected AnchorSequence(String name, String description, Category category) {
        super(name, description, category);
    }

    /** Adds the sequence's settings. Subclasses call this where they want them listed. */
    protected final void addSequenceSettings() {
        group("Timing");
        startDelay = add(new NumberSetting("Start delay", "Ticks to wait before starting.", 0, 0, 20, 1));
        placeDelay = add(new NumberSetting("Place delay", "Ticks to wait after placing the anchor.", 0, 0, 20, 1));
        chargeDelay = add(new NumberSetting("Charge delay", "Ticks to wait after charging the anchor.", 0, 0, 20, 1));
        shieldDelay = add(new NumberSetting("Shield delay", "Ticks to wait after the shield is placed before detonating.", 0, 0, 20, 1));
        noShieldDelay = add(new NumberSetting("No-shield delay", "Ticks to wait before detonating when no shield is placed.", 0, 0, 20, 1));
        swapDelay = add(new NumberSetting("Swap delay", "Ticks between switching hotbar slots and clicking. 0 clicks in the same tick.", 0, 0, 10, 1));
        settleTicks = add(new NumberSetting("Settle time", "How many ticks your crosshair has to be on the target "
                + "before clicking, so the server sees you looking at it first. 1 is the lowest safe value. Doesn't "
                + "affect Spam while held.", 1, 1, 10, 1));
        sneakDelay = add(new NumberSetting("Crouch delay", "Ticks crouched before a crouch-place click.", 1, 1, 10, 1));
        standDelay = add(new NumberSetting("Stand delay", "Ticks standing before charging or detonating. A crouched click uses the anchor instead.", 1, 1, 10, 1));
        randomExtra = add(new NumberSetting("Random extra", "Adds up to this many random ticks to each delay.",
                0, 0, 10, 1));
        randomExtraChance = add(new NumberSetting("Random extra chance", "The chance for a delay to get its random "
                + "extra ticks.", 100, 0, 100, 5).unit("%"));
        randomMode = add(new ModeSetting("Random spread", "Uniform: any amount up to the maximum. Gaussian: usually "
                + "around half of it.",
                "Uniform", "Uniform", "Gaussian").visibleWhen(() -> randomExtra.intValue() > 0));
        verifyDelay = add(new NumberSetting("Detonate retry", "How many ticks to wait before trying to blow up the "
                + "anchor again.", 5, 2, 20, 1));
        chargeRetries = add(new NumberSetting("Charge attempts", "Maximum attempts to charge the anchor.", 3, 1, 6, 1));
        detonateRetries = add(new NumberSetting("Detonate attempts", "Maximum detonate clicks before giving up.", 3, 1, 6, 1));
        timeout = add(new NumberSetting("Timeout", "Give up after this many ticks.", 80, 20, 200, 5));

        group("Camera");
        turnSpeed = add(new RangeSetting("Turn speed", "How fast the camera turns, in degrees per second. It starts "
                + "fast and slows down as it lines up.", 150, 1500, 5, 3000, 5)
                .unit("°/s").logScale().legacy("min_speed", "max_speed"));
        easing = add(new NumberSetting("Easing", "How sharply the turn settles. Higher values snap faster. Lower values glide.", 26, 2, 50, 1));
        // 0.08 was the old default; it was off the 0.05 step grid, so loaded configs saved it back as 0.1
        curve = add(new NumberSetting("Curve", "How much the turn path bows to the side, like a hand moving a mouse.",
                0.18, 0, 0.6, 0.02).formerDefault(1, 0.08, 0.1));
        overshootChance = add(new NumberSetting("Overshoot chance", "Chance for a larger turn to go slightly past the target and come back.", 0, 0, 1, 0.05));
        overshootAmount = add(new NumberSetting("Overshoot amount", "How far past the target an overshoot goes, in degrees.", 1.5, 0.5, 8, 0.5)
                .visibleWhen(() -> overshootChance.get() > 0));
        aimPoint = add(new ModeSetting("Aim point", "Where on the block to aim. Nearest: the smallest turn. Center: "
                + "the middle. Random: anywhere that works.", "Nearest", "Nearest", "Center", "Random"));
        edgeMargin = add(new NumberSetting("Edge margin", "Distance the aim point keeps from the face edges, as a fraction of the face.", 0.12, 0.05, 0.45, 0.01));
        pull = add(new NumberSetting("Pull", "How much of your own mouse movement is blocked while the camera turns. "
                + "At 100% you can't move the camera until the turn is done. Doesn't change how fast it turns.",
                70, 0, 100, 1).unit("%")
                .formerDefault(1, 100));
        lookBack = add(new BoolSetting("Look back", "Turn back to where you were looking when it's done. Moving your "
                + "mouse cancels it. Never happens with Spam while held.", true));
        lookBackDelay = add(new NumberSetting("Look back delay", "Ticks to wait before turning back.", 0, 0, 40, 1).visibleWhen(lookBack::get));
        lookBackSpeed = add(new RangeSetting("Look back speed", "How fast to turn back, in degrees per second. It "
                + "starts fast and slows down at the end.", 150, 600, 5, 3000, 5)
                .unit("°/s").logScale().legacyNumber().visibleWhen(lookBack::get));

        group("Shield");
        shieldMode = add(new ModeSetting("Shield", "Always: shield every blast. When exposed: only shield blasts that "
                + "would hurt you. Never: blow it up right after charging.",
                "Always", "Always", "When exposed", "Never"));
        shieldThreshold = add(new NumberSetting("Exposed above", "When exposed: only shield blasts that would deal "
                + "more than this much damage to you.",
                0.5, 0, 20, 0.5).visibleWhen(() -> shieldMode.is("When exposed")));
        shieldBlock = add(new ModeSetting("Shield block", "What to shield with. Obsidian survives the blast, "
                + "glowstone doesn't. Any solid: the first full block in your hotbar.",
                "Glowstone", "Glowstone", "Obsidian", "Any solid")
                .visibleWhen(() -> !shieldMode.is("Never")));
        crouchPlace = add(new BoolSetting("Crouch place", "Sneak when placing the shield against the anchor, so you "
                + "don't use the anchor by accident.", true).visibleWhen(() -> !shieldMode.is("Never")));
        shieldRange = add(new NumberSetting("Shield search", "How far from the anchor, in blocks, to search for a shield spot between it and you.", 3, 1.5, 4.5, 0.5)
                .visibleWhen(() -> !shieldMode.is("Never")));
        shieldRetries = add(new NumberSetting("Shield retries", "Extra shield spots to try if a placement fails.", 2, 0, 5, 1)
                .visibleWhen(() -> !shieldMode.is("Never")));
        detonateUnshielded = add(new BoolSetting("Detonate if shield fails", "Blow it up even if the shield couldn't "
                + "be placed. Turning this off cancels instead.", false).visibleWhen(() -> !shieldMode.is("Never")));

        group("Items");
        detonateWith = add(new ModeSetting("Detonate with", "What to hold when blowing up the anchor. Empty slot: an "
                + "empty hotbar slot, or a safe item if you have none. Safe item: something that won't be placed or "
                + "used. Slot: the slot you pick below.", "Empty slot", "Empty slot", "Safe item", "Slot"));
        detonateSlot = add(new NumberSetting("Detonate slot", "Hotbar slot (1-9) to hold when detonating.", 9, 1, 9, 1).visibleWhen(() -> detonateWith.is("Slot")));
        swapBack = add(new BoolSetting("Swap back", "Return to your previous hotbar slot.", true));
        pearlBack = add(new BoolSetting("Switch back to pearl", "Switch to your pearls after the blast if your "
                + "opponent got away. Safe Anchor does this whenever you have a pearl.", false));
        pearlBackRange = add(new NumberSetting("Pearl back beyond", "How far your opponent has to be from you and the "
                + "blast before switching to your pearls. 0 always switches.", 5, 0, 16, 0.5)
                .unit(" blocks").visibleWhen(() -> pearlBack.get() && targetsOpponent()));

        group("Safety");
        antiSuicide = add(new BoolSetting("Anti suicide", "Cancel before detonating if the blast could kill you.", true));
        safetyMargin = add(new NumberSetting("Safety margin", "Health (half hearts) to keep above the estimated blast damage.", 2, 0, 10, 0.5)
                .visibleWhen(antiSuicide::get));
        protectFriends = add(new BoolSetting("Protect friends", "Never set off an anchor that would hurt a friend or "
                + "teammate too much, even when it's meant for someone else.", false));
        maxFriendDamage = add(new NumberSetting("Max friend damage", "The most damage an anchor can deal to a friend, "
                + "in half hearts. One that could kill them is never used.", 4, 0, 36, 0.5)
                .visibleWhen(protectFriends::get));
        protectLoot = add(new BoolSetting("Protect loot", "After a player dies nearby, don't use anchors within 10 "
                + "blocks of their items until they are picked up.", false));
        lootTime = add(new NumberSetting("Loot time", "How long to protect items nobody picks up.", 20, 5, 120, 5)
                .unit(" s").visibleWhen(protectLoot::get));
        usingItem = add(new ModeSetting("While using an item", "Wait for you to stop eating, drinking, or blocking, or cancel the sequence.",
                "Wait", "Wait", "Cancel"));
        onlyOnGround = add(new BoolSetting("Only on ground", "Do not start while airborne.", false));
        warnings = add(new BoolSetting("Warnings", "Show a notification when a sequence cannot start or is cancelled, with the reason.", true));

        group("Render");
        showTarget = add(new BoolSetting("Show target", "Outline the anchor and shield spots while the sequence runs.", true));
        anchorColor = add(new ColorSetting("Anchor color", 0xFFFF6B35).visibleWhen(showTarget::get));
        shieldColor = add(new ColorSetting("Shield color", 0xFFFFD24A).visibleWhen(showTarget::get));
        addVisuals("Shows each step at the anchor, the planned shield, the blast radius, the aim point, and the target.");
        addTagSize();
        advanced("Place delay", "Charge delay", "Shield delay", "No-shield delay", "Swap delay", "Settle time",
                "Crouch delay", "Stand delay", "Random extra", "Random extra chance", "Random spread", "Detonate retry",
                "Charge attempts", "Detonate attempts", "Timeout", "Easing", "Curve", "Overshoot chance",
                "Overshoot amount", "Aim point", "Edge margin", "Pull", "Look back delay", "Look back speed",
                "Exposed above", "Crouch place", "Shield search", "Shield retries", "Detonate if shield fails",
                "Pearl back beyond", "Safety margin", "While using an item", "Warnings");
    }

    /** The opponent this sequence is for, for the visuals (Anchor Aura has one). */
    protected net.minecraft.world.entity.LivingEntity visualTarget() {
        return null;
    }

    /** Whether this module works a sequence on an opponent, so the pearl back distance has something to measure. */
    protected boolean targetsOpponent() {
        return false;
    }

    /** A line about the spot for the visuals, e.g. the damage it should do. */
    protected String visualDetail() {
        return null;
    }

    // =====================================================================================================
    // Hooks for subclasses
    // =====================================================================================================

    /** Called every pre-tick while no sequence is running. */
    protected abstract void idleTick();

    /** Called when a sequence ends; {@code completed} is false when it was cancelled. */
    protected void onSequenceEnd(boolean completed) {
    }

    /** True if the sequence should be dropped right now (e.g. the hold key was let go). */
    protected boolean shouldStop() {
        return false;
    }

    /** Whether a shield block between the blast and the player could help here; subclasses may rule it out. */
    protected boolean shieldHelps() {
        return true;
    }

    /**
     * Called before each step while the anchor isn't down or isn't charged yet, for a subclass that picks spots itself:
     * it can move the sequence with {@link #retarget} or end it.
     */
    protected void review() {
    }

    /** Whether a shield there would also keep the blast off the opponent. Such a cell is taken only when no other is. */
    protected boolean coversOpponent(BlockPos shield) {
        return false;
    }

    /** What to do with the charged anchor now: set it off, wait with the crosshair on it, or leave it. */
    protected AnchorRules.Fire fire() {
        return AnchorRules.Fire.NOW;
    }

    /** The click that sets the anchor off went out. */
    protected void detonateClicked() {
    }

    /** The anchor went off, this many ticks after that click. */
    protected void blastSeen(int ticks) {
    }

    /** Whether to show this cancel reason (with Warnings on); a subclass that retries fast can skip repeats. */
    protected boolean shouldWarn(String reason) {
        return true;
    }

    /**
     * What the player's press is. A {@link KeyPress.Kind#HOLD} runs with no shield and no Anti suicide check, and
     * clicks only what the player's own crosshair is on: the camera is never turned. The one exception is
     * {@link #finishesAnchors}, which turns the player but not the camera. While it is still
     * {@link KeyPress.Kind#UNDECIDED} the camera isn't turned either, and the shield decision waits.
     */
    protected KeyPress.Kind press() {
        return KeyPress.Kind.TAP;
    }

    /**
     * Whether a held spam turns the player to an anchor that is down but no longer under their crosshair (the blast
     * before it dug the floor away), with the camera left where they look ({@link HeldView}).
     */
    protected boolean finishesAnchors() {
        return false;
    }

    /** An anchor spot, and the block and face looked at to place it. */
    protected record Spot(BlockPos anchor, BlockHitResult look) {
    }

    /** The anchor spot under the player's crosshair, or null: where a held spam's next anchor goes. */
    protected Spot spotUnderCrosshair() {
        return null;
    }

    private boolean spamming() {
        return press() == KeyPress.Kind.HOLD;
    }

    /** Whether the camera is the player's alone. */
    private boolean handsOff() {
        return press() != KeyPress.Kind.TAP;
    }

    // =====================================================================================================
    // Lifecycle
    // =====================================================================================================

    @Override
    public String modernOnly() {
        return "1.8 servers have no respawn anchors to charge.";
    }

    @Override
    protected void onEnable() {
        restorePending = false;
        stage = null;
    }

    @Override
    protected void onDisable() {
        if (sequenceActive()) endSequence(false);
    }

    protected final void resetSequence() {
        releaseSneak();
        stage = null;
        anchorPos = null;
        lookHit = null;
        pendingShield = null;
        wait = 0;
        ticksRunning = 0;
        pressedSneak = false;
        forcedStand = false;
        standTick = -100;
        sneakTick = -100;
        swapTick = -100;
        chargeAttempts = 0;
        detonateAttempts = 0;
        placeChecks = 0;
        chargeClicked = false;
        chargeFacePos = null;
        shieldTarget = null;
        shieldAttempts = 0;
        shieldClickTick = -1;
        shieldCheckWaits = 0;
        failedShields.clear();
        aim = null;
        chaseTicks = 0;
        offTicks = 0;
        turnedTicks = 0;
        HeldView.release(this);
    }

    /**
     * A tick with no world (the title screen, a disconnect, the loading screen between worlds). A one-shot sequence
     * ends with it; a module meant to stay on overrides this to drop only what belonged to the old world.
     */
    protected void withoutWorld() {
        setEnabled(false, false);
    }

    public final boolean sequenceActive() {
        return stage != null && stage != Stage.DONE;
    }

    @Override
    public void onPreTick() {
        sequenceTick();
        holdHand();
    }

    /**
     * Pull: holds back that share of the player's own mouse movement while the sequence turns the camera, renewed every
     * tick. Between turns (a settle, a wait, eating) and in the look back, all of it counts.
     */
    private void holdHand() {
        boolean turning = !handsOff() && sequenceActive() && InputLock.holder() == this
                && MouseSim.active() && !MouseSim.returning();
        if (turning) MouseSim.handShare(this, 1 - pull.get() / 100);
        else MouseSim.handShareOff(this);
    }

    /** One tick of the sequence: everything that ends or holds it, then its steps ({@link #step}). */
    private void sequenceTick() {
        if (mc.player == null || mc.level == null) {
            if (sequenceActive()) endSequence(false);
            withoutWorld();
            return;
        }
        if (sequenceActive() && InputLock.lost(this)) { // something the player triggered took the hands over
            dropSequence();
            return;
        }
        if (sequenceActive() && shouldStop()) {
            endSequence(false);
            return;
        }
        if (!sequenceActive()) {
            if (InputLock.heldByOther(this)) return;
            idleTick();
            // a sequence started from idle with no start delay acts in this same tick: a held streak's next anchor goes
            // down the tick after the last blast is seen, not a tick later
            if (!sequenceActive() || wait > 0) return;
        }
        if (++ticksRunning > timeout.intValue()) {
            abort("timed out");
            return;
        }
        // a held spam goes where the player looks anyway (followLook, useOn): no flick has to free them from it
        if (!spamming() && flickedAway()) {
            // the player has turned away from the spot: give it up where it is, and don't pull them back to it
            lookBackForfeited = true;
            trace.add("let go: you looked away (at " + stage.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ')
                    + ", tick " + ticksRunning + ")");
            endSequence(false);
            return;
        }
        // a dead player or an open screen can't click: hold the sequence rather than spend it (ViewHistory breaks its
        // run of views there too, so the first click after the screen can't ride on views from before it)
        if (mc.player.isDeadOrDying() || mc.gui.screen() != null) return;
        if (HeldView.owner() == this) {
            hiddenTurnAt = Trace.now();
            if (!HeldView.syncing()) HeldView.hold(this, profile()); // renewed until the anchor has had its last click
        }
        // Keep view: the player's body is still turning back onto their view, and a click now would go where it faces.
        // Whether the anchor went off can be seen meanwhile
        if (handsOff() && HeldView.syncing() && stage != Stage.VERIFY) return;
        if (wait > 0) {
            wait--;
            return;
        }
        step();
    }

    /** Whether this module's keybind is physically held. */
    protected final boolean keyHeld() {
        int key = keybind.get();
        return key >= 0 && PlayerKeys.keyDown(key);
    }

    // =====================================================================================================
    // Start
    // =====================================================================================================

    /**
     * Why an anchor at {@code anchor} must not go off for someone else's sake (Protect loot, Protect friends), or null.
     * Rated without a shield, which covers you and not the friend beside you.
     */
    protected final String othersWhy(BlockPos anchor) {
        if (protectLoot.get() && LootWatch.inReach(Vec3.atCenterOf(anchor), ExplosionDamage.ANCHOR_POWER,
                lootTime.intValue() * 20)) return "it would destroy the loot";
        return protectFriends.get() && FriendBlast.anchorHurts(anchor, maxFriendDamage.floatValue())
                ? "a friend is too close" : null;
    }

    /** Whether an anchor sequence could start now at all (dimension, ground, items). */
    protected final String cannotStart(boolean needAnchor) {
        if (mc.level.dimension() == Level.NETHER) return "anchors don't explode in the Nether";
        if (onlyOnGround.get() && !mc.player.onGround()) return "you're in the air";
        if (needAnchor && findItemSlot(Items.RESPAWN_ANCHOR) == -1) return "no respawn anchor in your hotbar";
        if (findItemSlot(Items.GLOWSTONE) == -1) return "no glowstone in your hotbar";
        return null;
    }

    /**
     * Starts a sequence on {@code anchor}. {@code look} is where the player was looking (the face to place the
     * anchor on), or null to find a support face. Returns false if it couldn't start.
     */
    protected final boolean beginAt(BlockPos anchor, BlockHitResult look) {
        resetSequence();
        if (dev.erebus.client.module.render.Freecam.active() != null) {
            abort("Freecam is on");
            return false;
        }
        BlockState state = mc.level.getBlockState(anchor);
        boolean isAnchor = state.is(Blocks.RESPAWN_ANCHOR);
        boolean charged = isAnchor && state.getValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES) > 0;
        String why = charged ? cannotStartCharged() : cannotStart(!isAnchor);
        if (why == null) why = othersWhy(anchor);
        if (why != null) {
            abort(why);
            return false;
        }
        // in a streak of sequences, keep what the player had before the first one. Your press takes the hands from
        // whoever has them (below): then it's your slot that counts, not the one they borrowed
        if (!restorePending) originalSlot = InputSim.slotToGiveBack(InputLock.heldByOther(this));
        // a press not decided yet has not turned the camera, so its retry starts from where the player looks now
        if (!restorePending || press() == KeyPress.Kind.UNDECIDED) {
            lookBackForfeited = false;
            startYaw = mc.player.getYRot();
            startPitch = mc.player.getXRot();
        }
        restorePending = false;
        statStarted++;
        trace.add("start at " + anchor.toShortString() + (look == null ? "" : ", looking at " + look.getBlockPos().toShortString()));
        rememberBack(visualTarget()); // from here on, how far they've moved is measured against where they started
        anchorPos = anchor;
        lookHit = look;
        if (startedByPlayer()) InputLock.take(this);
        else if (!InputLock.tryClaim(this)) return false;
        // whoever's it is: a look back, or a turn of the module the hands were just taken from. A sequence that aims
        // would replace it with its own, this one would let it carry the player's crosshair off the anchor
        if (handsOff()) MouseSim.stop();
        stage = charged ? Stage.SHIELD : (isAnchor ? Stage.CHARGE : Stage.PLACE);
        wait = delay(startDelay);
        standUp(); // a crouched click on an anchor places the held item instead of using the anchor
        return true;
    }

    private String cannotStartCharged() {
        if (mc.level.dimension() == Level.NETHER) return "anchors don't explode in the Nether";
        if (onlyOnGround.get() && !mc.player.onGround()) return "you're in the air";
        return null;
    }

    // =====================================================================================================
    // Stage machine
    // =====================================================================================================

    private void step() {
        actedThisTick = false; // at most one pass through the stages, and at most one click per tick
        // before every click up to the one that sets it off, and for a held spam too: someone may have walked in, or
        // died, since it began
        String others = stage == Stage.VERIFY ? null : othersWhy(anchorPos);
        if (others != null) {
            abort(others);
            return;
        }
        if (stage == Stage.PLACE || stage == Stage.CHARGE) review();
        for (int i = 0; i < Stage.values().length && sequenceActive() && wait == 0 && !actedThisTick; i++) {
            switch (stage) {
                case PLACE -> {
                    if (spamming() && !followLook()) return;
                    if (stage != Stage.PLACE) continue; // they look at an anchor that is already there
                    switch (placeAnchor()) {
                        case REFUSED -> {
                            abort("can't place the anchor there");
                            return;
                        }
                        case AIMING -> {
                            return;
                        }
                        case CLICKED -> {
                            stage = Stage.CHARGE;
                            wait = delay(placeDelay);
                        }
                    }
                }
                case CHARGE -> {
                    if (!mc.level.getBlockState(anchorPos).is(Blocks.RESPAWN_ANCHOR)) {
                        if (++placeChecks > 6) { // the placement never showed up
                            abort("the anchor didn't appear");
                            return;
                        }
                        stage = Stage.PLACE;
                        wait = 1;
                        return;
                    }
                    if (!readyStanding()) return;
                    switch (charge()) {
                        case REFUSED -> {
                            abort("can't reach the anchor to charge it");
                            return;
                        }
                        case AIMING -> {
                            return;
                        }
                        case CLICKED -> {
                            chargeAttempts++;
                            stage = Stage.SHIELD;
                            // the result is checked from the next tick on (this tick's click ends the pass): the game
                            // predicts the charge, or the glowstone placed instead, as it sends the click
                            // (MC MultiPlayerGameMode.java:345, RespawnAnchorBlock.java:82), so no extra tick is needed
                            wait = delay(chargeDelay);
                        }
                    }
                }
                case SHIELD -> {
                    if (chargeClicked) {
                        if (!mc.level.getBlockState(anchorPos).is(Blocks.RESPAWN_ANCHOR)) {
                            abort("the anchor is gone");
                            return;
                        }
                        // glowstone on the clicked face means the click placed a block instead of charging
                        boolean failed = chargeFacePos != null && !glowstoneBeforeCharge && mc.level.getBlockState(chargeFacePos).is(Blocks.GLOWSTONE);
                        chargeClicked = false;
                        if (failed) {
                            if (chargeAttempts >= chargeRetries.intValue()) {
                                abort("couldn't charge the anchor");
                                return;
                            }
                            stage = Stage.CHARGE;
                            wait = 1;
                            return;
                        }
                    }
                    if (press() == KeyPress.Kind.UNDECIDED) return; // a hold gets no shield: wait to see if it is one
                    if (spamming() || !shieldHelps() || !needsShield()) {
                        trace.add("no shield: " + (spamming() ? "spamming (key held)"
                                : !shieldHelps() ? "anchor above your feet" : shieldMode.is("Never") ? "Shield is Never"
                                : "the blast wouldn't reach you"));
                        stage = Stage.DETONATE;
                        wait = delay(noShieldDelay);
                        continue;
                    }
                    ShieldPlan plan = findShieldSlot() != -1 ? planShield() : null;
                    if (plan == null) {
                        if (shieldAttempts > 0 && !detonateUnshielded.get()) {
                            abort("couldn't place the shield, sequence cancelled");
                            return;
                        }
                        stage = Stage.DETONATE; // no room for a shield: detonate straight away
                        wait = delay(noShieldDelay);
                    } else if (plan.supportSide() == null && !plan.replace()) {
                        stage = Stage.DETONATE; // a full block already sits between the blast and you
                        wait = delay(shieldDelay);
                    } else if (!plan.needsSneak()) {
                        Action a = placeShield(plan);
                        if (a == Action.AIMING) return;
                        if (a == Action.CLICKED) aimAhead(anchorPos, plan.pos());
                        stage = Stage.SHIELD_CHECK;
                        wait = 0;
                    } else {
                        // crouch first: the server only sees it after this tick's input, so the click comes later. The
                        // turn to the shield spot starts in this same pass (the click itself waits for the crouch)
                        pressSneak();
                        pendingShield = plan;
                        stage = Stage.SNEAK_PLACE;
                        wait = 0;
                    }
                }
                case SNEAK_PLACE -> {
                    Action a = placeShield(pendingShield);
                    if (a == Action.AIMING) return;
                    if (a == Action.CLICKED) aimAhead(anchorPos, pendingShield.pos());
                    pendingShield = null;
                    // stay crouched until the click has been sent: the game sends it in this tick's input step, before
                    // the crouch state of this tick, so letting go next tick reaches the server after the click
                    stage = Stage.UNSNEAK;
                    wait = 0;
                }
                case UNSNEAK -> {
                    releaseSneak();
                    standTick = ticksRunning;
                    stage = Stage.SHIELD_CHECK;
                    wait = 0;
                }
                case SHIELD_CHECK -> {
                    if (shieldClickTick < 0 || mc.player.tickCount <= shieldClickTick) {
                        if (++shieldCheckWaits > 6) shieldClickTick = -2; // never clicked: failed
                        else {
                            wait = 1;
                            return;
                        }
                    }
                    if (shieldTarget != null && shieldClickTick != -2 && isShielded(shieldTarget)) {
                        stage = Stage.DETONATE;
                        wait = Math.max(0, delay(shieldDelay) - 1);
                    } else {
                        if (shieldTarget != null) failedShields.add(shieldTarget);
                        if (shieldAttempts > shieldRetries.intValue()) {
                            if (!detonateUnshielded.get()) {
                                abort("couldn't place the shield, sequence cancelled");
                                return;
                            }
                            stage = Stage.DETONATE;
                        } else {
                            stage = Stage.SHIELD;
                        }
                        wait = 0;
                    }
                }
                case DETONATE -> {
                    if (!readyStanding()) return;
                    if (!mc.level.getBlockState(anchorPos).is(Blocks.RESPAWN_ANCHOR)) {
                        finish();
                        return;
                    }
                    if (antiSuicide.get() && !spamming()) {
                        float taken = ExplosionDamage.damage(mc.player, Vec3.atCenterOf(anchorPos), ExplosionDamage.ANCHOR_POWER, null, anchorPos);
                        if (taken > 0 && taken + safetyMargin.floatValue() >= mc.player.getHealth() + mc.player.getAbsorptionAmount()) {
                            abort("the blast could kill you (" + Math.round(taken) + " damage)");
                            return;
                        }
                    }
                    switch (spamming() ? AnchorRules.Fire.NOW : fire()) {
                        case LEAVE -> {
                            abort("they got away from the anchor");
                            return;
                        }
                        case HOLD -> {
                            lineUp();
                            return;
                        }
                        default -> {
                        }
                    }
                    BlockState before = mc.level.getBlockState(anchorPos);
                    boolean fillsInstead = offhandCharges(before);
                    switch (detonate()) {
                        case REFUSED, AIMING -> {
                            return;
                        }
                        case CLICKED -> {
                            // with glowstone in the offhand and room for more charge, the click charges the anchor
                            // instead of setting it off (MC RespawnAnchorBlock.java:86-89: the main hand passes, then the
                            // offhand's glowstone is used on it): that isn't a failed detonate
                            if (!fillsInstead) {
                                detonateAttempts++;
                                detonateClicked();
                                HeldView.release(this); // the last click it needs, so back to where the player looks
                            }
                            detonateCharges = before.getValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES);
                            rememberBack(visualTarget()); // the blast is going out: this is where the move starts
                            stage = Stage.VERIFY; // the anchor only disappears once the explosion reaches us
                            detonateTick = ticksRunning;
                            wait = 0; // checked from the next tick on
                        }
                    }
                }
                case VERIFY -> {
                    BlockState state = mc.level.getBlockState(anchorPos);
                    if (!state.is(Blocks.RESPAWN_ANCHOR)) { // it went off
                        blastSeen(ticksRunning - detonateTick);
                        finish();
                        return;
                    }
                    // that click charged it (offhand glowstone): click again at once, the last fill included, so the click
                    // on the full anchor that sets it off doesn't wait out Detonate retry
                    if (mc.player.getOffhandItem().is(Items.GLOWSTONE)
                            && state.getValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES) > detonateCharges) {
                        stage = Stage.DETONATE; // in this same pass: no click has gone out this tick
                        break;
                    }
                    if (ticksRunning - detonateTick < verifyRoll.ticks(verifyDelay.intValue(), detonateTick)) { // checked every tick, retried only after a while
                        return;
                    }
                    if (detonateAttempts >= detonateRetries.intValue()) {
                        abort("it didn't detonate after " + detonateAttempts + " clicks");
                        return;
                    }
                    if (state.getValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES) == 0) {
                        // the server never registered the charge (lag): charge again, then detonate
                        if (chargeAttempts >= chargeRetries.intValue()) {
                            abort("it didn't detonate and couldn't be charged");
                            return;
                        }
                        if (!readyStanding()) return;
                        switch (charge()) {
                            case REFUSED -> {
                                abort("can't reach the anchor to charge it");
                                return;
                            }
                            case AIMING -> {
                                return;
                            }
                            case CLICKED -> {
                                chargeAttempts++;
                                stage = Stage.DETONATE;
                                wait = delay(chargeDelay);
                                return;
                            }
                        }
                    }
                    stage = Stage.DETONATE; // still charged and still there: the click was dropped, again
                }
                default -> {
                }
            }
        }
    }

    /** Moves a sequence whose anchor isn't down yet to another spot. */
    protected final void retarget(BlockPos spot) {
        BlockState state = mc.level.getBlockState(spot);
        trace.add("moved from " + anchorPos.toShortString() + " to " + spot.toShortString()
                + " (tick " + ticksRunning + ")");
        anchorPos = spot;
        lookHit = null;
        aim = null;
        chaseTicks = 0;
        if (state.is(Blocks.RESPAWN_ANCHOR)) {
            stage = state.getValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES) > 0 ? Stage.SHIELD : Stage.CHARGE;
        } else {
            stage = Stage.PLACE;
        }
    }

    /** Keeps the crosshair on the charged anchor, with the slot ready, so the click can go out on any tick. */
    private void lineUp() {
        if (handsOff() || mc.player.isUsingItem()) return;
        if (Crosshair.hits(Crosshair.current(), anchorPos, null)) {
            if (MouseSim.active() && !MouseSim.returning()) MouseSim.stop();
        } else {
            aimAhead(anchorPos, null);
        }
        int slot = findDetonateSlot();
        if (slot >= 0 && InputSim.selectedSlot() != slot) {
            InputSim.selectSlot(slot);
            swapTick = ticksRunning;
        }
    }

    private boolean needsShield() {
        if (shieldMode.is("Never")) return false;
        if (shieldMode.is("Always")) return true;
        float taken = ExplosionDamage.damage(mc.player, Vec3.atCenterOf(anchorPos), ExplosionDamage.ANCHOR_POWER, null, anchorPos);
        return taken > shieldThreshold.floatValue();
    }

    // =====================================================================================================
    // Actions: every one is a slot key, a mouse turn and a use-key press
    // =====================================================================================================

    private MouseSim.Profile profile() {
        return new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), easing.floatValue(), curve.floatValue(),
                overshootChance.floatValue(), overshootAmount.floatValue(), 10f);
    }

    private Crosshair.AimPoint aimMode() {
        return switch (aimPoint.get()) {
            case "Center" -> Crosshair.AimPoint.CENTER;
            case "Random" -> Crosshair.AimPoint.RANDOM;
            default -> Crosshair.AimPoint.NEAREST;
        };
    }

    /**
     * Selects {@code slot}, turns the camera so the crosshair lands on {@code face} of {@code block} (any face when
     * null) and presses use, once the crosshair has stayed on it long enough, the slot and crouch state have been seen
     * by the server, and the game's crosshair raycast agrees.
     */
    private Action useOn(int slot, BlockPos block, Direction face, boolean sneaking) {
        if (slot < 0) return Action.REFUSED;
        if (mc.player.isUsingItem()) {
            if (MouseSim.active() && !MouseSim.returning()) MouseSim.stop(); // nothing can be clicked: don't keep the mouse pinned
            if (usingItem.is("Cancel")) {
                abort("you're using an item");
                return Action.REFUSED;
            }
            return Action.AIMING; // the game ignores clicks while eating or blocking
        }
        boolean onIt = Crosshair.hits(Crosshair.current(), block, face);
        if (handsOff() && !onIt && !turnUnseen(block)) return offTarget();
        offTicks = 0;
        if (InputSim.selectedSlot() != slot) {
            InputSim.selectSlot(slot);
            swapTick = ticksRunning;
        }
        if (onIt) chaseTicks = 0;
        if (!onIt || MouseSim.overshooting()) {
            boolean sameTarget = block.equals(aimBlock) && face == aimFace;
            if (aim == null || !sameTarget || !Crosshair.hits(aim.yaw(), aim.pitch(), block, face)) {
                // the same target whose view stopped landing: the player moved. The nearest point is on the edge
                // closest to the view, so the next tick of movement takes it off the face again and the camera chases
                // the edge round; the middle of the face survives that tick
                boolean chasing = sameTarget && aim != null;
                chaseTicks = chasing ? chaseTicks + 1 : 0;
                if (chaseTicks > CHASE_LIMIT) {
                    chaseTicks = 0;
                    aim = null;
                    if (MouseSim.active() && !MouseSim.returning()) MouseSim.stop();
                    trace.add("gave up " + stage.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ')
                            + ": it kept slipping out from under the crosshair (tick " + ticksRunning + ")");
                    return Action.REFUSED;
                }
                aim = Crosshair.solve(block, face, chasing ? Crosshair.AimPoint.CENTER : aimMode(), edgeMargin.get());
                aimBlock = block;
                aimFace = face;
            }
            if (aim == null) return onIt ? Action.AIMING : Action.REFUSED;
            // the player's own movement adds to the turn, as much of it as Pull lets through (holdHand), and the click
            // waits until the crosshair has stayed on the target so the server has the view it is made from
            MouseSim.aim(aim.yaw(), aim.pitch(), profile(), false);
            return Action.AIMING;
        }
        // on target: the mouse is the player's again. The settle asks whether the views the server already has were on
        // this target too, not whether the camera held perfectly still (tracking with small movements is still aiming
        // at the same face), and not since when this block has been the target: the anchor placed a tick ago is
        // charged at once when the camera that placed it hasn't moved
        if (MouseSim.active() && !MouseSim.returning()) MouseSim.stop();
        // each wait below is rolled once (Jitter.Held) per target, swap, crouch or stand, then held while it lasts
        long aimKey = aimKey(block, face, stage.ordinal());
        // a held spam has no turn to settle: the view is the player's own, and the click goes out as theirs would.
        // After a hidden turn it isn't, so the server has to have seen it first like any other
        boolean ownView = spamming() && Trace.now() - hiddenTurnAt > 1;
        if (!ownView && !ViewHistory.settled(block, face, settleRoll.ticks(settleTicks.intValue(), aimKey))) {
            return Action.AIMING;
        }
        if (swapDelay.intValue() > 0 && (InputSim.selectedSlot() != slot
                || ticksRunning - swapTick < swapRoll.ticks(swapDelay.intValue(), swapTick))) return Action.AIMING;
        if (sneaking) {
            // the crouch has to still be there: a screen opening (which lets go of every key) or the player letting go
            // of Shift would turn this click into a standing one, which sets the charged anchor off without its shield
            if (!InputSim.sneakKeyDown()) {
                pressSneak(); // the delay starts over from the new press
                return Action.AIMING;
            }
            if (!mc.player.isShiftKeyDown()) return Action.AIMING; // pressed, not crouching yet
        }
        if (sneaking ? ticksRunning - sneakTick < sneakRoll.ticks(sneakDelay.intValue(), sneakTick)
                : ticksRunning - standTick < standRoll.ticks(standDelay.intValue(), standTick)) return Action.AIMING;
        if (!InputSim.use()) {
            abort("the use key isn't bound");
            return Action.REFUSED;
        }
        if (MouseSim.active() && !MouseSim.returning()) MouseSim.stop(); // the turn is over: the mouse is the player's until the next stage turns it
        actedThisTick = true;
        statClicks.computeIfAbsent(stage, k -> new int[2])[0]++;
        statClicks.get(stage)[1] += ticksRunning;
        trace.add("click " + stage.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ') + " on tick " + ticksRunning
                + (sneaking ? ", crouched" : ""));
        aim = null;
        chaseTicks = 0;
        return Action.CLICKED;
    }

    /**
     * A click is due and the player's crosshair isn't on its target, in a sequence that may not turn the camera. While
     * placing, the next candidate face is tried. With the anchor down, a press that isn't decided yet waits (if it turns
     * out a tap, the camera is turned after all), and a held spam waits {@link AnchorRules#OFF_LIMIT} ticks for the
     * crosshair to come back, then leaves the anchor.
     */
    private Action offTarget() {
        if (stage == Stage.PLACE) return Action.REFUSED;
        if (!spamming()) return Action.AIMING;
        if (AnchorRules.off(false, ++offTicks, turnedTicks) == AnchorRules.Off.LEAVE) {
            trace.add("left the anchor: your crosshair is off it (at " + stage.name().toLowerCase(Locale.ROOT)
                    + ", tick " + ticksRunning + ")");
            endSequence(false);
        }
        return Action.AIMING;
    }

    /**
     * Whether a held spam turns the player to {@code block}, its anchor, with the camera left where they look. Not for
     * placing (the next anchor goes where they look) and not when no view hits it. Riding and gliding steer by the
     * player's rotation, so there the view can't be held ({@link HeldView#hold}) and nothing is turned.
     */
    private boolean turnUnseen(BlockPos block) {
        if (!spamming() || !finishesAnchors() || stage == Stage.PLACE || !block.equals(anchorPos)) return false;
        boolean inView = Crosshair.solve(block, null, aimMode(), edgeMargin.get()) != null;
        if (AnchorRules.off(inView, offTicks, turnedTicks) != AnchorRules.Off.TURN) return false;
        HeldView.hold(this, profile());
        if (HeldView.owner() != this) return false;
        if (turnedTicks++ == 0) trace.add("turning to the anchor, camera kept (tick " + ticksRunning + ")");
        hiddenTurnAt = Trace.now();
        return true;
    }

    /**
     * Moves a held spam's next anchor to where the player looks now, as long as it isn't placed yet. Returns false
     * when they look at nothing an anchor could go on; the sequence is over then.
     */
    private boolean followLook() {
        Spot spot = spotUnderCrosshair();
        if (spot == null) {
            abort(NOT_LOOKING);
            return false;
        }
        anchorPos = spot.anchor();
        lookHit = spot.look();
        BlockState state = mc.level.getBlockState(anchorPos);
        if (state.is(Blocks.RESPAWN_ANCHOR)) {
            stage = state.getValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES) > 0 ? Stage.SHIELD : Stage.CHARGE;
        }
        return true;
    }

    /**
     * Starts the turn to the next click's view as soon as this tick's click is queued, instead of on the next tick. The
     * click goes out in this tick's key step with the view the camera has now (the camera only turns in the frames
     * after the tick), so turning straight away costs it nothing and the next click is a tick or two sooner. The view
     * is solved with {@code shield} counted as solid: that block goes down with this click, and a view through it
     * would have to be turned again.
     */
    private void aimAhead(BlockPos block, BlockPos shield) {
        Crosshair.Aim next = Crosshair.solve(block, null, aimMode(), edgeMargin.get(), 0, shield);
        if (next == null) return; // the next stage solves (and reports) it the usual way
        aim = next;
        aimBlock = block;
        aimFace = null;
        MouseSim.aim(next.yaw(), next.pitch(), profile(), false);
    }

    private Action placeAnchor() {
        int slot = findItemSlot(Items.RESPAWN_ANCHOR);
        if (slot == -1) return Action.REFUSED;
        BlockState at = mc.level.getBlockState(anchorPos);
        if (!canPlaceBlockAt(at)) return at.is(Blocks.RESPAWN_ANCHOR) ? Action.CLICKED : Action.REFUSED;
        if (blockedByEntity(anchorPos)) return Action.REFUSED;
        // a replaceable block (snow layer, grass) takes the anchor in its place when clicked
        if (at.canBeReplaced() && !at.isAir()) {
            Action a = useOn(slot, anchorPos, null, false);
            if (a != Action.REFUSED) return a;
        }
        if (lookHit != null && lookHit.getBlockPos().relative(lookHit.getDirection()).equals(anchorPos)
                && !isClickable(mc.level.getBlockState(lookHit.getBlockPos()))) {
            Action a = useOn(slot, lookHit.getBlockPos(), lookHit.getDirection(), false);
            if (a != Action.REFUSED) return a;
        }
        for (Direction side : supportSides(anchorPos)) {
            Action a = useOn(slot, anchorPos.relative(side), side.getOpposite(), false);
            if (a != Action.REFUSED) return a;
        }
        // none of the faces is under the crosshair: a press that turns out a tap can still turn to one
        return press() == KeyPress.Kind.UNDECIDED ? Action.AIMING : Action.REFUSED;
    }

    /**
     * The key a click's settle wait is rolled under: one roll per block, face and stage. {@code face} is null when any
     * face of the block will do (charging the anchor, the glowstone in front of it).
     */
    static long aimKey(BlockPos block, Direction face, int stage) {
        return block.asLong() * 31 + (face == null ? 6 : face.ordinal()) * 7L + stage;
    }

    private Action charge() {
        int slot = findItemSlot(Items.GLOWSTONE);
        if (slot == -1) return Action.REFUSED;
        Action a = useOn(slot, anchorPos, null, false);
        if (a == Action.CLICKED) {
            Direction face = Crosshair.current() instanceof BlockHitResult b ? b.getDirection() : Direction.UP;
            chargeFacePos = anchorPos.relative(face);
            glowstoneBeforeCharge = mc.level.getBlockState(chargeFacePos).is(Blocks.GLOWSTONE);
            chargeClicked = true;
        }
        return a;
    }

    private Action placeShield(ShieldPlan plan) {
        int slot = findShieldSlot();
        if (plan == null || slot == -1) {
            shieldAttempts++;
            shieldClickTick = -2;
            shieldCheckWaits = 0;
            shieldTarget = plan == null ? null : plan.pos();
            return Action.REFUSED;
        }
        BlockPos target = plan.replace() ? plan.pos() : plan.pos().relative(plan.supportSide());
        Direction face = plan.replace() ? null : plan.supportSide().getOpposite();
        Action a = useOn(slot, target, face, plan.needsSneak());
        if (a == Action.AIMING) return a;
        shieldAttempts++;
        shieldCheckWaits = 0;
        shieldTarget = plan.pos();
        shieldClickTick = a == Action.CLICKED ? mc.player.tickCount : -2;
        return a;
    }

    private Action detonate() {
        int slot = findDetonateSlot();
        if (slot == -1) {
            abort("no safe slot to detonate with");
            return Action.REFUSED;
        }
        Action a = useOn(slot, anchorPos, null, false);
        if (a == Action.REFUSED) abort("can't see the anchor to detonate it");
        return a;
    }

    // =====================================================================================================
    // Shield planning
    // =====================================================================================================

    /**
     * Candidate spots are the blocks the blast would cross on its way from the anchor to your body and eyes, nearest
     * the anchor first. Each must be placeable, not inside an entity, not already failed, and reachable by the
     * crosshair on a visible face, checked with the game's own raycast.
     */
    private ShieldPlan planShield() {
        Crosshair.AimPoint mode = aimMode();
        double margin = edgeMargin.get();
        // a shield can only take views away: if the anchor can't be clicked now, no spot can be a shield spot
        if (Crosshair.solve(anchorPos, null, mode, margin) == null) return null;
        ShieldPlan fallback = null;
        for (BlockPos pos : shieldCells(anchorPos)) {
            ShieldPlan plan = shieldAt(pos, mode, margin);
            if (plan == null) continue;
            if (plan.supportSide() == null && !plan.replace() || !coversOpponent(pos)) return plan;
            if (fallback == null) fallback = plan;
        }
        return fallback;
    }

    /** The cells a blast at {@code anchor} crosses on its way to our body and eyes, nearest the anchor first. */
    private List<BlockPos> shieldCells(BlockPos anchor) {
        Vec3 anchorCenter = Vec3.atCenterOf(anchor);
        Vec3 body = mc.player.getBoundingBox().getCenter();
        Vec3 eyes = mc.player.getEyePosition();
        double reach = shieldRange.get();
        Set<BlockPos> ordered = new LinkedHashSet<>();
        for (int i = 1; i <= 60; i++) {
            double t = i / 60.0;
            for (Vec3 end : new Vec3[]{eyes, body}) {
                Vec3 p = anchorCenter.add(end.subtract(anchorCenter).scale(t));
                if (p.distanceTo(anchorCenter) > reach) continue;
                BlockPos bp = BlockPos.containing(p);
                if (!bp.equals(anchor)) ordered.add(bp);
            }
        }
        List<BlockPos> candidates = new ArrayList<>(ordered);
        candidates.sort((a, b) -> Double.compare(Vec3.atCenterOf(a).distanceToSqr(anchorCenter), Vec3.atCenterOf(b).distanceToSqr(anchorCenter)));
        return candidates;
    }

    /** How a shield goes into this cell, or null when it can't. */
    private ShieldPlan shieldAt(BlockPos pos, Crosshair.AimPoint mode, double margin) {
        BlockState existing = mc.level.getBlockState(pos);
        if (!existing.canBeReplaced() && Block.isShapeFullBlock(existing.getCollisionShape(mc.level, pos))) {
            return new ShieldPlan(pos, null, false, false); // already shielded
        }
        if (failedShields.contains(pos)) return null;
        // thick snow can't be replaced
        if (existing.is(Blocks.SNOW) && existing.getValue(BlockStateProperties.LAYERS) > 1) return null;
        if (!canPlaceBlockAt(existing) || blockedByEntity(pos)) return null;
        if (existing.canBeReplaced() && !existing.isAir() && !existing.getShape(mc.level, pos).isEmpty()) {
            boolean works = Crosshair.solve(pos, null, mode, margin) != null && detonatableWith(pos);
            return works ? new ShieldPlan(pos, null, false, true) : null;
        }
        for (Direction support : supportSides(pos)) {
            if (Crosshair.solve(pos.relative(support), support.getOpposite(), mode, margin) != null
                    && detonatableWith(pos)) {
                return new ShieldPlan(pos, support, false, false);
            }
        }
        if (crouchPlace.get()) { // only the anchor is adjacent: crouch and place against the anchor itself
            for (Direction d : Direction.values()) {
                if (pos.relative(d).equals(anchorPos) && detonatableWith(pos)
                        && Crosshair.solve(anchorPos, d.getOpposite(), mode, margin) != null) {
                    return new ShieldPlan(pos, d, true, false);
                }
            }
        }
        return null;
    }

    /**
     * Where a shield for an anchor at {@code anchor} would most likely go, or null for none: the settings want none, there
     * is nothing to build it from, or nowhere for it. For rating a spot before anything is there to click on, so it only
     * asks whether the cell can take a block.
     */
    protected final BlockPos likelyShield(BlockPos anchor, java.util.function.Predicate<BlockPos> covers) {
        if (shieldMode.is("Never") || findShieldSlot() == -1) return null;
        BlockPos fallback = null;
        for (BlockPos pos : shieldCells(anchor)) {
            BlockState existing = mc.level.getBlockState(pos);
            if (!canPlaceBlockAt(existing) || blockedByEntity(pos)) continue;
            boolean beside = pos.distManhattan(anchor) == 1;
            if (!(beside && crouchPlace.get())
                    && supportSides(pos).stream().allMatch(d -> pos.relative(d).equals(anchor))) {
                continue;
            }
            if (!covers.test(pos)) return pos;
            if (fallback == null) fallback = pos;
        }
        return fallback;
    }

    /**
     * Whether the anchor can still be clicked once a block sits at {@code pos}. A shield spot that covers the last
     * view of the anchor leaves the sequence with a charged anchor it can't set off, so it isn't a shield spot at
     * all: better to detonate without a shield than to spend the click and cancel.
     */
    private boolean detonatableWith(BlockPos pos) {
        return Crosshair.solve(anchorPos, null, aimMode(), edgeMargin.get(), 0, pos) != null;
    }

    private boolean isShielded(BlockPos pos) {
        BlockState state = mc.level.getBlockState(pos);
        if (state.is(Blocks.GLOWSTONE)) return true;
        return !state.canBeReplaced() && Block.isShapeFullBlock(state.getCollisionShape(mc.level, pos));
    }

    // =====================================================================================================
    // Crouching: the sneak key, held and let go like the keyboard would
    // =====================================================================================================

    private void pressSneak() {
        if (!InputSim.sneakKeyDown()) {
            InputSim.sneak(true);
            pressedSneak = true;
        }
        sneakTick = ticksRunning;
    }

    private void standUp() {
        if (!InputSim.sneakKeyDown() && !mc.player.isShiftKeyDown()) return;
        if (!pressedSneak) forcedStand = true;
        InputSim.sneak(false);
        pressedSneak = false;
        standTick = ticksRunning;
    }

    /**
     * Stands up if crouched and says whether the stand has lasted Stand delay ticks. Asked again every tick: the
     * crouch state is sent in the tick it changes, before the next tick's click, so Stand delay 1 is one tick.
     */
    private boolean readyStanding() {
        if (InputSim.sneakKeyDown() || mc.player.isShiftKeyDown()) standUp();
        return ticksRunning - standTick >= standRoll.ticks(standDelay.intValue(), standTick);
    }

    /**
     * Whether a detonate click on this anchor (never with glowstone in the main hand) would charge it instead of
     * setting it off: glowstone in the offhand while it has room for more charge.
     */
    private boolean offhandCharges(BlockState state) {
        return state.is(Blocks.RESPAWN_ANCHOR) && AnchorUse.of(false, mc.player.getOffhandItem().is(Items.GLOWSTONE),
                state.getValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES)) == AnchorUse.CHARGE;
    }

    /**
     * What a standing use click on a respawn anchor outside the Nether does, by the game's rule (MC
     * RespawnAnchorBlock.java:81-101, 126-128): glowstone charges it while it has fewer than 4 charges, from the main
     * hand, or from the offhand when the main hand holds anything else (the main hand passes the click on to it). Any
     * other click sets a charged anchor off and does nothing to an empty one. Pure, for the tests.
     */
    enum AnchorUse {
        CHARGE, EXPLODE, NOTHING;

        static AnchorUse of(boolean mainHandGlowstone, boolean offhandGlowstone, int charges) {
            if (charges < 4 && (mainHandGlowstone || offhandGlowstone)) return CHARGE;
            return charges > 0 ? EXPLODE : NOTHING;
        }
    }

    private void releaseSneak() {
        if (!pressedSneak) return;
        InputSim.sneak(false);
        pressedSneak = false;
    }

    // =====================================================================================================
    // End
    // =====================================================================================================

    @Override
    public Trace trace() {
        return trace;
    }

    @Override
    public String traceWhat() {
        return "anchor starts, clicks, shield decisions, and how each sequence ended";
    }

    @Override
    public void debugState(Rows out) {
        out.row("State", isEnabled() ? "on" : "off");
        if (!sequenceActive()) {
            out.row("Sequence", "none running" + (restorePending ? " (look back still owed)" : ""));
        } else {
            out.row("Sequence", stage.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ') + ", tick " + ticksRunning
                    + (wait > 0 ? ", waiting " + wait + " more" : ""));
            out.row("Anchor", anchorPos.toShortString() + " · " + mc.level.getBlockState(anchorPos).getBlock().getName().getString());
            out.row("Attempts", "charge " + chargeAttempts + " · shield " + shieldAttempts + " · detonate " + detonateAttempts);
            if (anchorPos != null) out.row("Settled views", ViewHistory.ticksOn(anchorPos, null, 11) + " ticks on the anchor (Settle time "
                    + settleTicks.intValue() + " needs " + (settleTicks.intValue() + 1) + ")");
        }
        out.row("Timing", "settle " + settleTicks.intValue() + " · stand " + standDelay.intValue() + " · crouch " + sneakDelay.intValue()
                + " · random extra " + randomExtra.intValue() + " (" + randomExtraChance.intValue() + "%) · detonate retry " + verifyDelay.intValue());
        String holder = InputLock.holderName();
        out.row("Hands", holder == null ? "free" : holder);
    }

    @Override
    public void debugStats(Rows out) {
        out.row("Anchors", statStarted + " started · " + statCompleted + " went off");
        if (statCompleted > 0) {
            out.row("Ticks each", String.format(java.util.Locale.ROOT, "%.1f on average (fastest %d, slowest %d), start to blast seen",
                    (double) statTicksSum / statCompleted, statTicksMin, statTicksMax));
        }
        if (!statClicks.isEmpty()) {
            StringBuilder b = new StringBuilder();
            for (var e : statClicks.entrySet()) {
                if (b.length() > 0) b.append(" · ");
                b.append(e.getKey().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ')).append(' ').append(e.getValue()[0])
                        .append(String.format(java.util.Locale.ROOT, " (tick %.1f)", (double) e.getValue()[1] / e.getValue()[0]));
            }
            out.row("Clicks", b.toString());
        }
        if (!statAborts.isEmpty()) out.row("Cancelled", reasons(statAborts));
        if (!statRefusals.isEmpty()) out.row("Couldn't start", reasons(statRefusals) + " (ticks refused)");
    }

    private static String reasons(java.util.Map<String, Integer> counts) {
        StringBuilder b = new StringBuilder();
        for (var e : counts.entrySet()) {
            if (b.length() > 0) b.append(" · ");
            b.append(e.getKey()).append(" ×").append(e.getValue());
        }
        return b.toString();
    }

    @Override
    public void resetStats() {
        statStarted = statCompleted = statTicksSum = statTicksMax = 0;
        statTicksMin = Integer.MAX_VALUE;
        statClicks.clear();
        statAborts.clear();
        statRefusals.clear();
    }

    private void finish() {
        statCompleted++;
        statTicksSum += ticksRunning;
        statTicksMin = Math.min(statTicksMin, ticksRunning);
        statTicksMax = Math.max(statTicksMax, ticksRunning);
        trace.add("done: the anchor went off, " + ticksRunning + " ticks from the start");
        endSequence(true);
    }

    /** Ends the sequence with a reason shown to the player (when warnings are on). */
    protected final void abort(String reason) {
        if (stage == Stage.DONE) { // already ended this tick (or a repeat that couldn't start)
            trace.add("not started: " + reason);
            return;
        }
        (sequenceActive() ? statAborts : statRefusals).merge(reason, 1, Integer::sum);
        trace.add(sequenceActive()
                ? "cancelled: " + reason + " (at " + stage.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ') + ", tick " + ticksRunning + ")"
                : "not started: " + reason);
        if (warnings.get() && shouldWarn(reason)) Notifications.push(name, reason, Notifications.Kind.WARNING);
        if (sequenceActive()) endSequence(false);
        else onSequenceEnd(false);
    }

    /**
     * Whether swapping back and looking back should wait instead of happening as soon as a sequence ends; the
     * subclass then calls {@link #restoreView()} once it's done (Anchor Aura: when no new anchor follows).
     */
    protected boolean deferRestore() {
        return false;
    }

    /** Whether a swap back / look back is still owed from the last sequence. */
    protected final boolean restorePending() {
        return restorePending;
    }

    /** Swaps back to the player's slot and turns back to their view, as the settings say. */
    protected final void restoreView() {
        if (!restorePending || mc.player == null) return;
        if (InputLock.heldByOther(this)) return; // keep it owed: idleTick retries once the hands are free
        restorePending = false;
        // Switch back to pearl answers "where do I end up": the pearl once they've been knocked past **Pearl back
        // beyond**, the player's own slot while they're still in reach (or there is no pearl). Swap back alone governs
        // the rest.
        int back;
        if (pearlBack.get() && originalSlot >= 0) {
            int pearl = opponentMovedAway() ? findItemSlot(Items.ENDER_PEARL) : -1;
            back = pearl >= 0 ? pearl : originalSlot;
        } else {
            back = swapBack.get() && originalSlot >= 0 ? originalSlot : -1;
        }
        if (back >= 0) InputSim.selectSlot(back);
        backWho = null; // measured once: the next sequence starts its own
        backWhere = null;
        if (lookBack.get() && !lookBackForfeited) {
            MouseSim.Profile p = profile();
            MouseSim.returnTo(startYaw, startPitch, new MouseSim.Profile(lookBackSpeed.highFloat(), lookBackSpeed.lowFloat(),
                            p.ease(), p.curve(), 0, 0, 1e9f),
                    Jitter.ticks(lookBackDelay.intValue()) / 20.0, this);
        } else {
            MouseSim.stop();
        }
    }

    /**
     * How far (degrees, net over 150 ms) the player has to flick the mouse away from the spot for the sequence to let
     * go of it, or 0 to never let go. Off here; Safe Anchor turns it on.
     */
    protected double yieldAbove() {
        return 0;
    }

    /**
     * Whether the player has flicked away from the spot, judged by their hand and not by the camera, which Pull may
     * keep from following. Turning towards the spot doesn't count. With no turn running the crosshair is on the spot
     * (settling or just clicked), so any big move leaves it.
     */
    private boolean flickedAway() {
        double deg = yieldAbove();
        if (deg <= 0 || mc.player == null) return false;
        if (aim != null) return MouseSim.handLeaves(deg, 150, aim.yaw(), aim.pitch());
        return MouseSim.userMoved(deg, 150);
    }

    /** Whether sequences are started by the player (and may take the input over from an automatic module). */
    protected boolean startedByPlayer() {
        return false;
    }

    /** Ends the sequence without touching the slot; the camera goes back to the player, since another module is driving now. */
    private void dropSequence() {
        MouseSim.handShareOff(this);
        MouseSim.stop(); // an aim left running would keep holding the camera with nobody driving it
        HeldView.release(this);
        releaseSneak();
        forcedStand = false;
        pendingShield = null;
        aim = null;
        stage = Stage.DONE;
        onSequenceEnd(false);
    }

    protected final void endSequence(boolean completed) {
        MouseSim.handShareOff(this);
        if (InputLock.lost(this) && stage != null) {
            dropSequence();
            return;
        }
        InputLock.release(this);
        HeldView.release(this);
        releaseSneak();
        if (forcedStand && mc.player != null && InputSim.sneakHeldPhysically()) InputSim.sneak(true);
        forcedStand = false;
        boolean ran = stage != null;
        if (handsOff()) lookBackForfeited = true; // the camera was the player's all along: nothing to turn back from
        if (deferRestore() && ran) {
            restorePending = true; // the subclass restores once no new sequence follows
            MouseSim.stop();
        } else if (ran) {
            restorePending = true;
            restoreView();
        } else {
            MouseSim.stop();
        }
        pendingShield = null;
        aim = null;
        stage = Stage.DONE;
        onSequenceEnd(completed);
    }

    /**
     * Ends a running sequence at once and gives the camera, hotbar and keys back to the player, without swapping back
     * or looking back: the player has taken over (drawing a weapon, or Safe Anchor's held spam). Does nothing when
     * no sequence is running.
     */
    protected final void yieldSequence() {
        if (!sequenceActive()) return;
        MouseSim.handShareOff(this);
        // another module may already have taken the hands; its turn and crouch are not ours to stop
        Object holder = InputLock.holder();
        boolean ours = holder == this || holder == null;
        InputLock.release(this);
        HeldView.release(this);
        if (ours) {
            MouseSim.stop();
            releaseSneak();
            if (forcedStand && mc.player != null && InputSim.sneakHeldPhysically()) InputSim.sneak(true);
        }
        pressedSneak = false;
        forcedStand = false;
        pendingShield = null;
        aim = null;
        restorePending = false;
        originalSlot = -1;
        stage = Stage.DONE;
        onSequenceEnd(false);
    }

    /**
     * Drops a swap back / look back still owed from a finished sequence (the player has taken the hands), so neither
     * undoes their slot pick or pulls the camera back from their aim. Another module's turn is left alone.
     */
    protected final void cancelRestore() {
        restorePending = false;
        originalSlot = -1;
        backWho = null;
        backWhere = null;
        MouseSim.stopReturn(this); // only this sequence's look back; another module's turn is left alone
    }

    /** Remembers the opponent and where they were, so how far they've moved since can be measured. */
    private void rememberBack(LivingEntity le) {
        backWho = le;
        backWhere = le == null ? null : le.position();
    }

    /**
     * Whether the opponent has been knocked or has walked far enough from where the blast went out for the pearl to be
     * worth going back to. They have to have covered that much ground since the blast and be that far from you now:
     * running at you covers ground without getting further away. Closer than **Pearl back beyond** they're still in
     * reach, so the player's own slot is the better place to be. Measured across the ground: an anchor's own knock-up
     * is mostly straight up. With no opponent to measure (Safe Anchor is for you, not them), the pearl is used;
     * with an opponent who is gone, it isn't needed.
     */
    private boolean opponentMovedAway() {
        double beyond = pearlBackRange.get();
        if (beyond <= 0) return true; // 0: always the pearl
        LivingEntity who = backWho;
        Vec3 from = backWhere;
        if (who == null || from == null || mc.player == null) return true;
        if (!who.isAlive() || who.isRemoved() || who.level() != mc.level) return false;
        double dx = who.getX() - from.x;
        double dz = who.getZ() - from.z;
        if (Math.sqrt(dx * dx + dz * dz) <= beyond) return false;
        double px = who.getX() - mc.player.getX();
        double pz = who.getZ() - mc.player.getZ();
        return Math.sqrt(px * px + pz * pz) > beyond;
    }

    // =====================================================================================================
    // Render
    // =====================================================================================================

    @Override
    public void onRenderWorld(WorldRender ctx) {
        if (!sequenceActive() || anchorPos == null) return;
        if (visuals()) drawVisuals(ctx);
        if (!showTarget.get()) return;
        int a = anchorColor.get();
        Gizmos.cuboid(new AABB(anchorPos), GizmoStyle.strokeAndFill(a, 2f, (0x30 << 24) | (a & 0xFFFFFF))).setAlwaysOnTop();
        BlockPos shield = pendingShield != null ? pendingShield.pos() : shieldTarget;
        if (shield != null && (stage == Stage.SHIELD || stage == Stage.SNEAK_PLACE || stage == Stage.SHIELD_CHECK || stage == Stage.UNSNEAK)) {
            int s = shieldColor.get();
            Gizmos.cuboid(new AABB(shield), GizmoStyle.strokeAndFill(s, 2f, (0x30 << 24) | (s & 0xFFFFFF))).setAlwaysOnTop();
        }
    }

    /** The step the sequence is on, as the visuals show it, and its color. */
    private String stepName() {
        return switch (stage) {
            case PLACE -> "Placing";
            case CHARGE -> "Charging";
            case SHIELD, SNEAK_PLACE, UNSNEAK, SHIELD_CHECK -> "Shielding";
            case DETONATE -> "Detonating";
            case VERIFY -> "Checking";
            default -> "Done";
        };
    }

    private int stepColor() {
        return switch (stage) {
            case PLACE -> 0xFF67E8F9;
            case CHARGE -> 0xFFFBBF24;
            case SHIELD, SNEAK_PLACE, UNSNEAK, SHIELD_CHECK -> 0xFF60A5FA;
            case DETONATE, VERIFY -> 0xFFF87171;
            default -> 0xFFE5E7EB;
        };
    }

    private int charges() {
        var state = mc.level.getBlockState(anchorPos);
        return state.hasProperty(net.minecraft.world.level.block.RespawnAnchorBlock.CHARGE)
                ? state.getValue(net.minecraft.world.level.block.RespawnAnchorBlock.CHARGE) : 0;
    }

    /** The cosmetic extras: the step at the anchor, its charges, the shield to come, the blast radius, the aim and the target. */
    private void drawVisuals(WorldRender ctx) {
        int c = stepColor();
        net.minecraft.world.phys.Vec3 center = net.minecraft.world.phys.Vec3.atCenterOf(anchorPos);
        dev.erebus.client.render.Visuals.brackets(new AABB(anchorPos).inflate(0.08), c, 2.5f);
        dev.erebus.client.render.Visuals.glowBox(new AABB(anchorPos), c, 1.2f, 0x55);
        // the anchor's charges, as four lamps over it
        int charges = charges();
        for (int i = 0; i < 4; i++) {
            Gizmos.point(center.add(-0.36 + i * 0.24, 0.66, 0), i < charges ? 0xFFFFB020 : 0x66FFFFFF, 8f).setAlwaysOnTop();
        }
        // the blast (an anchor explodes with power 5), stronger as it's about to go
        boolean live = stage == Stage.DETONATE || stage == Stage.VERIFY;
        dev.erebus.client.render.Visuals.sphere(center, 5, dev.erebus.client.render.Visuals.alpha(0xFFFF5A3C,
                live ? 0x90 + Math.round(0x60 * dev.erebus.client.render.Visuals.pulse(0.5)) : 0x55), 1.2f);
        if (live) dev.erebus.client.render.Visuals.ripple(center.add(0, -0.45, 0), 5, 0xFFFF5A3C, 2f, 0.8, 0);
        // the shield block it's about to put between you and the blast
        BlockPos shield = pendingShield != null ? pendingShield.pos() : shieldTarget;
        if (shield != null && (stage == Stage.SHIELD || stage == Stage.SNEAK_PLACE || stage == Stage.SHIELD_CHECK || stage == Stage.UNSNEAK)) {
            dev.erebus.client.render.Visuals.glowBox(new AABB(shield), 0xFF60A5FA, 1.6f, 0x70);
            dev.erebus.client.render.Visuals.brackets(new AABB(shield).inflate(0.05), 0xFF93C5FD, 2f);
        }
        // where it's aiming from
        dev.erebus.client.render.Visuals.arc(ctx.tracerStart(), center, 0.3, dev.erebus.client.render.Visuals.fade(c, 0.8f), 1.5f);
        // and who it's for
        net.minecraft.world.entity.LivingEntity t = visualTarget();
        if (t != null && t.isAlive()) {
            net.minecraft.world.phys.Vec3 lerp = t.getPosition(ctx.partialTick()).subtract(t.position());
            AABB tb = t.getBoundingBox().move(lerp.x, lerp.y, lerp.z);
            dev.erebus.client.render.Visuals.brackets(tb.inflate(0.12), 0xFFFF4D6D, 2.2f);
            dev.erebus.client.render.Visuals.arc(center, tb.getCenter(), 0.9, 0xFFFF4D6D, 1.5f);
        }
    }

    @Override
    public void onRenderOverlay(dev.erebus.client.gui.Ui ui) {
        if (!visuals() || !sequenceActive() || anchorPos == null || mc.gui.hud.isHidden()) return;
        String detail = stage == Stage.CHARGE ? charges() + "/4" : visualDetail();
        dev.erebus.client.render.Visuals.label(ui, net.minecraft.world.phys.Vec3.atCenterOf(anchorPos).add(0, 1.0, 0),
                dev.erebus.client.render.font.Icon.TARGET, stepName(), detail, stepColor());
    }

    // =====================================================================================================
    // Helpers
    // =====================================================================================================

    protected final int findItemSlot(Item item) {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getItem(i).is(item)) return i;
        }
        return -1;
    }

    private int findShieldSlot() {
        switch (shieldBlock.get()) {
            case "Obsidian" -> {
                int s = findItemSlot(Items.OBSIDIAN);
                return s != -1 ? s : findItemSlot(Items.CRYING_OBSIDIAN);
            }
            case "Any solid" -> {
                int s = findItemSlot(Items.OBSIDIAN);
                if (s != -1) return s;
                for (int i = 0; i < 9; i++) {
                    ItemStack stack = mc.player.getInventory().getItem(i);
                    if (!(stack.getItem() instanceof BlockItem bi)) continue;
                    Block b = bi.getBlock();
                    if (b == Blocks.RESPAWN_ANCHOR || b instanceof FallingBlock || b instanceof EntityBlock) continue;
                    BlockState def = b.defaultBlockState();
                    if (Block.isShapeFullBlock(def.getCollisionShape(mc.level, BlockPos.ZERO))) return i;
                }
                return findItemSlot(Items.GLOWSTONE);
            }
            default -> {
                return findItemSlot(Items.GLOWSTONE);
            }
        }
    }

    protected static boolean canPlaceBlockAt(BlockState state) {
        return state.isAir() || (state.canBeReplaced() && state.getFluidState().isEmpty());
    }

    /**
     * Any entity whose hitbox overlaps this block in a way that stops a block going there, by the game's own rule
     * (MC CollisionGetter.java:31-33, EntityGetter.java:33-41): every non-spectator entity that blocks building and
     * isn't removed. That is living entities (a dying one too, until it's removed), end crystals, boats, minecarts,
     * primed TNT and falling blocks, but not a marker armor stand, items or arrows.
     */
    protected final boolean blockedByEntity(BlockPos pos) {
        AABB box = new AABB(pos);
        for (Entity e : mc.level.getEntities((Entity) null, box.inflate(1.0),
                entity -> !entity.isRemoved() && entity.blocksBuilding && !entity.isSpectator())) {
            if (e.getBoundingBox().intersects(box)) return true;
        }
        return false;
    }

    /**
     * Solid neighbours to place against, nearest the eye first. Never the anchor itself and never a block whose
     * right-click does something else.
     */
    protected final List<Direction> supportSides(BlockPos pos) {
        Vec3 eyes = mc.player.getEyePosition();
        List<Direction> out = new ArrayList<>();
        for (Direction side : Direction.values()) {
            BlockPos n = pos.relative(side);
            if (n.equals(anchorPos)) continue;
            BlockState state = mc.level.getBlockState(n);
            if (state.isAir() || state.canBeReplaced() || !state.getFluidState().isEmpty() || isClickable(state)) continue;
            out.add(side);
        }
        out.sort((a, b) -> Double.compare(eyes.distanceToSqr(Vec3.atCenterOf(pos.relative(a))), eyes.distanceToSqr(Vec3.atCenterOf(pos.relative(b)))));
        return out;
    }

    /**
     * Blocks whose right-click does something other than letting you place against them: containers, doors, levers,
     * crafting stations, beds, cake, berry bushes and glow berries (which get harvested), toggling redstone parts,
     * anchors, and the dragon egg (which teleports away, MC DragonEggBlock.java:38-40).
     */
    public static boolean isClickable(BlockState state) {
        Block b = state.getBlock();
        return b instanceof EntityBlock || b instanceof DoorBlock || b instanceof TrapDoorBlock || b instanceof FenceGateBlock
                || b instanceof ButtonBlock || b instanceof LeverBlock || b instanceof RespawnAnchorBlock
                || b instanceof SweetBerryBushBlock || b instanceof CaveVinesBlock || b instanceof CaveVinesPlantBlock
                || b instanceof CakeBlock || b instanceof CraftingTableBlock || b instanceof AnvilBlock || b instanceof GrindstoneBlock
                || b instanceof StonecutterBlock || b instanceof LoomBlock || b instanceof CartographyTableBlock || b instanceof BedBlock
                || b instanceof NoteBlock || b instanceof RepeaterBlock || b instanceof FlowerPotBlock || b instanceof ComposterBlock
                || b instanceof RedstoneWireBlock || b instanceof DragonEggBlock;
    }

    private int findDetonateSlot() {
        if (detonateWith.is("Slot")) {
            int s = detonateSlot.intValue() - 1;
            ItemStack stack = mc.player.getInventory().getItem(s);
            if (stack.isEmpty() || isSafeToClickWith(stack)) return s;
        }
        int fallback = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack.isEmpty() && !detonateWith.is("Safe item")) return i;
            if (!stack.isEmpty() && fallback == -1 && isSafeToClickWith(stack)) fallback = i;
        }
        if (fallback != -1) return fallback;
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getItem(i).isEmpty()) return i;
        }
        return -1;
    }

    private static boolean isSafeToClickWith(ItemStack stack) {
        if (stack.getItem() instanceof BlockItem) return false;
        return !stack.is(Items.ENDER_PEARL) && !stack.is(Items.EXPERIENCE_BOTTLE) && !stack.is(Items.SPLASH_POTION)
                && !stack.is(Items.LINGERING_POTION) && !stack.is(Items.END_CRYSTAL) && !stack.is(Items.FIREWORK_ROCKET)
                && !stack.is(Items.SNOWBALL) && !stack.is(Items.EGG) && !stack.is(Items.TRIDENT) && !stack.is(Items.BOW)
                && !stack.is(Items.CROSSBOW) && !stack.is(Items.SHIELD) && !stack.is(Items.WIND_CHARGE) && !stack.is(Items.GLOWSTONE)
                && stack.getUseAnimation() == ItemUseAnimation.NONE;
    }

    /**
     * A configured delay plus, when its chance passes, the random extra: spread uniformly or around half of it.
     * The chance is rolled again for every delay, so lowering it thins the extra out instead of making it smaller.
     * The client-wide sub-tick jitter ({@link Jitter#ticks(int)}) goes on top.
     */
    protected final int delay(NumberSetting base) {
        return Jitter.ticks(delayWithExtra(base)); // the client-wide sub-tick jitter on top of this module's own extra
    }

    /** A delay setting plus its Random extra, before the sub-tick jitter. */
    private int delayWithExtra(NumberSetting base) {
        int extra = randomExtra.intValue();
        if (extra <= 0) return base.intValue();
        int chance = randomExtraChance.intValue();
        if (chance <= 0 || (chance < 100 && ThreadLocalRandom.current().nextInt(100) >= chance)) return base.intValue();
        int add;
        if (randomMode.is("Gaussian")) {
            add = (int) Math.round(Math.max(0, Math.min(extra, extra / 2.0 + ThreadLocalRandom.current().nextGaussian() * extra / 4.0)));
        } else {
            add = ThreadLocalRandom.current().nextInt(extra + 1);
        }
        return base.intValue() + add;
    }

    @Override
    public String suffix() {
        return stage == null || stage == Stage.DONE ? null : stage.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
