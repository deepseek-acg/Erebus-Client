package dev.erebus.client.module.combat;

import com.mojang.blaze3d.platform.InputConstants;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.WorldRender;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ColorSetting;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.setting.TextSetting;
import dev.erebus.client.util.ExplosionDamage;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Places end crystals next to opponents and breaks them, placing obsidian first only when it's worth it. Ported
 * from Mist's CrystalAura (itself from Nyx), rebuilt on simulated input: hotbar number keys, synthetic mouse
 * movement, the use key to place and the attack key to break, each only once the game's own crosshair raycast is
 * on the right block face or crystal and the camera has been still long enough for the server to have the view.
 *
 * <p>It locks onto one spot and keeps placing and breaking crystals there, from one view. That view looks down onto
 * the top of the spot: while the base is still air it lands on the block underneath (the click that places the
 * obsidian), once the block is there it lands on the block (the click that places the crystal), and with a crystal
 * up it meets the crystal's side first (the click that breaks it). So the camera turns to a spot once, in one direct
 * movement, and every click after that goes out from the same view: a crystal every retry wait (4 ticks by default),
 * with no further turning or settling between the clicks. It only moves to another spot
 * when the current one genuinely stops working (little damage, the opponent far off from it, unsafe, out of reach)
 * or another spot is much better, instead of chasing the best spot as the opponent moves around above it.
 *
 * <p>Obsidian is placed sparingly: a base already right next to the opponent at the fight's level is used as it is,
 * without weighing a new block against it (a hit is the exception, because its block can go down before the lift, so
 * it competes with the base on the turn it saves); otherwise an existing base wins unless a new block does clearly
 * more damage; a new block must still pay off where the opponent will be by the time the crystal is down; there's a
 * per-window cap; and since the aura sticks to a spot, one block serves many crystals.
 *
 * <p>Right after a hit that lifts the opponent and brings them back down on the level it caught them at, the choice
 * is made by mouse movement instead: the crystal has to be on them before they land, so the spot needing the
 * smallest turn is taken, existing obsidian or a block it places, as long as the click can actually be made.
 * That spot is worked until its crystal has been swung at: it is not re-judged against where the knockback carries
 * them, and the same base is preferred for as long as it still rates, because the only thing a second choice can do
 * inside the airtime is turn the camera again. A base that can't be worked any more (parked after a failure, out of
 * reach, unsafe) is not held: the best other spot is taken instead, so a hit's airtime is never spent doing nothing.
 * The crystal's column is spam()'s to hold for the opponent's own body leaving, not a reason to drop the base. A
 * failure parks the base as anywhere else, which is what spaces out its retries.
 */
public final class CrystalAura extends Module {
    // activation
    private final ModeSetting activation;
    private final KeybindSetting holdKey;
    private final NumberSetting hitWindow;
    private final BoolSetting requireWeapon;
    private final BoolSetting pauseOnUse;
    private final BoolSetting yieldToMouse;
    private final NumberSetting yieldAmount;
    private final NumberSetting yieldPause;
    // targeting
    private final NumberSetting targetRange;
    private final NumberSetting placeRange;
    private final ModeSetting priority;
    private final NumberSetting predictTicks;
    private final BoolSetting ignoreNaked;
    private final TextSetting ignoreNames;
    private final BoolSetting targetMobs;
    private final BoolSetting targetCreative;
    // spot
    private final BoolSetting stickToSpot;
    private final NumberSetting keepAbove;
    private final NumberSetting switchGain;
    private final NumberSetting maxAngle;
    private final NumberSetting recheckInterval;
    // damage
    private final NumberSetting minDamage;
    private final NumberSetting maxSelfDamage;
    private final NumberSetting selfWeight;
    private final BoolSetting antiSuicide;
    private final NumberSetting safetyMargin;
    private final BoolSetting lethalOverride;
    private final NumberSetting lowHealth;
    private final NumberSetting lowHealthDamage;
    // obsidian
    private final ModeSetting obsidianMode;
    private final NumberSetting obsidianGain;
    private final NumberSetting obsidianLimit;
    private final NumberSetting obsidianWindow;
    private final BoolSetting avoidPath;
    private final NumberSetting pathClearance;
    // breaking
    private final ModeSetting breakMode;
    private final BoolSetting antiWeakness;
    private final NumberSetting breakAttempts;
    // timing
    private final NumberSetting placeDelay;
    private final NumberSetting breakDelay;
    private final NumberSetting obsidianDelay;
    private final NumberSetting swapDelay;
    private final NumberSetting settleTicks;
    private final NumberSetting retryTicks;
    private final NumberSetting randomExtra;
    private final ModeSetting randomMode;
    private final NumberSetting searchInterval;
    // camera
    private final NumberSetting maxTurn;
    private final RangeSetting turnSpeed;
    private final NumberSetting easing;
    private final NumberSetting curve;
    private final NumberSetting overshootChance;
    private final NumberSetting overshootAmount;
    private final ModeSetting aimPoint;
    private final NumberSetting edgeMargin;
    private final NumberSetting pull;
    private final BoolSetting lookBack;
    private final NumberSetting lookBackAfter;
    private final NumberSetting lookBackSpeed;
    // items
    private final BoolSetting preferOffhand;
    private final BoolSetting swapBack;
    private final NumberSetting swapBackAfter;
    // render
    private final BoolSetting showTarget;
    private final ColorSetting baseColor;
    private final ColorSetting obsidianColor;

    private enum Stage { IDLE, OBSIDIAN, SPAM }

    private enum Action { CLICKED, AIMING, REFUSED }

    /** A base worth putting crystals on, rated at the damage it deals and takes. */
    private record Spot(BlockPos base, boolean needsObsidian, float dealt, float taken, double score) {
    }

    // ---- the locked spot ----
    private Stage stage = Stage.IDLE;
    private LivingEntity target;
    private float visualDealt, visualTaken;
    private String visualLabel;
    private BlockPos base;
    private int ticks;
    private int stageTicks;
    private int wait;
    private boolean obsidianClicked;
    private int obsidianClickTick;
    private int obsidianFailures;
    private int obsidianSide;
    private int nextRecheck;
    private int pausedTicks;
    private int blockedTicks;
    // place/break loop
    private int placeTick = -100;
    private int placeAnsweredTick = -100;
    private int placesUnanswered;
    private int crystalSeenTick = -1;
    private int crystalGoneTick = -100;
    private int crystalId = -1;
    private int hitsOnCrystal;
    private int attackTick = -100;
    /** The last tick a click went out on the locked spot, so one that can't be clicked can't hold it forever. */
    private int lastClickTick = -100;

    // ---- idle ----
    private int idleTicks;
    private int searchWait;
    private int yieldTicks;
    private int cooldown;

    // ---- memory ----
    private final Map<BlockPos, Integer> parked = new HashMap<>();
    private final Deque<Integer> obsidianTicks = new ArrayDeque<>();
    private final Set<BlockPos> ownCrystals = new LinkedHashSet<>();
    private BlockPos lastBase;
    private LivingEntity lastHit;
    private int lastHitTick = -10_000;
    /** The floor the last hit was landed from; NaN when they were already off it, or nothing was under them. */
    private double lastHitFloor = Double.NaN;
    private boolean hitObsidianPlaced;
    /** Whether the hit's crystal has been swung at: only until then is the player's aim following the knock-up rather than flicking away. */
    private boolean hitBroken;
    /**
     * The base the current hit's spot was locked on. While that hit is in the air and this base still rates, it is
     * preferred over every other: a second choice is a second turn, and the airtime the first one is working in can't
     * pay for it. If it can't be worked any more, the best other spot is taken instead.
     */
    private BlockPos hitBase;
    /** A hit landed on someone other than the spot's opponent, so the next check switches to their spot whatever the
     * gain. A repeat hit on the same opponent is the same knock-up and leaves the spot alone. */
    private boolean hitReplan;
    private LivingEntity pendingTarget;
    private static boolean hooked;
    private static final Direction[] DIRECTIONS = Direction.values();
    /** The upward speed a weapon hit gives a target that's standing on the ground, before gravity. */
    private static final double KNOCKBACK_RISE = 0.4;
    /** The way a hit carries them sideways, before the client has seen the knockback: a sprinting hit's, so a step in
     * their path isn't missed by under-guessing how far they travel. */
    private static final double KNOCKBACK_CARRY = 0.6;
    /** How far (blocks, horizontally) a crystal has to be from the opponent to be worth placing: farther is a wasted crystal. */
    private static final double NEXT_TO = 3.0;
    /**
     * How far above a spot's top face its view aims, in blocks. The ray still lands on the block, but a crystal
     * standing there takes it first: the click that places the crystal and the click that breaks it are the same view,
     * so the camera doesn't turn (and settle again) between them. That turn is most of a knock-up's airtime.
     */
    private static final double SPOT_LIFT = 0.08;
    /**
     * What a block that still has to be placed costs on top of the turn, in degrees: one more aim and settle for the
     * obsidian click, and two server answers (the block, then the crystal) before the break. Weighed as turn so one
     * comparison covers both. It's high because, outside a hit, a new block is not faster than a base already there:
     * even a 60° turn costs less than the click and the round trips.
     */
    private static final double OBSIDIAN_TURN = 60;
    /**
     * What a new block costs during a hit, in degrees of turn. The block goes down before the lift and the crystal
     * can't follow it into the column any sooner than an existing base's, so what it really costs is the click and the
     * block's own server answer - both of which usually land while the aura would still be waiting for the opponent to
     * clear the column. It isn't free, though: on a spot whose column is already clear the base clicks a tick or two
     * sooner, so the block still has to save more than a third of a second of turn to win.
     */
    private static final double HIT_OBSIDIAN_TURN = 35;
    /**
     * How long a hit's spot is held for the opponent's own body to leave its column before another spot is tried. It
     * has to be long enough for a knock-up to carry them out (two to three ticks from the block beside them) and short
     * enough that a body which never clears can't spend the window: the per-spot budget usually fires first.
     */
    private static final int LIFT_WAIT = 5;
    private static final double GRAVITY = 0.08;

    // ---- input ----
    private int originalSlot = -1;
    private int ourSlot = -1;
    private boolean lookPending;
    private float startYaw;
    private float startPitch;
    private float lastYaw = Float.NaN;
    private float lastPitch = Float.NaN;
    private int stillTicks;
    private int swapTick = -100;
    private Crosshair.Aim aim;
    private Object aimKey;
    /** The view the locked spot is worked from; see {@link #spotView()}. */
    private Crosshair.Aim spotAim;
    private BlockPos spotAimBase;

    public CrystalAura() {
        super("Crystal Aura", "Places and breaks end crystals on nearby opponents, sticking to one spot and placing obsidian only when it's "
                + "worth it. Simulated mouse and key input only.", Category.COMBAT);
        group("Activation");
        activation = add(new ModeSetting("Activation", "After a hit: only for a moment after you hit someone with a weapon. Always: whenever "
                + "there's a good spot. Hold key: only while a key is held.", "After a hit", "Always", "After a hit", "Hold key"));
        holdKey = add(new KeybindSetting("Hold key", "Key to hold for it to run.", KeybindSetting.NONE).visibleWhen(() -> activation.is("Hold key")));
        hitWindow = add(new NumberSetting("Hit window", "How long (ticks) after a weapon hit counts as a knock-up: crystals at that player go "
                + "first, and obsidian may be placed for them.", 15, 3, 60, 1));
        requireWeapon = add(new BoolSetting("Require weapon", "Only run while you hold a sword, axe, spear, trident, mace, pickaxe, an end crystal, a totem or nothing, "
                + "so it never fires while you build or eat.", true));
        pauseOnUse = add(new BoolSetting("Pause on use key", "Pause while you hold the use key yourself (placing, eating, blocking).", true));
        yieldToMouse = add(new BoolSetting("Yield to mouse", "If you flick the mouse, let go of the spot and give the camera back for a moment.", true));
        yieldAmount = add(new NumberSetting("Yield above", "How far (degrees) you have to flick the mouse away from where it's aiming, within a "
                + "moment, for it to yield. Following the opponent, or flicking towards the spot, doesn't count.", 15, 3, 90, 1)
                .visibleWhen(yieldToMouse::get));
        yieldPause = add(new NumberSetting("Yield pause", "Ticks to stay out of the way after yielding.", 6, 0, 40, 1).visibleWhen(yieldToMouse::get));

        group("Targeting");
        targetRange = add(new NumberSetting("Target range", "How far away (blocks) an opponent can be.", 8, 2, 12, 0.5));
        placeRange = add(new NumberSetting("Place range", "How far from your eyes (blocks) a crystal can be placed. Vanilla reach is 4.5.", 4.5, 2, 5, 0.25));
        priority = add(new ModeSetting("Priority", "Which opponent to go for when there are several (someone you just hit always comes first).",
                "Closest", "Closest", "Lowest health", "Most damage"));
        predictTicks = add(new NumberSetting("Predict", "Ticks ahead to extrapolate a moving opponent when choosing a spot. At least one: a click "
                + "takes that long to reach the server.", 2, 1, 6, 1));
        ignoreNaked = add(new BoolSetting("Ignore naked", "Skip players wearing no armor.", false));
        ignoreNames = add(new TextSetting("Ignore names", "Players never to target, separated by commas.", "", 256));
        targetMobs = add(new BoolSetting("Target mobs", "Also go for hostile mobs. Handy for trying settings out on a dummy.", false));
        targetCreative = add(new BoolSetting("Target creative", "Also go for players in creative mode. Explosions can't hurt them, so they're "
                + "rated as if they could be: crystals are still placed and detonated at them.", false));

        group("Spot");
        stickToSpot = add(new BoolSetting("Stick to spot", "Keep placing and breaking at one spot, so the camera doesn't have to move between "
                + "crystals. Off: go for the best spot every crystal.", true));
        keepAbove = add(new NumberSetting("Keep above", "Move on when the spot would do less than this damage (half hearts).", 4, 0, 20, 0.5)
                .visibleWhen(stickToSpot::get));
        switchGain = add(new NumberSetting("Switch if better by", "Move to another spot only if it does at least this much more damage.", 5, 0, 20, 0.5)
                .visibleWhen(stickToSpot::get));
        maxAngle = add(new NumberSetting("Max angle", "Move on when the spot is more than this many degrees away from the opponent, as seen from you.",
                45, 5, 120, 5).visibleWhen(stickToSpot::get));
        recheckInterval = add(new NumberSetting("Recheck every", "Ticks between looking for a much better spot while it's on one.", 10, 1, 40, 1)
                .visibleWhen(stickToSpot::get));

        group("Damage");
        minDamage = add(new NumberSetting("Min damage", "Least damage (half hearts) a new spot must do to the opponent.", 6, 0, 36, 0.5));
        maxSelfDamage = add(new NumberSetting("Max self damage", "Most damage (half hearts) a spot may do to you when it's taken. A crystal "
                + "already down is broken anyway, so one is never left standing beside you.", 8, 0, 36, 0.5));
        selfWeight = add(new NumberSetting("Self damage weight", "How much your own damage counts against a spot when comparing them.", 0.5, 0, 2, 0.05));
        antiSuicide = add(new BoolSetting("Anti suicide", "Never place or break a crystal that could kill you.", true));
        safetyMargin = add(new NumberSetting("Safety margin", "Health (half hearts) to keep above the estimated damage.", 2, 0, 10, 0.5).visibleWhen(antiSuicide::get));
        lethalOverride = add(new BoolSetting("Lethal override", "Take a spot that would kill the opponent even if it's under Min damage.", true));
        lowHealth = add(new NumberSetting("Low health below", "When the opponent has less than this health (half hearts), Min damage drops to the "
                + "value below. 0 turns this off.", 0, 0, 36, 1));
        lowHealthDamage = add(new NumberSetting("Low health min damage", "Min damage used against a low-health opponent.", 2, 0, 20, 0.5)
                .visibleWhen(() -> lowHealth.get() > 0));

        group("Obsidian");
        obsidianMode = add(new ModeSetting("Place obsidian", "Never: only use obsidian and bedrock that's already there. After a hit: only for "
                + "someone you just knocked up. When needed: whenever no existing base is good enough.", "After a hit", "Never", "After a hit", "When needed"));
        obsidianGain = add(new NumberSetting("Min gain", "A new obsidian block is only placed if its crystal would do at least this much more damage "
                + "(half hearts) than the best existing base.", 2, 0, 20, 0.5).visibleWhen(() -> !obsidianMode.is("Never")));
        obsidianLimit = add(new NumberSetting("Obsidian limit", "Most obsidian blocks to place within the window below, when it places one on "
                + "its own. A hit you just landed always gets one block, which never waits and isn't counted.", 3, 1, 10, 1)
                .visibleWhen(() -> !obsidianMode.is("Never")));
        obsidianWindow = add(new NumberSetting("Limit window", "Seconds the obsidian limit counts over.", 10, 1, 60, 1)
                .visibleWhen(() -> !obsidianMode.is("Never")));
        avoidPath = add(new BoolSetting("Avoid path", "Don't place obsidian where the opponent is about to move or land.", true)
                .visibleWhen(() -> !obsidianMode.is("Never")));
        pathClearance = add(new NumberSetting("Path clearance", "How wide (blocks) a path to keep clear.", 1, 0.5, 3, 0.25)
                .visibleWhen(() -> !obsidianMode.is("Never") && avoidPath.get()));

        group("Breaking");
        breakMode = add(new ModeSetting("Break", "Own: only crystals it placed. Any: also crystals already standing near the opponent, "
                + "if breaking them is worth it and safe.", "Any", "Own", "Any"));
        antiWeakness = add(new BoolSetting("Anti weakness", "With Weakness, switch to a sword or axe to break (a fist can't).", true));
        breakAttempts = add(new NumberSetting("Break attempts", "How many hits on one crystal before giving up on the spot.", 3, 1, 6, 1));

        group("Timing");
        placeDelay = add(new NumberSetting("Place delay", "Ticks after a crystal is gone before placing the next one.", 0, 0, 10, 1));
        breakDelay = add(new NumberSetting("Break delay", "Ticks after a crystal appears before breaking it.", 0, 0, 10, 1));
        obsidianDelay = add(new NumberSetting("Obsidian delay", "Ticks after placing obsidian before the first crystal on it.", 0, 0, 10, 1)
                .visibleWhen(() -> !obsidianMode.is("Never")));
        swapDelay = add(new NumberSetting("Swap delay", "Ticks between switching hotbar slot and clicking. 0 clicks in the same tick as the switch.", 0, 0, 5, 1));
        settleTicks = add(new NumberSetting("Settle time", "Ticks the camera must be still before a click after it turns, so the server already "
                + "has the view. 1 is the minimum that guarantees it.", 1, 1, 5, 1));
        retryTicks = add(new NumberSetting("Retry after", "Ticks to wait for the server to answer a place or break before clicking again. "
                + "Raise it on a laggy connection.", 4, 2, 20, 1));
        randomExtra = add(new NumberSetting("Random extra", "Up to this many extra ticks on each delay.", 0, 0, 5, 1));
        randomMode = add(new ModeSetting("Random spread", "Uniform: any amount up to the maximum equally. Gaussian: usually about half.",
                "Uniform", "Uniform", "Gaussian").visibleWhen(() -> randomExtra.intValue() > 0));
        searchInterval = add(new NumberSetting("Search interval", "Ticks between looking for a spot while idle. Higher is lighter on your frame rate.", 1, 1, 10, 1));

        group("Camera");
        maxTurn = add(new NumberSetting("Max turn", "Skip new spots that need the camera to turn more than this (degrees) from where you look.", 75, 15, 180, 5));
        turnSpeed = add(new RangeSetting("Turn speed", "How fast the camera turns, in degrees per second: it starts at the high end and "
                + "eases down to the low end as it lines up, so the last degrees don't crawl.", 200, 1800, 5, 3000, 5)
                .unit("°/s").logScale().legacy("min_speed", "max_speed"));
        easing = add(new NumberSetting("Easing", "How quickly a turn closes in. Higher snaps, lower glides.", 30, 2, 50, 1));
        curve = add(new NumberSetting("Curve", "How much the path bows sideways instead of a straight line.", 0.05, 0, 0.6, 0.05));
        overshootChance = add(new NumberSetting("Overshoot chance", "Chance a larger turn goes a little past the target and comes back.", 0, 0, 1, 0.05));
        overshootAmount = add(new NumberSetting("Overshoot amount", "How far past the target an overshoot goes, in degrees.", 1.5, 0.5, 8, 0.5)
                .visibleWhen(() -> overshootChance.get() > 0));
        aimPoint = add(new ModeSetting("Aim point", "Where on the block or crystal to aim. Nearest: the smallest turn. Center: the middle. "
                + "Random: anywhere that works.", "Nearest", "Nearest", "Center", "Random"));
        edgeMargin = add(new NumberSetting("Edge margin", "How far from a face's edges the aim point stays, as a fraction of the face.", 0.15, 0.05, 0.45, 0.01));
        pull = add(new NumberSetting("Pull", "How strongly the camera is pulled to the spot. Low is a weak pull you can steer "
                + "through; 100 is a full-speed turn, essentially direct control. The settle before a click is held still "
                + "so the click lands.", 100, 5, 100, 1).unit("%"));
        lookBack = add(new BoolSetting("Look back", "Turn back to where you were looking once the fight pauses. Moving the mouse cancels it.", false));
        lookBackAfter = add(new NumberSetting("Look back after", "Ticks with no crystal before turning back.", 10, 0, 60, 1).visibleWhen(lookBack::get));
        lookBackSpeed = add(new NumberSetting("Look back speed", "Fastest the turn back goes, in degrees per second.", 600, 120, 2400, 30).visibleWhen(lookBack::get));

        group("Items");
        preferOffhand = add(new BoolSetting("Prefer offhand", "With crystals in your offhand, place them without switching away from your weapon.", true));
        swapBack = add(new BoolSetting("Swap back", "Go back to the hotbar slot you had once the fight pauses.", true));
        swapBackAfter = add(new NumberSetting("Swap back after", "Ticks with no crystal before swapping back, so it doesn't flick slots between "
                + "crystals.", 10, 0, 40, 1).visibleWhen(swapBack::get));

        group("Render");
        showTarget = add(new BoolSetting("Show target", "Outline the spot it's working on.", true));
        baseColor = add(new ColorSetting("Crystal color", 0xFFB46BFF).visibleWhen(showTarget::get));
        obsidianColor = add(new ColorSetting("Obsidian color", 0xFF6B8CFF).visibleWhen(showTarget::get));
        addVisuals("Shows the crystal spot it's locked on (with the crystal's reach and blast radius), the obsidian it's placing, the "
                + "opponent it's for and the damage the spot should do.");
        addTagSize();

        if (!hooked) {
            hooked = true;
            AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
                if (level.isClientSide() && player == mc.player) onAttack(entity);
                return InteractionResult.PASS;
            });
        }
    }

    // =====================================================================================================
    // Lifecycle
    // =====================================================================================================

    @Override
    protected void onEnable() {
        Targets.singleplayerHint(this, targetMobs.get());
        reset();
    }

    /** Why the last locked spot was dropped, and when, for the status line. */
    private String dropWhy;
    private int dropTick;
    /** The level the fight state belongs to: a dimension change or rejoin starts over. */
    private Object seenLevel;

    /** Forget the fight: on enable, and when the world changes under it. */
    private void reset() {
        stage = Stage.IDLE;
        info = null;
        dropWhy = null;
        ownCrystals.clear();
        target = null;
        base = null;
        cooldown = 0;
        yieldTicks = 0;
        idleTicks = 0;
        originalSlot = -1;
        lookPending = false;
        lastYaw = Float.NaN;
        stillTicks = 0;
        lastBase = null;
        parked.clear();
        lastHit = null;
        hitObsidianPlaced = false;
        hitReplan = false;
        hitBase = null;
    }

    @Override
    protected void onDisable() {
        // the mouse goes back to the player even if another module took the hands over before this tick
        if (MouseSim.active() && !MouseSim.returning() && (stage != Stage.IDLE || !InputLock.heldByOther(this))) MouseSim.stop();
        if (mc.player != null && !InputLock.heldByOther(this)) {
            if (swapBack.get() && originalSlot >= 0 && InputSim.selectedSlot() == ourSlot) InputSim.selectSlot(originalSlot);
        }
        InputLock.release(this);
        stage = Stage.IDLE;
        target = null;
        base = null;
        originalSlot = -1;
        info = null;
    }

    private void onAttack(Entity entity) {
        if (!isEnabled() || !(entity instanceof LivingEntity le) || entity instanceof EndCrystal) return;
        // a hit made with the aura's own hotbar swap in hand is still the player's hit: its obsidian isn't a weapon, so
        // Require weapon would have thrown the hit away. Everything else the setting names (building, eating) is left
        // to it.
        if (requireWeapon.get() && !holdingWeapon(handItem()) && !ownSwapHeld()) return;
        // another hit on the same lift is the same knock-up: the spot it is working stays where it is
        // (still in the air from the last one: a sword combo lands each hit after they're back down, and treating those
        // as one lift kept the first base and its free obsidian block for the whole fight)
        boolean sameLift = le == lastHit && knockup(lastHit) && !le.onGround();
        lastHit = le;
        lastHitTick = ticks;
        if (!sameLift) hitObsidianPlaced = false;
        hitBroken = false;
        // only a hit on someone else makes the spot change: another hit on the opponent already being worked is the
        // same knock-up (the window just refreshes), and re-planning it turned the camera to a second spot inside the
        // airtime the first one needed
        hitReplan = le != target;
        if (!sameLift) hitBase = null; // a new lift chooses its own spot
        // a hit on the opponent the spot is already being worked for is worked from that spot: the camera is on it and
        // the plan that chose it was made for this fight. Remember it, so a failure can't turn the camera mid-air even
        // when the previous lift's window had already run out.
        // A new lift keeps it only while the base is still beside them: one they've walked away from does little.
        if (le == target && base != null && (sameLift || nextTo(le, Vec3.ZERO, base))) hitBase = base;
        double floor = floorAt(le.getX(), le.getZ(), le.getY());
        lastHitFloor = Double.isNaN(floor) || le.getY() - floor > 0.5 ? Double.NaN : floor; // already off it: not this rule
        nextRecheck = ticks; // the hit is the point of this module: look again now, not at the next recheck
        // nothing that was waiting for a calmer moment waits now: the whole chance is the knock-up's airtime
        searchWait = 0;
        cooldown = 0;
        yieldTicks = 0;
        blockedTicks = 0; // a column held for someone else's body starts its wait over for this hit's spot
    }

    /**
     * Whether the opponent we last hit is being knocked up. The hit is the prediction: the server applies the lift a
     * tick or two later and the client only sees it after that, so the whole hit window counts - the aura has to
     * start on the hit, not once the opponent is already in the air.
     */
    private boolean knockup(LivingEntity t) {
        return t != null && t == lastHit && t.isAlive() && !t.isDeadOrDying() && ticks - lastHitTick <= hitWindow.intValue();
    }

    /**
     * Whether the last hit is still the reason the module is running: from the hit until its crystal has gone off.
     * While it is, the player's aim is following the knock-up rather than flicking away from the spot.
     */
    private boolean hitLive() {
        return knockup(lastHit) && !hitBroken;
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            stage = Stage.IDLE;
            InputLock.release(this);
            MouseSim.stop(); // a turn left running would keep holding the camera on the next world
            return;
        }
        if (mc.level != seenLevel) { // another dimension or server: nothing from the old one applies (or is looked back to)
            if (seenLevel != null) {
                if (stage != Stage.IDLE && !InputLock.heldByOther(this)) MouseSim.stop();
                InputLock.release(this);
                reset();
            }
            seenLevel = mc.level;
        }
        ticks++;
        trackStillness();
        if (ourSlot >= 0 && InputSim.selectedSlot() != ourSlot) ourSlot = -1; // the player has the hand back
        if (stage != Stage.IDLE && InputLock.lost(this)) { // the player triggered something that took the hands over
            dropLock();
            return;
        }
        if (stage == Stage.IDLE) {
            idle();
            // a spot found this tick is worked in this same tick: on a hit the turn is the whole race, and a tick spent
            // waiting for the next one is a tick of the knock-up gone
            if (stage == Stage.IDLE) return;
        }
        // not while a hit is live: the module is only running because of that hit, and following the opponent up is the
        // player's aim, not a flick away from the spot (idle() makes the same exemption for starting on the hit)
        // once the hit's crystal has gone off the player's own aim is theirs again, so a flick away stops the module
        if (yieldToMouse.get() && !MouseSim.returning() && !hitLive() && flickedAway()) {
            yieldTicks = yieldPause.intValue();
            if (MouseSim.active()) MouseSim.stop();
            unlock(0);
            return;
        }
        if (mc.player.isDeadOrDying() || mc.screen != null || pauseReason() != null) { // eating, holding use...: hold the spot for a bit
            if (++pausedTicks == 1 && MouseSim.active() && !MouseSim.returning()) MouseSim.stop(); // don't pin the mouse while nothing can be clicked
            if (pausedTicks > 40) unlock(0);
            return;
        }
        if (pausedTicks > 0) lastClickTick = ticks; // eating, using an item...: not the spot's fault, so don't count it
        pausedTicks = 0;
        stageTicks++;
        // no click has gone out for a long while: the spot can't be worked (nothing to aim at, something blocking
        // every view of it), so drop it instead of turning at it forever. Long retries on a laggy server get longer;
        // on a hit the budget is the hit window, because a spot that can't click its first crystal is the wrong spot.
        // how long the turn to the spot can take at this turn speed and Pull, in ticks, so a slow camera isn't cut off mid-turn
        int turn = (int) Math.ceil(maxTurn.get() / Math.max(1.0, turnSpeed.highFloat() * pull.get() / 2000.0));
        int budget = Math.max(60, retryTicks.intValue() * 4 + turn);
        if (knockup(target)) {
            // one click, the server's answer, then the next click, plus the delays the spot may legitimately sit out:
            // on a hit a spot that can't click inside the window is the wrong spot
            int gap = retryTicks.intValue() + settleTicks.intValue() + 3 + turn + Math.max(obsidianDelay.intValue(),
                    Math.max(placeDelay.intValue(), breakDelay.intValue())) + swapDelay.intValue() + randomExtra.intValue();
            budget = Math.min(budget, gap);
        }
        if (ticks - lastClickTick > budget) {
            unlock(knockup(target) ? 5 : 60);
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        if (stage == Stage.OBSIDIAN) obsidianStage();
        else spam();
    }

    /**
     * Whether the player has flicked away from where the aura is working, rather than following the opponent towards
     * it. Between clicks there is no turn running (the mouse goes back to the player as each click goes out), so the
     * spot's own view is what "away" is measured from; with a turn running, the turn's target is.
     */
    private boolean flickedAway() {
        double amount = yieldAmount.get(); // the caller skips this entirely while a hit is live: the hit is the point
        if (MouseSim.active()) return MouseSim.userMovedAway(amount, 150);
        Crosshair.Aim view = spotView();
        return view != null && MouseSim.userMovedAway(amount, 150, view.yaw(), view.pitch());
    }

    private void trackStillness() {
        float yaw = mc.player.getYRot(), pitch = mc.player.getXRot();
        if (yaw == lastYaw && pitch == lastPitch) stillTicks++;
        else stillTicks = 0;
        lastYaw = yaw;
        lastPitch = pitch;
    }

    // =====================================================================================================
    // Idle: restore the slot and view once the fight pauses, then look for a spot
    // =====================================================================================================

    private void idle() {
        idleTicks++;
        if (!InputLock.heldByOther(this)) {
            if (originalSlot >= 0 && idleTicks >= swapBackAfter.intValue()) {
                if (swapBack.get() && InputSim.selectedSlot() == ourSlot) InputSim.selectSlot(originalSlot);
                originalSlot = -1;
            }
            if (lookPending && idleTicks >= lookBackAfter.intValue()) {
                lookPending = false;
                if (lookBack.get()) {
                    MouseSim.Profile p = profile();
                    MouseSim.returnTo(startYaw, startPitch, new MouseSim.Profile(lookBackSpeed.floatValue(), p.minSpeed(), p.ease(), p.curve(), 0, 0, 1e9f));
                }
            }
        }
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        if (yieldTicks > 0) {
            yieldTicks--;
            return;
        }
        if (mc.screen != null || mc.player.isDeadOrDying()) return;
        if (InputLock.heldByOther(this)) {
            info = "waiting: " + InputLock.holderName() + " has the controls";
            return;
        }
        String why = pauseReason();
        if (why != null) {
            info = why;
            return;
        }
        if (--searchWait > 0) return;
        searchWait = searchInterval.intValue();
        if (!haveCrystals()) {
            info = "no crystals";
            target = null;
            return;
        }
        info = null;
        Spot spot = plan();
        if (spot == null) {
            // a spot just dropped says why for a moment, so "it stopped" has a reason next to it
            info = dropWhy != null && ticks - dropTick < 20 ? "left the spot: " + dropWhy : idleReason;
            return;
        }
        // The player aiming is not a reason to stay idle when the spot is where they are already looking: only a
        // flick away from it gives the camera back, the same rule the locked spot is held to every tick. Measuring
        // any movement here meant the module never started while its owner tracked the opponent, which is most of a
        // fight. The measure is the spot's own point - where the crystal goes, or stands - for every kind of spot,
        // so a standing crystal is not judged against the top face of the block under it.
        if (!activation.is("Hold key") && yieldToMouse.get() && !knockup(lastHit) && !MouseSim.returning()
                && MouseSim.userMoved(2, 200)) {
            EndCrystal standing = findCrystalOn(spot.base());
            Vec3 point = standing != null ? standing.getBoundingBox().getCenter() : crystalCenter(spot.base());
            Crosshair.Aim view = Crosshair.viewTo(point);
            if (MouseSim.userMovedAway(yieldAmount.get(), 150, view.yaw(), view.pitch())) {
                info = "yielding to your mouse";
                return;
            }
        }
        if (!InputLock.tryClaim(this)) return;
        if (originalSlot < 0) originalSlot = InputSim.selectedSlot();
        if (!lookPending && !MouseSim.returning()) {
            startYaw = mc.player.getYRot();
            startPitch = mc.player.getXRot();
        }
        lookPending = true;
        lockOn(spot);
    }

    /** Why it shouldn't act right now, or null. */
    private String pauseReason() {
        if (mc.player.isUsingItem()) return "using an item";
        if (pauseOnUse.get() && mc.options.keyUse.isDown()) return "use key held";
        if (requireWeapon.get() && !holdingWeapon(handItem()) && !ownSwapHeld()) return "no weapon in hand";
        switch (activation.get()) {
            case "Hold key" -> {
                int key = holdKey.get();
                if (key < 0 || !InputConstants.isKeyDown(mc.getWindow(), key)) return "waiting for key";
            }
            case "After a hit" -> {
                if (stage == Stage.IDLE && !knockup(lastHit)) return "waiting for a hit";
            }
            default -> {
            }
        }
        return null;
    }

    /** The item the player would hit with: their own slot while a spot has it put away, the hand otherwise. */
    private ItemStack handItem() {
        return originalSlot >= 0 ? mc.player.getInventory().getItem(originalSlot) : mc.player.getMainHandItem();
    }

    /**
     * Whether the hand is the aura's own hotbar swap, not the player's pick. {@code ourSlot} is forgotten the moment
     * the player selects another slot, so coming back to it later is their pick again and the weapon setting applies.
     */
    private boolean ownSwapHeld() {
        return ourSlot >= 0 && InputSim.selectedSlot() == ourSlot;
    }

    private static boolean holdingWeapon(ItemStack s) {
        return s.isEmpty() || s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES) || s.is(ItemTags.PICKAXES) || s.is(Items.MACE)
                || s.is(ItemTags.SPEARS) || s.is(Items.TRIDENT) || s.is(Items.END_CRYSTAL) || s.is(Items.TOTEM_OF_UNDYING);
    }

    // =====================================================================================================
    // The locked spot
    // =====================================================================================================

    private void lockOn(Spot spot) {
        visualDealt = spot.dealt();
        visualTaken = spot.taken();
        target = pendingTarget;
        base = spot.base();
        lastBase = base;
        if (knockup(target)) hitBase = base; // the base this hit's spot is on: no other is turned to while they're up
        stageTicks = 0;
        pausedTicks = 0;
        blockedTicks = 0;
        placesUnanswered = 0;
        hitsOnCrystal = 0;
        crystalId = -1;
        crystalSeenTick = -1;
        crystalGoneTick = ticks - 100;
        placeTick = -100;
        attackTick = -100;
        lastClickTick = ticks;
        nextRecheck = ticks + recheckInterval.intValue();
        aim = null;
        spotAim = null;
        spotAimBase = null;
        obsidianFailures = 0;
        obsidianSide = 0;
        hitReplan = false;
        visualLabel = String.format(java.util.Locale.ROOT, "%.1f to them \u00b7 %.1f to you", visualDealt, visualTaken);
        if (spot.needsObsidian()) {
            stage = Stage.OBSIDIAN;
            obsidianClicked = false;
            wait = 0;
        } else {
            stage = Stage.SPAM;
            wait = 0;
        }
    }

    /** Lets go of the spot. {@code parkTicks} > 0 also keeps it out of the search for that long. */
    private void unlock(int parkTicks) {
        if (base != null && parkTicks > 0) parked.put(base, ticks + parkTicks);
        if (MouseSim.active() && !MouseSim.returning()) MouseSim.stop();
        InputLock.release(this);
        stage = Stage.IDLE;
        base = null;
        aim = null;
        idleTicks = 0;
        cooldown = 0;
    }

    /** Another module took the input over: stop without touching the slot, and give the mouse back. */
    private void dropLock() {
        if (MouseSim.active() && !MouseSim.returning()) MouseSim.stop(); // a held camera would stay held with nobody driving it
        stage = Stage.IDLE;
        base = null;
        aim = null;
        originalSlot = -1;
        lookPending = false;
        idleTicks = 0;
        cooldown = 10;
    }

    private void obsidianStage() {
        BlockState state = mc.level.getBlockState(base);
        if (isCrystalBase(state)) { // it's down: crystals from here on, in this same tick
            // the block is counted once it's really there: a click the server refused must not use up the one block a
            // hit gets, or the rest of the knock-up has nowhere to put a crystal
            if (knockup(target)) hitObsidianPlaced = true;
            else obsidianTicks.addLast(ticks);
            // the view that placed the block is kept: it was aimed a hair above the top of the block underneath, so the
            // same ray now meets the new block's top face (and the crystal standing on it). Re-solving here turned the
            // camera up by the block's own height - a second turn and settle in the middle of the knock-up, which is
            // the one thing the one view exists to avoid. If that view doesn't land on the block, click() solves one.
            stage = Stage.SPAM;
            stageTicks = 0;
            wait = obsidianClicked ? delay(obsidianDelay) : 0;
            placeTick = -100; // the server answered this placement by putting the block there
            if (wait == 0) spam();
            return;
        }
        if (obsidianClicked) {
            if (stageTicks - obsidianClickTick < retryTicks.intValue()) return; // the server hasn't answered yet
            // the click was dropped: try again on another face instead of giving the spot up for a second
            obsidianClicked = false;
            obsidianSide++;
            if (++obsidianFailures > 2) {
                unlock(knockup(target) ? 5 : 40); // on a hit, another base is a better use of the window than this one
                return;
            }
        }
        if (targetGone()) {
            unlock(0);
            return;
        }
        // on a hit only the block's own cell has to be clear: the two blocks above it are where the crystal goes a
        // few ticks later, once the knock-up has taken the opponent out of them. Waiting for the crystal's space here
        // was what held the block back until after take-off - the one step that could be done before the lift was left
        // to the airtime, and the crystal followed it out of the window. Outside a hit, a body in the crystal's column
        // still means the spot can't be worked, so it isn't given a block it would only sit out
        boolean columnBlocked = !knockup(target) && !crystalSpaceFreeNow(base);
        if (stageTicks > 40 || !canPlaceBlockAt(state) || blockedByEntity(base) || blockedByTarget(base) || columnBlocked) {
            unlock(knockup(target) ? 5 : 40); // on a hit the next spot is the answer, not a wait
            return;
        }
        int slot = findSlot(Items.OBSIDIAN);
        if (slot < 0) {
            unlock(0);
            return;
        }
        Action a = Action.REFUSED;
        // the view the crystal and the break will use: down onto the spot's top, which lands on the block underneath
        // while the base is still air. The camera then never has to turn again for this spot.
        Crosshair.Aim view = spotView();
        if (view != null) a = placeBlock(slot, view);
        if (a == Action.REFUSED) {
            List<Direction> sides = supportSides(base);
            int start = sides.isEmpty() ? 0 : Math.floorMod(obsidianSide, sides.size());
            for (int i = 0; i < sides.size(); i++) {
                Direction side = sides.get((start + i) % sides.size());
                a = useOn(slot, base.relative(side), side.getOpposite());
                if (a != Action.REFUSED) break;
            }
        }
        switch (a) {
            case REFUSED -> unlock(knockup(target) ? 5 : 40);
            case CLICKED -> {
                obsidianClicked = true;
                obsidianClickTick = stageTicks;
                lastClickTick = ticks;
            }
            default -> {
            }
        }
    }

    /**
     * Places and breaks crystals on the locked spot, one click per tick: break whatever crystal stands there, place
     * a new one when it's gone. The camera stays on the spot, so after the first turn nothing has to move.
     */
    private void spam() {
        // a crystal that's already standing is damage waiting to be dealt, and it's already paid for: break it before
        // a spot check can walk away from the base and leave it standing for the opponent to use
        EndCrystal crystal = findCrystalOn(base);
        if (crystal != null && !targetGone() && inBreakReach(mc.player.getEyePosition(), base)
                && Crosshair.turnTo(crystalCenter(base)) <= maxTurn.get()) { // never swing the camera past Max turn for one break
            if (breakMode.is("Own") && !ownCrystals.contains(base)) { // someone else's: leave it and work another spot
                unlock(0);
                return;
            }
            breakCrystal(crystal);
            return;
        }
        String why = lockProblem();
        if (why != null) {
            dropWhy = switch (why) {
                case "weak" -> "too little damage";
                case "far" -> "they moved away";
                case "angle" -> "too far off their line";
                case "above" -> "above the fight";
                case "unsafe" -> "too much self damage";
                case "unreachable" -> "out of reach";
                default -> "opponent gone";
            };
            dropTick = ticks;
            unlock(why.equals("unsafe") || why.equals("unreachable") ? 40 : 0);
            return;
        }
        // now and then: is there a spot so much better it's worth moving? Not while the opponent this spot is for is
        // still in the air: the plan that matters was made when the hit landed, and a second turn plus its settle is
        // longer than what is left of the knock-up, so re-planning here only ever traded a working spot for a turn. A
        // hit on someone else moves lastHit, so their spot is free to be replaced.
        boolean fromHit = hitReplan;
        hitReplan = false;
        if (!stickToSpot.get() || ticks >= nextRecheck) {
            nextRecheck = ticks + (stickToSpot.get() ? recheckInterval.intValue() : 1);
            if (!knockup(target)) { // no new plan while they are still in the air; see above
                Spot better = plan();
                if (better != null && !better.base().equals(base) && (fromHit || worthSwitching(better))) {
                    lockOn(better);
                    return;
                }
            }
        }
        if (crystalSeenTick >= 0) { // it was there and now it's gone
            crystalSeenTick = -1;
            crystalGoneTick = ticks;
            placesUnanswered = 0;
            hitsOnCrystal = 0;
        }
        if (!isCrystalBase(mc.level.getBlockState(base))) {
            unlock(0);
            return;
        }
        if (ticks - crystalGoneTick < delay(placeDelay)) return;
        // wait for the server to answer the last placement, but a crystal that appeared since then is that answer
        if (ticks - placeTick < retryTicks.intValue() && placeAnsweredTick < placeTick) return;
        if (!crystalSpaceFreeNow(base)) { // someone in it, or the opponent's knockback about to put them there
            if (knockup(target)) {
                // the opponent's own body is the one thing the knock-up moves: they were hit beside this spot and are
                // being carried out of its column, so the spot is held - not parked - and the crystal goes out the
                // tick the column is clear. Anything else in it, or them coming down into it, is not a wait.
                if (leaveRoom(base)) return;
                unlock(5); // a hit's few ticks are the chance: the next spot is the answer, not a wait
                return;
            }
            if (++blockedTicks > 10) unlock(20); // wait a little, then move on
            return;
        }
        blockedTicks = 0;
        if (placesUnanswered >= (knockup(target) ? 2 : 3)) { // the server keeps refusing placements here
            unlock(knockup(target) ? 10 : 60); // a hit can't spend three answers on one block
            return;
        }
        int slot = crystalSlot();
        if (slot == -2) {
            unlock(0);
            return;
        }
        // the spot's one view already lands on the base (and on the crystal it puts there), so the crystal goes down
        // without the camera turning away from the view that will break it
        Action a = useOn(slot, base, null, spotView());
        if (a == Action.REFUSED) unlock(knockup(target) ? 10 : 40);
        else if (a == Action.CLICKED) {
            placeTick = ticks;
            placesUnanswered++;
            lastClickTick = ticks;
            ownCrystals.add(base);
            trim(ownCrystals, 16);
        }
    }

    private void breakCrystal(EndCrystal crystal) {
        if (crystal.getId() != crystalId) {
            crystalId = crystal.getId();
            crystalSeenTick = ticks;
            placeAnsweredTick = ticks;
            hitsOnCrystal = 0;
            placesUnanswered = 0;
        }
        if (ticks - crystalSeenTick < breakDelay.intValue()) return;
        if (ticks - attackTick < retryTicks.intValue()) return; // waiting for the server to remove it
        if (hitsOnCrystal >= breakAttempts.intValue()) {
            unlock(knockup(target) ? 10 : 60); // a hit can't keep swinging at a crystal the crosshair can't reach
            return;
        }
        float taken = ExplosionDamage.damage(mc.player, crystal.position(), ExplosionDamage.CRYSTAL_POWER, null, null);
        // the spot search held this spot to Max self damage when it took it, and the block it placed only lowers the
        // blast's exposure; a few tenths over the cap from the player drifting into it doesn't stop the break, because
        // a primed crystal left standing at their feet is the worse trade. Anti suicide, a blast that could kill, does.
        if (antiSuicide.get() && taken > 0 && taken + safetyMargin.floatValue() >= mc.player.getHealth() + mc.player.getAbsorptionAmount()) {
            unlock(40);
            return;
        }
        int slot = -1;
        if (antiWeakness.get() && mc.player.hasEffect(MobEffects.WEAKNESS) && !mc.player.hasEffect(MobEffects.STRENGTH)) {
            ItemStack held = mc.player.getMainHandItem();
            if (!held.is(ItemTags.SWORDS) && !held.is(ItemTags.AXES)) {
                slot = findWeaponSlot();
                if (slot < 0) {
                    unlock(100);
                    return;
                }
            }
        }
        Action a = click(slot, crystal, hit -> Crosshair.hits(hit, crystal), () -> Crosshair.solve(crystal, aimMode()),
                spotView(), mc.options.keyAttack);
        if (a == Action.REFUSED) unlock(knockup(target) ? 5 : 20); // a hit can't sit out two seconds on a crystal it can't reach
        else if (a == Action.CLICKED) {
            attackTick = ticks;
            hitsOnCrystal++;
            lastClickTick = ticks;
            if (knockup(target)) hitBroken = true; // the break has been sent: the hit's exemption from yielding ends here
        }
    }

    /** Why the locked spot shouldn't be used any more, or null if it's still good. */
    private String lockProblem() {
        LivingEntity t = target;
        if (targetGone()) return "target";
        // a knock-off can carry them off a ledge: the spot at the level the hit was landed on is still the one the
        // crystal goes on, even though the floor under them has moved down since
        if (!knockup(t) && base.getY() > fightOrigin(t, Math.max(1, predictTicks.intValue())).getY()) return "above";
        Vec3 eyes = mc.player.getEyePosition();
        Vec3 c = crystalCenter(base); // where the crystal goes off: the blast's origin
        if (c.distanceTo(eyes) > placeRange.get() + 0.25 || !inBreakReach(eyes, base)) return "unreachable";
        // where the crystal goes off, which isn't where an opponent who has only just been hit still is
        Vec3 ahead = aheadOf(t, Math.max(1, predictTicks.intValue()));
        // a knock-up carries them several blocks from the spot during the airtime, and a crystal on the old spot still
        // lands on them (the blast is twelve blocks wide): the three-block rule is for choosing a spot, not for giving
        // up the one a hit is being worked from halfway through the flight
        if (!knockup(t) && !nextTo(t, ahead, base)) return "far"; // they've left the spot: another crystal here does little and wastes itself
        float power = ExplosionDamage.CRYSTAL_POWER;
        if (!knockup(t)) {
            // a knock-up's spot was rated for this flight when the hit landed, against where they stood. Re-reading its
            // damage and its angle from where the knockback has carried them only ever decides to move the camera
            // mid-air - the turn the hit's crystal needed - so the moving-target checks are skipped for the flight.
            // Only what the flight can't change drops the spot now: out of reach and unsafe, below.
            ExplosionDamage.Reduction theirs = ExplosionDamage.reduction(t);
            float hp = t.getHealth() + t.getAbsorptionAmount();
            // never stricter than a new spot has to be: a spot the search just took for Min damage (or Low health min
            // damage) and this then dropped as weak was re-picked every tick, and nothing was ever placed
            float floor = stickToSpot.get() ? Math.min(keepAbove.floatValue(), minDamageFor(t)) : minDamageFor(t);
            boolean lethalAllowed = lethalOverride.get();
            // the full-exposure bound costs no raycasts: when even that is too low, the exact damage can't be higher
            float bound = ExplosionDamage.maxDamage(t, ahead, c, power, theirs);
            if (bound < floor && !(lethalAllowed && bound >= hp)) return "weak";
            float dealt = ExplosionDamage.damageIfMortal(t, ahead, c, power, null, null, theirs);
            boolean lethal = lethalAllowed && dealt >= hp;
            if (dealt < floor && !lethal) return "weak";
            Vec3 toward = t.getBoundingBox().getCenter().subtract(eyes);
            if (!withinSpotAngle(eyes, base, toward, toward.length(), angleLimitCos())) return "angle";
        }
        ExplosionDamage.Reduction mine = ExplosionDamage.reduction(mc.player);
        float limit = maxSelfDamage.floatValue();
        float selfHp = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        float selfBound = ExplosionDamage.maxDamage(mc.player, c, power, mine);
        boolean risky = selfBound > limit || (antiSuicide.get() && selfBound > 0 && selfBound + safetyMargin.floatValue() >= selfHp);
        if (risky) { // only now does the precise exposure matter
            float taken = ExplosionDamage.damage(mc.player, c, power, null, null, mine);
            if (taken > limit) return "unsafe";
            if (antiSuicide.get() && taken > 0 && taken + safetyMargin.floatValue() >= selfHp) return "unsafe";
        }
        return null;
    }

    /** The cheapest check there is: the opponent is still there and still close enough to matter. */
    private boolean targetGone() {
        LivingEntity t = target;
        return t == null || !t.isAlive() || t.isDeadOrDying() || t.isSpectator() || mc.player.distanceTo(t) > targetRange.get();
    }

    private boolean worthSwitching(Spot other) {
        if (knockup(target)) return false; // the hit's spot was chosen as the fastest one: don't trade it mid-flight
        if (!stickToSpot.get()) return other.score() > 0;
        LivingEntity t = target;
        float current = t == null ? 0 : ExplosionDamage.damageIfMortal(t, aheadOf(t, Math.max(1, predictTicks.intValue())),
                crystalCenter(base), ExplosionDamage.CRYSTAL_POWER, null, null, ExplosionDamage.reduction(t));
        boolean otherLethal = t != null && other.score() >= 100;
        boolean currentLethal = t != null && lethalOverride.get() && current >= t.getHealth() + t.getAbsorptionAmount();
        if (otherLethal && !currentLethal) return true;
        return other.dealt() - current >= switchGain.floatValue();
    }

    /**
     * Where the opponent is predicted to be, relative to where they are now, in {@code ticks} ticks: their walking
     * carried on, plus (when they're being knocked up) the peak of the lift, see {@link #predictedRise}.
     */
    private Vec3 aheadOf(LivingEntity t, int ticks) {
        return new Vec3((t.getX() - t.xo) * ticks, predictedRise(t, ticks), (t.getZ() - t.zo) * ticks);
    }

    /** The knock-up part of {@link #aheadOf}, for a blast whose horizontal position is already fixed. */
    private Vec3 riseOf(LivingEntity t, int ticks) {
        return new Vec3(0, predictedRise(t, ticks), 0);
    }

    /**
     * The height of the floor the opponent is fighting on: their feet, or the first solid block under them when a
     * knock-up has them in the air. Anchors throw players up over obsidian placed above the fight; a search centred
     * on the airborne body picks that obsidian and leaves the camera looking up at it. The look-down only reaches a
     * few blocks, for a target stepping over a hole, water or a cliff edge: a deep scan would put the fight's level
     * far below them, where nothing is in reach, and every spot near them would read as above the fight,
     * leaving the aura idle until they walked back over solid ground. With nothing under them at all, the fight is
     * at the player's level.
     */
    private double fightFloorY(LivingEntity t) {
        double floor = floorAt(t.getX(), t.getZ(), t.getY());
        return Double.isNaN(floor) ? mc.player.getY() : floor;
    }

    /** The top of the first solid block under ({@code x}, {@code z}) at or below {@code fromY}; NaN when the look-down reaches nothing. */
    private double floorAt(double x, double z, double fromY) {
        for (int i = 0; i < 5; i++) {
            BlockPos pos = BlockPos.containing(new Vec3(x, fromY - i - 1.0e-3, z));
            VoxelShape shape = mc.level.getBlockState(pos).getCollisionShape(mc.level, pos);
            if (!shape.isEmpty()) return pos.getY() + shape.max(Direction.Axis.Y);
        }
        return Double.NaN;
    }

    /**
     * Whether this is hit-crystalling that will put the opponent back down on the level the hit caught them at: they
     * were standing on the floor when it landed, the hit lifts them, they aren't already above that floor, and the
     * block under where the lift carries them is that same floor rather than a ledge. A hit that drops them onto a
     * ledge, or one landed on someone already up on one, is left to the normal search, which rates the spot where
     * they'll actually be.
     *
     * <p>The whole flight counts, not just the way up: on the way down they are about to be back on that floor
     * anyway, and the last ticks before they land are the last chance to catch them there.
     */
    private boolean hitDropEligible(LivingEntity t) {
        if (!knockup(t) || Double.isNaN(lastHitFloor)) return false; // not a hit that lifted them off our level
        double vy = liftSpeed(t);
        if (vy <= 0.05 && t.getY() - lastHitFloor <= 0.1) return false; // on the floor and not about to leave it
        double myFloor = floorAt(mc.player.getX(), mc.player.getZ(), mc.player.getY());
        if (!Double.isNaN(myFloor) && lastHitFloor - myFloor > 0.5) return false; // already a block above us
        // where the knockback carries them. On the tick of the hit the client hasn't seen it yet, so until the lift
        // shows up the direction is away from us (where a hit sends them) at the speed a hit gives; after that,
        // what they're actually doing.
        double vx = t.getX() - t.xo, vz = t.getZ() - t.zo;
        if (t.getY() - t.yo <= 0.05) {
            double dx = t.getX() - mc.player.getX(), dz = t.getZ() - mc.player.getZ();
            double len = Math.hypot(dx, dz);
            if (len < 1e-3) return false; // right on top of us: no direction to go on
            vx = dx / len * KNOCKBACK_CARRY;
            vz = dz / len * KNOCKBACK_CARRY;
        }
        // walk the flight a tick at a time with the game's own air drag: a step a block up catches them (not this
        // rule), a wall stops them where they are (they drop at the level they were hit from), and the floor under
        // where they come down has to be that level
        double hx = vx, hz = vz, x = t.getX(), z = t.getZ(), fall = vy;
        double height = t.getY() - lastHitFloor; // how far above the level the hit caught them
        for (int i = 1; i <= 40; i++) {
            fall = (fall - GRAVITY) * 0.98;
            height += fall;
            hx *= 0.91;
            hz *= 0.91;
            double nx = x + hx, nz = z + hz;
            BlockPos cell = BlockPos.containing(new Vec3(nx, lastHitFloor + 0.5, nz));
            if (solidAt(cell)) {
                if (!solidAt(cell.above())) return false; // a step up: they'd land a block higher
                break;                                     // a wall: they stop here and drop at this level
            }
            x = nx;
            z = nz;
            if (height <= 0) break; // back down at the height the hit caught them
        }
        double floor = floorAt(x, z, lastHitFloor + 1.5);
        return !Double.isNaN(floor) && Math.abs(floor - lastHitFloor) <= 0.5; // back down on the same level
    }

    /** Whether the block at {@code pos} has a collision shape: something to land on or bump into. */
    private boolean solidAt(BlockPos pos) {
        return !mc.level.getBlockState(pos).getCollisionShape(mc.level, pos).isEmpty();
    }

    /** The block a search is centred on: the opponent where they'll be in {@code ahead} ticks, at the floor they
     * are fighting on. */
    private BlockPos fightOrigin(LivingEntity t, int ahead) {
        return BlockPos.containing(new Vec3(t.getX() + (t.getX() - t.xo) * ahead, fightFloorY(t),
                t.getZ() + (t.getZ() - t.zo) * ahead));
    }

    /**
     * How high above their feet a knock-up is predicted to carry the opponent within {@code ticks} ticks, or 0 when
     * they aren't being lifted. Someone already in the air is followed by their own vertical speed. Someone still on
     * the ground has only just been hit: the knockback hasn't reached the client yet, so the rise it is about to give
     * them is predicted from the game's gravity and drag. The peak inside the window is what counts, because the
     * crystal goes off somewhere in it and a spot only pays off if it catches them while they're up.
     */
    private double predictedRise(LivingEntity t, int ticks) {
        if (ticks <= 0) return 0;
        double vy = liftSpeed(t);
        if (vy <= 0) return 0;
        double y = 0, peak = 0;
        for (int i = 0; i < ticks; i++) {
            vy = (vy - GRAVITY) * 0.98;
            y += vy;
            peak = Math.max(peak, y);
        }
        return peak;
    }

    /**
     * The upward speed a hit gives the opponent: what the client has already seen, or, before the knockback has
     * reached it, the lift the hit is about to apply. A target that resists knockback isn't lifted.
     */
    private double liftSpeed(LivingEntity t) {
        double vy = t.getY() - t.yo;
        if (knockup(t) && ticks - lastHitTick <= 5 && vy <= 0.05) {
            vy = KNOCKBACK_RISE * Math.max(0, 1 - t.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        }
        return vy;
    }

    /**
     * The one Max-angle rule: whether the opponent is still within Max angle of a crystal on {@code base}, as seen
     * from {@code eyes}. {@code toward} is the eye-to-opponent ray and {@code towardLen} its length, so a search
     * works that line out once for every candidate; {@code limitCos} is {@link #angleLimitCos()}. The spot search and
     * the locked-spot check both call this, so a spot can't be picked by one and dropped by the other a tick later.
     */
    private static boolean withinSpotAngle(Vec3 eyes, BlockPos base, Vec3 toward, double towardLen, double limitCos) {
        if (limitCos < 0) return true; // Stick to spot off: there's no angle to keep
        // the middle of a crystal standing on the base, the point Max angle is measured to
        double bx = base.getX() + 0.5 - eyes.x;
        double by = base.getY() + 1.5 - eyes.y;
        double bz = base.getZ() + 0.5 - eyes.z;
        double bl = Math.sqrt(bx * bx + by * by + bz * bz);
        if (bl < 1e-6 || towardLen < 1e-6) return true; // nothing to measure from
        return (bx * toward.x + by * toward.y + bz * toward.z) / (bl * towardLen) >= limitCos;
    }

    /** cos of Max angle, or -1 when Stick to spot (and with it the angle rule) is off. */
    private double angleLimitCos() {
        return stickToSpot.get() ? Math.cos(Math.toRadians(maxAngle.get())) : -1;
    }

    // =====================================================================================================
    // Planning
    // =====================================================================================================

    /** Why the last {@link #plan()} found nothing, for the module list. */
    private String idleReason;

    private Spot plan() {
        if (parked.size() > 64) parked.values().removeIf(until -> ticks >= until); // forget spots nobody has used for a while
        List<LivingEntity> targets = targets();
        idleReason = targets.isEmpty() ? noTargetWhy : "no good spot";
        if (targets.isEmpty()) {
            if (stage == Stage.IDLE) target = null;
            return null;
        }
        // someone you just knocked up comes first
        boolean hitTried = false;
        if (lastHit != null && knockup(lastHit) && targets.contains(lastHit)) {
            hitTried = true;
            Spot s = planFor(lastHit);
            if (s != null) {
                pendingTarget = lastHit;
                return s;
            }
            // the hit is the moment: say why nothing came of it. A safety cap is the common one at sword range and
            // "no spot" alone hides it, so the rating's own reason goes in the status line
            idleReason = rejectWhy != null ? "no spot on the hit: " + rejectWhy : "no spot on the hit";
        }
        Spot best = null;
        LivingEntity bestTarget = null;
        boolean all = priority.is("Most damage");
        for (LivingEntity t : targets) {
            if (hitTried && t == lastHit) continue; // already searched just above
            Spot s = planFor(t);
            if (s != null && (best == null || s.score() > best.score())) {
                best = s;
                bestTarget = t;
            }
            if (!all && s != null) break;
        }
        if (best == null && !hitTried) idleReason = rejectWhy != null ? "no good spot: " + rejectWhy : "no good spot";
        if (stage == Stage.IDLE) target = bestTarget != null ? bestTarget : targets.get(0);
        pendingTarget = bestTarget;
        return best;
    }

    private Spot planFor(LivingEntity t) {
        rejectWhy = null;
        float hp = t.getHealth() + t.getAbsorptionAmount();
        float min = minDamageFor(t);
        float selfHp = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        Vec3 eyes = mc.player.getEyePosition();
        Vec3 targetCenter = t.getBoundingBox().getCenter();
        // where a crystal goes off: enough for a click and the server's answer. A hit that just landed lifts them,
        // and the client hasn't seen it yet, so their position is predicted instead of read.
        int aheadTicks = Math.max(1, predictTicks.intValue());
        Vec3 ahead = aheadOf(t, aheadTicks);
        Vec3 lift = riseOf(t, aheadTicks);
        boolean lifted = lift.y > 0.25; // knocked up: rated where the lift carries them, not where they stand
        boolean hitDrop = hitDropEligible(t); // hit-crystalling: the crystal is the one that costs the least turn
        // the fight is at the floor under them, not wherever a knock-up has put them: anchors throw players up over
        // obsidian placed above the fight, and a search centred on the airborne body picks that obsidian, leaving the
        // camera looking up at it while the fight goes on below
        BlockPos origin = fightOrigin(t, aheadTicks);
        // Max angle measures every candidate against this one line: work it out once, not once per block
        Vec3 toward = targetCenter.subtract(eyes);
        double towardLen = toward.length();
        double angleLimit = angleLimitCos();
        float power = ExplosionDamage.CRYSTAL_POWER;
        // armor, protection, resistance and difficulty are the same for every block checked against this target:
        // work them out once instead of once per candidate
        ExplosionDamage.Reduction theirReduction = ExplosionDamage.reduction(t);
        ExplosionDamage.Reduction myReduction = ExplosionDamage.reduction(mc.player);

        // 1) a crystal already standing near them: breaking it costs one click
        Spot breakSpot = null;
        double breakReach = mc.player.entityInteractionRange();
        for (Entity e : mc.level.getEntities((Entity) null, mc.player.getBoundingBox().inflate(breakReach + 1.0),
                e -> e instanceof EndCrystal && e.isAlive())) {
            EndCrystal c = (EndCrystal) e;
            BlockPos under = c.blockPosition().below();
            if (under.getY() > origin.getY()) continue; // above the fight: the camera would look up at it
            Integer parkedUntil = parked.get(under);
            if (parkedUntil != null && ticks < parkedUntil) continue; // given up on (a crystal the server won't let go)
            if (!nextTo(t, ahead, under)) continue; // the blast has to land on them, not on a crystal they've left
            if (breakMode.is("Own") && !ownCrystals.contains(under)) continue;
            Vec3 body = c.getBoundingBox().getCenter();
            if (eyes.distanceTo(body) > breakReach + 0.5) continue;
            if (Crosshair.turnTo(body) > maxTurn.get()) continue;
            if (!withinSpotAngle(eyes, under, toward, towardLen, angleLimit)) continue; // the locked spot would drop it
            float dealt = ExplosionDamage.damageIfMortal(t, lift, c.position(), power, null, null, theirReduction);
            boolean lethal = lethalOverride.get() && dealt >= hp;
            if (dealt < min && !lethal) continue;
            float taken = ExplosionDamage.damage(mc.player, c.position(), power, null, null, myReduction);
            if (taken > maxSelfDamage.floatValue() || (antiSuicide.get() && taken > 0 && taken + safetyMargin.floatValue() >= selfHp)) continue;
            double score = dealt - taken * selfWeight.get() + (lethal ? 100 : 0) + 1; // a free crystal beats placing one
            if ((breakSpot == null || score > breakSpot.score()) && Crosshair.solve(c, aimMode()) != null) {
                breakSpot = new Spot(under, false, dealt, taken, score);
            }
        }

        // 2) bases: existing obsidian/bedrock, and (if allowed) spots for a new obsidian block
        boolean obsidianAllowed = obsidianAllowed(t);
        List<Spot> existing = new ArrayList<>();
        List<Spot> fresh = new ArrayList<>();
        double reach = placeRange.get();
        double reachSq = reach * reach;
        double turnLimit = maxTurn.get();
        boolean avoid = avoidPath.get();
        boolean lethalAllowed = lethalOverride.get();
        float maxSelf = maxSelfDamage.floatValue();
        boolean anti = antiSuicide.get();
        float margin = safetyMargin.floatValue();
        double weight = selfWeight.get();
        // a new block takes longer: obsidian, then the crystal, then the break
        Vec3 aheadObsidian = aheadOf(t, aheadTicks + 3 + obsidianDelay.intValue() + breakDelay.intValue());
        int r = (int) Math.ceil(reach);
        double eyeX = eyes.x, eyeY = eyes.y, eyeZ = eyes.z;
        // one entity snapshot serves every candidate's space and blockage check: a level query per block is the
        // whole cost of a search otherwise
        AABB scan = new AABB(origin.getX() - r - 2, origin.getY() - 6, origin.getZ() - r - 2,
                origin.getX() + r + 3, origin.getY() + 5, origin.getZ() + r + 3);
        List<Entity> nearby = mc.level.getEntities((Entity) null, scan, Entity::isAlive);
        // where the opponent's body is going to be while the block and the crystal go down, swept by the knockback and
        // the lift the client hasn't seen yet: a spot they are moving into is refused, and the retry costs the hit
        AABB targetSpace = sweptSpace(t, aheadTicks);
        Search search = new Search(eyes, ahead, toward, towardLen, angleLimit, reachSq, turnLimit, theirReduction,
                myReduction, power, min, hp, lethalAllowed, maxSelf, anti, margin, selfHp, weight, origin.getY(), targetSpace);
        // a base that's already there, right next to them and at the fight's level, is used as it is, before a new
        // block is weighed up at all: nothing has to be placed or waited for, and deciding between the two costs the
        // crystals it could be placing on this base right now. With no block to place there's no decision to shortcut,
        // so the best base wins. A hit is the exception: its block can go down before the lift (see obsidianStage), so
        // a new block beside the opponent competes with an existing one on the turn it saves, and leastTurn below has
        // to see both.
        if (obsidianAllowed && !hitDrop && !(knockup(t) && !hitBroken && hitBase != null)) {
            // the locked spot is dropped as weak under Keep above the tick it's locked: one that weak isn't worth
            // taking off the table in place of a new block
            float usable = stickToSpot.get() ? Math.max(min, keepAbove.floatValue()) : min;
            List<Spot> close = new ArrayList<>();
            for (BlockPos cursor : BlockPos.betweenClosed(origin.offset(-2, -3, -2), origin.offset(2, 0, 2))) {
                Integer until = parked.get(cursor);
                if (until != null && ticks < until) continue;
                if (!isCrystalBase(mc.level.getBlockState(cursor))) continue;
                Spot s = rateBase(t, cursor, search, nearby);
                if (s != null && (s.dealt() >= usable || (lethalAllowed && s.dealt() >= hp))) close.add(s);
            }
            Spot here = pick(close);
            if (here != null) return preferBreak(t, breakSpot, here);
        }
        for (BlockPos cursor : BlockPos.betweenClosed(origin.offset(-r, -3, -r), origin.offset(r, 0, r))) {
            // cheapest culls first: of the six hundred-odd blocks in range only a handful ever needs a raycast
            Integer until = parked.get(cursor);
            if (until != null && ticks < until) continue;
            BlockState state = mc.level.getBlockState(cursor);
            if (isCrystalBase(state)) {
                Spot s = rateBase(t, cursor, search, nearby);
                if (s != null) existing.add(s);
                continue;
            }
            if (!obsidianAllowed) continue;
            if (!nextTo(t, ahead, cursor)) continue; // not next to them: a crystal there does little and wastes itself
            double cx = cursor.getX() + 0.5, cy = cursor.getY() + 1.0, cz = cursor.getZ() + 0.5;
            double dx = cx - eyeX, dy = cy - eyeY, dz = cz - eyeZ;
            if (dx * dx + dy * dy + dz * dz > reachSq) continue;
            if (!withinSpotAngle(eyes, cursor, toward, towardLen, angleLimit)) continue; // a spot it would leave again straight away
            double turn = Crosshair.turnTo(cx, cy, cz);
            if (turn > turnLimit) continue;
            if (!inBreakReach(eyes, cursor)) continue; // the crystal has to be hit by hand afterwards
            Vec3 c = new Vec3(cx, cy, cz);
            // cheap bound before the raycasts, at the height the crystal will catch them
            float bound = ExplosionDamage.maxDamage(t, ahead, c, power, theirReduction);
            if (bound < min && !(lethalAllowed && bound >= hp)) continue;
            if (!columnFreeFor(t, cursor, nearby, search.targetSpace(), aheadTicks + 1)) continue;
            if (state.is(Blocks.SNOW) && state.getValue(BlockStateProperties.LAYERS) > 1) continue;
            if (!canPlaceBlockAt(state)) continue;
            boolean replace = state.canBeReplaced() && !state.isAir() && !state.getShape(mc.level, cursor).isEmpty();
            if (!replace && !hasSupport(cursor)) continue;
            if (blocked(cursor, nearby, search.targetSpace())) continue;
            if (avoid && !knockup(t) && inPath(t, cursor)) continue; // a hit needs the block beside them, right where they're going
            BlockPos pos = cursor.immutable();
            float dealt = ExplosionDamage.damageIfMortal(t, ahead, c, power, pos, null, theirReduction);
            // a new block has to pay off where they'll be once the crystal is down, too
            if (dealt < min && !(lethalAllowed && dealt >= hp)) continue; // the smallest of the three can only be lower
            dealt = Math.min(dealt, ExplosionDamage.damageIfMortal(t, aheadObsidian, c, power, pos, null, theirReduction));
            if (dealt < min && !(lethalAllowed && dealt >= hp)) continue;
            // a lifted opponent is rated where the lift carries them; otherwise the block has to pay off right here too
            if (!lifted) dealt = Math.min(dealt, ExplosionDamage.damageIfMortal(t, c, power, pos, null, theirReduction));
            boolean lethal = lethalAllowed && dealt >= hp;
            if (dealt < min && !lethal) continue;
            float taken = ExplosionDamage.maxDamage(mc.player, c, power, myReduction) > 0
                    ? ExplosionDamage.damage(mc.player, c, power, pos, null, myReduction) : 0;
            if (taken > maxSelf) {
                rejectWhy = "too much self damage";
                continue;
            }
            if (anti && taken > 0 && taken + margin >= selfHp) {
                rejectWhy = "could kill you";
                continue;
            }
            double score = dealt - taken * weight - turn * 0.004 + (lethal ? 100 : 0);
            fresh.add(new Spot(pos, true, dealt, taken, score));
        }
        // The hit's spot was chosen once, when the hit landed. While that hit is still in the air and its crystal
        // hasn't been swung at, work that same base as long as it still passes the rating it passed when it was
        // chosen: another base is another turn, and the turn plus its settle is what the knock-up doesn't have. If
        // it can't be worked any more (gone, out of reach, unsafe), fall through to the normal search: a spot that
        // can be clicked now is worth more than no click at all.
        if (knockup(t) && !hitBroken && hitBase != null) {
            Spot held = heldSpot(t, hitBase, search, nearby);
            if (held != null) return preferBreak(t, breakSpot, held);
        }
        // hit-crystalling: the hit has lifted them and will put them back down on the level it caught them at, so the
        // spot worth having is the one that costs the least mouse movement before they land. The search has already
        // thrown out every block that can't be placed or clicked, and left the opponent's own body out of the column
        // it is about to leave (columnFreeFor); among what's left, the smallest turn to a view that can be aimed wins
        // instead of the biggest hit.
        if (hitDrop) {
            Spot least = leastTurn(t, existing, fresh);
            if (least != null) return preferBreak(t, breakSpot, least);
        }
        Spot bestExisting = pick(existing);
        Spot bestFresh = null;
        if (!fresh.isEmpty() && findSlot(Items.OBSIDIAN) >= 0) {
            fresh.sort(Comparator.comparingDouble(Spot::score).reversed());
            int tried = 0;
            for (Spot s : fresh) {
                // only worth a block if it clearly beats what's already there
                if (bestExisting != null && s.dealt() < bestExisting.dealt() + obsidianGain.floatValue() && s.score() < 100) break;
                if (clickView(true, s.base()) != null) {
                    bestFresh = s;
                    break;
                }
                // a spot behind the opponent doesn't mean there's no reachable one: try the next
                if (++tried >= 8) break;
            }
        }
        Spot best = bestFresh != null ? bestFresh : bestExisting;
        return preferBreak(t, breakSpot, best);
    }

    /** The parts of a spot search that are the same for every block checked against one opponent. */
    private record Search(Vec3 eyes, Vec3 ahead, Vec3 toward, double towardLen, double angleLimit, double reachSq,
                          double turnLimit, ExplosionDamage.Reduction theirs, ExplosionDamage.Reduction mine, float power,
                          float min, float hp, boolean lethalAllowed, float maxSelf, boolean anti, float margin,
                          float selfHp, double weight, int floorY, AABB targetSpace) {
    }

    /**
     * Rates an existing obsidian or bedrock base against the opponent; null when it isn't a spot worth working. The
     * spot search and the nearby-base shortcut both come through here, so a base can't be taken by one and dropped by
     * the other a tick later.
     */
    private Spot rateBase(LivingEntity t, BlockPos pos, Search s, List<Entity> nearby) {
        BlockPos at = pos.immutable();
        if (at.getY() > s.floorY()) return null; // above the fight: the camera would look up at obsidian above them
        if (!nextTo(t, s.ahead(), at)) return null; // not next to them: a crystal there does little and wastes itself
        boolean current = at.equals(base); // the locked spot is spam()'s to check, not a search's
        double cx = at.getX() + 0.5, cy = at.getY() + 1.0, cz = at.getZ() + 0.5;
        double dx = cx - s.eyes().x, dy = cy - s.eyes().y, dz = cz - s.eyes().z;
        if (dx * dx + dy * dy + dz * dz > s.reachSq()) return null;
        if (!withinSpotAngle(s.eyes(), at, s.toward(), s.towardLen(), s.angleLimit())) return null; // a spot it would leave again straight away
        double turn = Crosshair.turnTo(cx, cy, cz);
        if (!current && turn > s.turnLimit()) return null;
        if (!inBreakReach(s.eyes(), at)) return null; // the crystal has to be hit by hand afterwards
        Vec3 c = new Vec3(cx, cy, cz);
        // cheap bound before the raycasts, at the height the crystal will catch them
        float bound = ExplosionDamage.maxDamage(t, s.ahead(), c, s.power(), s.theirs());
        if (bound < s.min() && !(s.lethalAllowed() && bound >= s.hp())) return null;
        if (!current && !columnFreeFor(t, at, nearby, s.targetSpace(), Math.max(1, predictTicks.intValue()) + 1)) return null;
        float dealt = ExplosionDamage.damageIfMortal(t, s.ahead(), c, s.power(), null, null, s.theirs());
        boolean lethal = s.lethalAllowed() && dealt >= s.hp();
        if (dealt < s.min() && !lethal) return null;
        float taken = ExplosionDamage.maxDamage(mc.player, c, s.power(), s.mine()) > 0
                ? ExplosionDamage.damage(mc.player, c, s.power(), null, null, s.mine()) : 0;
        if (taken > s.maxSelf()) {
            rejectWhy = "too much self damage";
            return null;
        }
        if (s.anti() && taken > 0 && taken + s.margin() >= s.selfHp()) {
            rejectWhy = "could kill you";
            return null;
        }
        return new Spot(at, false, dealt, taken, dealt - taken * s.weight() - turn * 0.004 + (lethal ? 100 : 0));
    }

    /**
     * The base the hit chose, while the hit is still in the air and its crystal hasn't been swung at. It is rated
     * the way the locked spot is held for the flight: reach, placement and self damage, but not the moving-target
     * damage, angle or floor change a knock-up brings, because it was rated against where they would land when it
     * was chosen. The crystal's column belongs to spam(), which holds it for the opponent's own body leaving
     * ({@link #leaveRoom}) instead of dropping the base over a wait. Null when the base can't be worked any more
     * (parked after a failure, gone, out of reach, unsafe), which lets the normal search take over instead of idling
     * or re-locking a dead base.
     */
    private Spot heldSpot(LivingEntity t, BlockPos at, Search s, List<Entity> nearby) {
        Integer until = parked.get(at);
        if (until != null && ticks < until) return null;
        double cx = at.getX() + 0.5, cy = at.getY() + 1.0, cz = at.getZ() + 0.5;
        Vec3 c = new Vec3(cx, cy, cz);
        if (c.distanceToSqr(s.eyes()) > s.reachSq() || !inBreakReach(s.eyes(), at)) return null;
        BlockState state = mc.level.getBlockState(at);
        boolean baseThere = isCrystalBase(state);
        if (!baseThere) { // a block that still has to go down has to still be placeable now
            if (!obsidianAllowed(t)) return null;
            if (state.is(Blocks.SNOW) && state.getValue(BlockStateProperties.LAYERS) > 1) return null;
            if (!canPlaceBlockAt(state)) return null;
            boolean replace = state.canBeReplaced() && !state.isAir() && !state.getShape(mc.level, at).isEmpty();
            if (!replace && !hasSupport(at)) return null;
            if (blocked(at, nearby, s.targetSpace())) return null;
        }
        float dealt = ExplosionDamage.damageIfMortal(t, s.ahead(), c, s.power(), baseThere ? null : at, null, s.theirs());
        float taken = ExplosionDamage.maxDamage(mc.player, c, s.power(), s.mine()) > 0
                ? ExplosionDamage.damage(mc.player, c, s.power(), baseThere ? null : at, null, s.mine()) : 0;
        if (taken > s.maxSelf()) return null;
        if (s.anti() && taken > 0 && taken + s.margin() >= s.selfHp()) return null;
        boolean lethal = s.lethalAllowed() && dealt >= s.hp();
        return new Spot(at, !baseThere, dealt, taken, dealt - taken * s.weight() + (lethal ? 100 : 0));
    }

    /**
     * A crystal already standing on a spot beats one that still has to be placed when it's about as good: it's free.
     * On a hit it always does: breaking it is one click, placing one is three and two server answers, which is the
     * difference between the crystal landing on them and landing after them.
     */
    private Spot preferBreak(LivingEntity t, Spot standing, Spot best) {
        if (standing == null) return best;
        if (knockup(t) || best == null || standing.score() >= best.score() - 1) return standing;
        return best;
    }

    /** The best of these whose top face the crosshair can actually reach, staying on the last base when it's about as good. */
    private Spot pick(List<Spot> spots) {
        if (spots.isEmpty()) return null;
        spots.sort(Comparator.comparingDouble(Spot::score).reversed());
        double top = spots.get(0).score();
        if (lastBase != null) {
            for (Spot s : spots) {
                if (s.base().equals(lastBase) && s.score() >= top - 1 && Crosshair.solve(s.base(), Direction.UP, aimMode(), edgeMargin.get()) != null) return s;
            }
        }
        int checked = 0;
        for (Spot s : spots) {
            if (checked++ >= 8) break;
            if (Crosshair.solve(s.base(), Direction.UP, aimMode(), edgeMargin.get()) != null) return s;
        }
        return null;
    }

    /** What a new block costs against a base that's already there, in degrees of turn; see {@link #HIT_OBSIDIAN_TURN}. */
    private double obsidianTurn(LivingEntity t) {
        return knockup(t) ? HIT_OBSIDIAN_TURN : OBSIDIAN_TURN;
    }

    /**
     * The spot that needs the least mouse movement to click, for hit-crystalling: the turn to the point the click
     * will aim at, plus what a block that still has to be placed costs ({@link #obsidianTurn}). The search has already
     * thrown out every block that can't be placed or clicked, so only a view that can actually be aimed at counts.
     */
    private Spot leastTurn(LivingEntity t, List<Spot> existing, List<Spot> fresh) {
        List<Spot> all = new ArrayList<>(existing);
        if (findSlot(Items.OBSIDIAN) >= 0) all.addAll(fresh);
        double extraBlock = obsidianTurn(t);
        // nearest by that cost first, then the honest aim of the few closest: a solve is up to 150 raycasts
        all.sort(Comparator.comparingDouble(s -> Crosshair.turnTo(s.base().getX() + 0.5, s.base().getY() + 1.0, s.base().getZ() + 0.5)
                + (s.needsObsidian() ? extraBlock : 0)));
        Spot best = null;
        double bestCost = Double.MAX_VALUE;
        int checked = 0;
        for (Spot s : all) {
            if (checked++ >= 8) break;
            Crosshair.Aim view = clickView(s.needsObsidian(), s.base());
            if (view == null) continue;
            double turn = Crosshair.turnTo(view.point());
            if (turn > maxTurn.get()) continue; // Max turn is the camera's budget, measured on the honest aim
            double cost = turn + (s.needsObsidian() ? extraBlock : 0);
            if (cost < bestCost) {
                best = s;
                bestCost = cost;
            }
        }
        return best;
    }

    /**
     * The view the click on this spot is made from: the top of an existing base, or, for a block that still has to be
     * placed, the face that would put it there. Null when no click can be made from here.
     */
    private Crosshair.Aim clickView(boolean needsObsidian, BlockPos pos) {
        Crosshair.Aim top = topView(pos); // the view the spot is worked from, lift and all
        if (top != null || !needsObsidian) return top;
        for (Direction side : supportSides(pos)) {
            Crosshair.Aim a = Crosshair.solve(pos.relative(side), side.getOpposite(), aimMode(), edgeMargin.get());
            if (a != null) return a;
        }
        return null;
    }

    /** Whether a crystal standing on {@code base} would be within the crosshair's entity reach. */
    private boolean inBreakReach(Vec3 eyes, BlockPos base) {
        AABB box = new AABB(base.getX() - 0.5, base.getY() + 1, base.getZ() - 0.5, base.getX() + 1.5, base.getY() + 3, base.getZ() + 1.5);
        double dx = Math.max(Math.max(box.minX - eyes.x, 0), eyes.x - box.maxX);
        double dy = Math.max(Math.max(box.minY - eyes.y, 0), eyes.y - box.maxY);
        double dz = Math.max(Math.max(box.minZ - eyes.z, 0), eyes.z - box.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz) < mc.player.entityInteractionRange() - 0.1;
    }

    /**
     * Whether a crystal on {@code pos} would be next to the opponent where they'll be: a crystal has to go down beside
     * them to be worth a crystal at all. Farther out the blast does a fraction of the damage, and they can simply walk
     * out of it, so those spots are what wastes crystals.
     */
    private static boolean nextTo(LivingEntity t, Vec3 ahead, BlockPos pos) {
        double dx = pos.getX() + 0.5 - (t.getX() + ahead.x);
        double dz = pos.getZ() + 0.5 - (t.getZ() + ahead.z);
        return dx * dx + dz * dz <= NEXT_TO * NEXT_TO;
    }

    private boolean obsidianAllowed(LivingEntity t) {
        if (obsidianMode.is("Never")) return false;
        // a hit is time-critical: it gets one block at once, and waiting out the cap would miss the chance
        if (knockup(t)) return !hitObsidianPlaced;
        if (obsidianMode.is("After a hit")) return false;
        int window = obsidianWindow.intValue() * 20;
        while (!obsidianTicks.isEmpty() && ticks - obsidianTicks.peekFirst() > window) obsidianTicks.pollFirst();
        return obsidianTicks.size() < obsidianLimit.intValue();
    }

    private float minDamageFor(LivingEntity t) {
        float hp = t.getHealth() + t.getAbsorptionAmount();
        return lowHealth.get() > 0 && hp < lowHealth.get() ? lowHealthDamage.floatValue() : minDamage.floatValue();
    }

    /** Why {@link #targets()} last came back empty. */
    private String noTargetWhy;
    /** Why the last spot that got as far as being rated was turned down, for the hit's status line. */
    private String rejectWhy;

    private List<LivingEntity> targets() {
        Targets.Found f = Targets.find(targetRange.get(), targetMobs.get(), targetCreative.get(), ignoreNaked.get(), ignoreNames.get());
        List<LivingEntity> found = f.list();
        noTargetWhy = f.whyNone();
        Comparator<LivingEntity> byDistance = Comparator.comparingDouble(p -> mc.player.distanceToSqr(p));
        if (priority.is("Lowest health")) {
            found.sort(Comparator.<LivingEntity>comparingDouble(p -> p.getHealth() + p.getAbsorptionAmount()).thenComparing(byDistance));
        } else {
            found.sort(byDistance);
        }
        // stay on the opponent we're fighting if they're still a candidate
        if (target != null && found.remove(target) && !priority.is("Most damage")) found.add(0, target);
        return found;
    }

    /** Whether a block at {@code pos} is where the opponent is about to move (or land), from their last movement. */
    private boolean inPath(LivingEntity t, BlockPos pos) {
        double rx = pos.getX() + 0.5 - t.getX();
        double rz = pos.getZ() + 0.5 - t.getZ();
        double clearance = pathClearance.get();
        if (rx * rx + rz * rz < clearance * clearance) return true;
        double vx = t.getX() - t.xo, vz = t.getZ() - t.zo;
        double speed = Math.hypot(vx, vz);
        if (speed < 0.05) return false;
        double dx = vx / speed, dz = vz / speed;
        double along = rx * dx + rz * dz;
        double across = Math.abs(rx * dz - rz * dx);
        return along > -0.5 && along < speed * 10 + 1 && across < clearance;
    }

    // =====================================================================================================
    // Clicks: a slot key, a mouse turn, and the use or attack key
    // =====================================================================================================

    private Action useOn(int slot, BlockPos block, Direction face) {
        return useOn(slot, block, face, null);
    }

    /** As above, clicking from {@code view} (the spot's one view) whenever it still lands on the same target. */
    private Action useOn(int slot, BlockPos block, Direction face, Crosshair.Aim view) {
        return click(slot, block.asLong() * 7 + (face == null ? 6 : face.ordinal()),
                hit -> Crosshair.hits(hit, block, face), () -> Crosshair.solve(block, face, aimMode(), edgeMargin.get()),
                view, mc.options.keyUse);
    }

    /**
     * Clicks the one place a spot is worked from: the floor's top face (or a replaceable block already there), which
     * puts the obsidian exactly under the crystal without turning away from the view that will place and break it.
     */
    private Action placeBlock(int slot, Crosshair.Aim view) {
        return click(slot, base.asLong() * 7 + 7, this::placesBlock, () -> topView(base), view, mc.options.keyUse);
    }

    /**
     * The one view a spot is worked from. Aimed a hair above the top of the base, the same ray lands on the block
     * underneath while the base is still air (the click that places the obsidian), on the base once the block is there
     * (the click that places the crystal) and on the crystal itself once one stands on it (the click that breaks it).
     *
     * <p>Holding it is what keeps the camera still: re-solving from wherever the last click left it had the camera
     * drop to the block's side to place the crystal and pitch up at the crystal to break it, turning three times for
     * one spot with a settle pause between each turn.
     */
    private int spotMissTick = -1;
    private BlockPos spotMissBase;

    private Crosshair.Aim spotView() {
        if (base == null) return null;
        if (spotAim != null && base.equals(spotAimBase)) return spotAim;
        if (ticks == spotMissTick && base.equals(spotMissBase)) return null; // already solved and failed this tick
        Crosshair.Aim a = topView(base);
        if (a != null) {
            spotAim = a;
            spotAimBase = base;
        } else {
            spotMissTick = ticks;
            spotMissBase = base;
        }
        return a;
    }

    /** A view down onto the top of {@code spot} that works whatever state the spot is in; see {@link #spotView()}. */
    private Crosshair.Aim topView(BlockPos spot) {
        Crosshair.Aim a = null;
        // still air: the view has to land on the block underneath, which is the click that places the block
        if (!isCrystalBase(mc.level.getBlockState(spot)) && canPlaceAgainst(spot.below())) {
            a = Crosshair.solve(spot.below(), Direction.UP, aimMode(), edgeMargin.get(), SPOT_LIFT);
        }
        if (a == null) a = Crosshair.solve(spot, Direction.UP, aimMode(), edgeMargin.get(), SPOT_LIFT);
        if (a == null) a = Crosshair.solve(spot, null, aimMode(), edgeMargin.get());
        return a;
    }

    /** Whether a click now puts a block down at the spot: the floor's top face, or a replaceable block already there. */
    private boolean placesBlock(HitResult hit) {
        if (canPlaceAgainst(base.below()) && Crosshair.hits(hit, base.below(), Direction.UP)) return true;
        BlockState here = mc.level.getBlockState(base);
        return !here.isAir() && here.canBeReplaced() && Crosshair.hits(hit, base, null);
    }

    /** Solid, not replaceable, and its right-click doesn't do something else, so a block can be placed against it. */
    private boolean canPlaceAgainst(BlockPos pos) {
        BlockState state = mc.level.getBlockState(pos);
        return !state.isAir() && !state.canBeReplaced() && state.getFluidState().isEmpty() && !AnchorSequence.isClickable(state);
    }

    /**
     * Selects {@code slot} (unless it's -1), turns the camera until the predicted crosshair satisfies {@code onTarget},
     * and presses {@code key} once the camera has been still for the settle time and the slot has been held for the
     * swap delay. When the crosshair is already on target and the camera hasn't moved, the click goes out at once.
     * {@code preferred} is the view to click from (the spot's one view) while it lands on this target too.
     */
    private Action click(int slot, Object key, Predicate<HitResult> onTarget, Supplier<Crosshair.Aim> solver,
                         Crosshair.Aim preferred, KeyMapping keyMapping) {
        if (mc.player.isUsingItem()) return Action.AIMING;
        if (slot >= 0 && InputSim.selectedSlot() != slot) {
            InputSim.selectSlot(slot);
            ourSlot = slot;
            swapTick = ticks;
        }
        boolean onIt = onTarget.test(Crosshair.current());
        if (!onIt || MouseSim.overshooting()) {
            if (aim == null || !key.equals(aimKey) || !onTarget.test(Crosshair.predict(aim.yaw(), aim.pitch()))) {
                // the spot's view while it lands on this click too, otherwise a fresh one from where the camera is
                Crosshair.Aim view = preferred != null && onTarget.test(Crosshair.predict(preferred.yaw(), preferred.pitch()))
                        ? preferred : solver.get();

                // turned to it and the camera came to rest a hair short of it: solve one that is reachable from here
                if (view != null && view.equals(aim) && key.equals(aimKey) && !onIt && stillTicks > 0) view = solver.get();
                aim = view;
                aimKey = key;
            }
            if (aim == null) return onIt ? Action.AIMING : Action.REFUSED;
            // a pull, not a takeover: the player's own movement adds to the turn, and the settle below is the only
            // moment the camera is held (so the server has the view the click is made from)
            MouseSim.aim(aim.yaw(), aim.pitch(), profile(), false, pull.get() / 100.0);
            return Action.AIMING;
        }
        if (stillTicks < settleTicks.intValue()) { // just arrived: hold it here until the server has this view
            MouseSim.aim(mc.player.getYRot(), mc.player.getXRot(), profile(), true, pull.get() / 100.0);
            return Action.AIMING;
        }
        if (slot >= 0 && swapDelay.intValue() > 0 && ticks - swapTick < swapDelay.intValue()) return Action.AIMING;
        if (!InputSim.click(keyMapping)) return Action.REFUSED;
        if (MouseSim.active() && !MouseSim.returning()) MouseSim.stop(); // the mouse is the player's again
        aim = null;
        return Action.CLICKED;
    }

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

    private int delay(NumberSetting base) {
        int extra = randomExtra.intValue();
        if (extra <= 0) return base.intValue();
        int add = randomMode.is("Gaussian")
                ? (int) Math.round(Math.max(0, Math.min(extra, extra / 2.0 + ThreadLocalRandom.current().nextGaussian() * extra / 4.0)))
                : ThreadLocalRandom.current().nextInt(extra + 1);
        return base.intValue() + add;
    }

    // =====================================================================================================
    // Items
    // =====================================================================================================

    private boolean haveCrystals() {
        return mc.player.getOffhandItem().is(Items.END_CRYSTAL) || findSlot(Items.END_CRYSTAL) >= 0;
    }

    /**
     * The slot to place a crystal from: -1 keeps the current slot (crystals in the offhand and a main-hand item that
     * does nothing on a block), a hotbar slot otherwise, -2 when there are none.
     */
    private int crystalSlot() {
        boolean offhand = mc.player.getOffhandItem().is(Items.END_CRYSTAL);
        if (offhand && preferOffhand.get()) {
            if (passive(mc.player.getMainHandItem())) return -1;
            for (int i = 0; i < 9; i++) {
                if (passive(mc.player.getInventory().getItem(i))) return i;
            }
        }
        if (mc.player.getMainHandItem().is(Items.END_CRYSTAL)) return -1;
        int slot = findSlot(Items.END_CRYSTAL);
        if (slot >= 0) return slot;
        if (offhand) {
            for (int i = 0; i < 9; i++) {
                if (passive(mc.player.getInventory().getItem(i))) return i;
            }
        }
        return -2;
    }

    /** Items whose right-click on obsidian does nothing, so the click falls through to the offhand crystal. */
    private static boolean passive(ItemStack s) {
        return s.isEmpty() || s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES) || s.is(ItemTags.PICKAXES) || s.is(ItemTags.SHOVELS)
                || s.is(ItemTags.HOES) || s.is(Items.MACE) || s.is(Items.TOTEM_OF_UNDYING);
    }

    private int findSlot(net.minecraft.world.item.Item item) {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getItem(i).is(item)) return i;
        }
        return -1;
    }

    private int findWeaponSlot() {
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES)) return i;
        }
        return -1;
    }

    // =====================================================================================================
    // World helpers
    // =====================================================================================================

    private static boolean isCrystalBase(BlockState state) {
        return state.is(Blocks.OBSIDIAN) || state.is(Blocks.BEDROCK);
    }

    private static Vec3 crystalCenter(BlockPos base) {
        return new Vec3(base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
    }

    private static boolean canPlaceBlockAt(BlockState state) {
        return state.isAir() || (state.canBeReplaced() && state.getFluidState().isEmpty());
    }

    /** The two blocks above a base are empty and nothing stands in them (the game's own check for a crystal). */
    private boolean crystalSpaceFree(BlockPos base) {
        if (!mc.level.isEmptyBlock(base.above())) return false;
        AABB box = column(base);
        return mc.level.getEntities((Entity) null, box, CrystalAura::inTheWay).isEmpty();
    }

    /** The two blocks above a base: what a crystal standing there would occupy. */
    private static AABB column(BlockPos base) {
        return new AABB(base.getX(), base.getY() + 1, base.getZ(),
                base.getX() + 1, base.getY() + 3, base.getZ() + 1);
    }

    /** A body a crystal would end up inside; a dropped item in the column doesn't refuse a placement, so it's ignored. */
    private static boolean inTheWay(Entity e) {
        return (e instanceof LivingEntity || e instanceof EndCrystal) && !e.isSpectator();
    }

    /**
     * The same check with the opponent's body counted where the knockback is about to put it too. The client sees them
     * a tick or two late, so a column that looks free now can be the one they land in: placing there gets refused, and
     * the retry is time the hit doesn't have. The base being solid doesn't matter here; only the two blocks above it.
     */
    private boolean crystalSpaceFreeNow(BlockPos base) {
        AABB space = column(base);
        AABB theirs = targetSpace();
        return (theirs == null || !theirs.intersects(space)) && crystalSpaceFree(base);
    }

    /**
     * Whether the only thing in the crystal's column is the hit's opponent, on their way out of it. A knock-up carries
     * them out of the column within a few ticks; until then it reads as occupied, and dropping the spot for it threw
     * away the base the obsidian had just gone down on. The spot is held and the crystal clicked the tick the column
     * is clear. A body coming back down into it, anything else in it, or a hit that isn't lifting them is not a wait.
     */
    private boolean leaveRoom(BlockPos base) {
        LivingEntity t = target;
        if (t == null || blockedTicks >= LIFT_WAIT || liftSpeed(t) <= 0.05) return false;
        if (!mc.level.isEmptyBlock(base.above())) return false; // a block, not a body: waiting won't clear it
        AABB space = column(base);
        // the same horizon the spot was chosen with, so a spot the search took can't be dropped on its own lock tick
        if (futureSpace(t, Math.max(1, predictTicks.intValue()) + 1).intersects(space)) return false; // they land in it
        for (Entity e : mc.level.getEntities((Entity) null, space, CrystalAura::inTheWay)) {
            if (e != t) return false; // somebody else, or something left behind: waiting won't clear it
        }
        blockedTicks++; // so a body that never clears can't hold the spot for the whole window
        return true;
    }

    /** The opponent's body where it will be in {@code ticks} ticks, moved rather than swept: "will they be out by then". */
    private AABB futureSpace(LivingEntity t, int ticks) {
        Vec3 offset = carryOf(t, ticks);
        return t.getBoundingBox().move(offset.x, offset.y, offset.z);
    }

    /**
     * The snapshot check: the two blocks above a base are air, no body other than {@code except} is in them, and a box
     * that isn't an entity's yet (the opponent where they're about to be) isn't either.
     */
    private boolean columnFree(BlockPos base, List<Entity> nearby, AABB sweep, Entity except) {
        if (!mc.level.isEmptyBlock(base.above())) return false;
        AABB box = column(base);
        if (sweep != null && sweep.intersects(box)) return false;
        for (int i = 0, n = nearby.size(); i < n; i++) {
            Entity e = nearby.get(i);
            if (e != except && inTheWay(e) && e.getBoundingBox().intersects(box)) return false;
        }
        return true;
    }

    /**
     * The column a hit's spot is chosen against. While the opponent is being knocked up their own body is left out of
     * it - that body is the thing about to leave - but only there and then: every tick of the path they are about to
     * take has to keep clear of the column too. A column they will be carried into or land in is one the click would
     * refuse a tick later, which costs the turn the plan was made for; the current body is checked again at the click
     * ({@link #crystalSpaceFreeNow}) and held for ({@link #leaveRoom}).
     */
    private boolean columnFreeFor(LivingEntity t, BlockPos base, List<Entity> nearby, AABB sweep, int horizon) {
        // only a hit that is actually lifting them gets the exemption: knockback resistance, or a hit that never
        // leaves the ground, would otherwise spend a turn on a column their body is going to stay in
        if (!knockup(t) || liftSpeed(t) <= 0.05) return columnFree(base, nearby, sweep, null);
        AABB space = column(base);
        for (int i = 1; i <= horizon; i++) {
            if (futureSpace(t, i).intersects(space)) return false; // in it on the way, or in it when they land
        }
        return columnFree(base, nearby, null, t); // and nobody else in it, and the blocks above it air
    }

    /** Whether a block can be placed at {@code pos} against one of its neighbours; stops at the first that works. */
    private boolean hasSupport(BlockPos pos) {
        for (Direction side : DIRECTIONS) {
            BlockState state = mc.level.getBlockState(pos.relative(side));
            if (state.isAir() || state.canBeReplaced() || !state.getFluidState().isEmpty() || AnchorSequence.isClickable(state)) continue;
            return true;
        }
        return false;
    }

    /** Whether a block goes inside a living thing or a crystal: the one answer to "can a block go here". */
    private static boolean blocked(BlockPos pos, List<Entity> nearby) {
        return blocked(pos, nearby, null);
    }

    /** As above, with a box that isn't an entity's yet (the opponent where the knockback is taking them) counted too. */
    private static boolean blocked(BlockPos pos, List<Entity> nearby, AABB extra) {
        AABB box = new AABB(pos);
        if (extra != null && extra.intersects(box)) return true;
        for (int i = 0, n = nearby.size(); i < n; i++) {
            Entity e = nearby.get(i);
            if (inTheWay(e) && e.getBoundingBox().intersects(box)) return true;
        }
        return false;
    }

    private EndCrystal findCrystalOn(BlockPos base) {
        if (base == null) return null;
        BlockPos above = base.above();
        AABB box = new AABB(above.getX(), above.getY(), above.getZ(), above.getX() + 1, above.getY() + 2, above.getZ() + 1);
        for (Entity e : mc.level.getEntities((Entity) null, box, e -> e instanceof EndCrystal && e.isAlive())) return (EndCrystal) e;
        return null;
    }

    /**
     * The spot search's own rule, asked of the level, so a spot that was picked can never then be refused here: a
     * dropped item or an arrow lying in the spot does not stop a block, and the block right beside the opponent stays
     * placeable.
     */
    private boolean blockedByEntity(BlockPos pos) {
        return blocked(pos, mc.level.getEntities((Entity) null, new AABB(pos), Entity::isAlive));
    }

    /**
     * The opponent's body as it will be while a block and the crystal on it go down: their box swept by the knockback
     * and the lift the client hasn't seen yet. Null with no target.
     */
    private AABB targetSpace() {
        LivingEntity t = target;
        return t == null ? null : sweptSpace(t, Math.max(1, predictTicks.intValue()) + 1);
    }

    /** The opponent's box swept by the predicted carry over {@code ticks}: the space a placement has to stay out of. */
    private AABB sweptSpace(LivingEntity t, int ticks) {
        Vec3 offset = carryOf(t, ticks);
        return t.getBoundingBox().expandTowards(offset.x, Math.max(0, offset.y), offset.z);
    }

    /**
     * Where the knockback is carrying the opponent, as an offset {@code ticks} ticks from now. On the tick of the hit
     * the client hasn't seen it yet, so until the lift shows up the direction is away from us (where a hit sends them)
     * at the speed a hit gives, walked with the game's own air drag, exactly as the drop rule walks it; after that,
     * what they're actually doing. Placement space only: a crystal's blast needs the lift, not the carry.
     */
    private Vec3 carryOf(LivingEntity t, int ticks) {
        double vx = t.getX() - t.xo, vz = t.getZ() - t.zo;
        if (knockup(t) && t.getY() - t.yo <= 0.05) {
            double dx = t.getX() - mc.player.getX(), dz = t.getZ() - mc.player.getZ();
            double len = Math.hypot(dx, dz);
            if (len > 1e-3) {
                vx = dx / len * KNOCKBACK_CARRY;
                vz = dz / len * KNOCKBACK_CARRY;
            }
        }
        double x = 0, z = 0;
        for (int i = 0; i < ticks; i++) {
            vx *= 0.91;
            vz *= 0.91;
            x += vx;
            z += vz;
        }
        return new Vec3(x, predictedRise(t, ticks), z);
    }

    /** Whether the opponent's body is about to be inside this block, so a placement there would be refused. */
    private boolean blockedByTarget(BlockPos pos) {
        AABB theirs = targetSpace();
        return theirs != null && theirs.intersects(new AABB(pos));
    }

    /** Solid neighbours to place obsidian against, nearest the eye first, skipping blocks whose right-click does something else. */
    private List<Direction> supportSides(BlockPos pos) {
        Vec3 eyes = mc.player.getEyePosition();
        List<Direction> out = new ArrayList<>();
        for (Direction side : DIRECTIONS) {
            BlockState state = mc.level.getBlockState(pos.relative(side));
            if (state.isAir() || state.canBeReplaced() || !state.getFluidState().isEmpty() || AnchorSequence.isClickable(state)) continue;
            out.add(side);
        }
        out.sort(Comparator.comparingDouble(d -> eyes.distanceToSqr(Vec3.atCenterOf(pos.relative(d)))));
        return out;
    }

    private static <T> void trim(Set<T> set, int max) {
        var it = set.iterator();
        while (set.size() > max && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    // =====================================================================================================
    // Render
    // =====================================================================================================

    @Override
    public void onRenderWorld(WorldRender ctx) {
        if (stage == Stage.IDLE || base == null) return;
        if (visuals()) drawVisuals(ctx);
        if (!showTarget.get()) return;
        int c = stage == Stage.OBSIDIAN ? obsidianColor.get() : baseColor.get();
        Gizmos.cuboid(new AABB(base), GizmoStyle.strokeAndFill(c, 2f, (0x30 << 24) | (c & 0xFFFFFF))).setAlwaysOnTop();
    }

    /** Where the crystal sits on the locked spot (its hitbox is 2 wide and 2 high, standing on the block). */
    private net.minecraft.world.phys.Vec3 crystalBoxCenter() {
        return new net.minecraft.world.phys.Vec3(base.getX() + 0.5, base.getY() + 2, base.getZ() + 0.5);
    }

    /** The cosmetic extras: the spot, the crystal on it, its blast radius, the obsidian it's placing and the opponent. */
    private void drawVisuals(WorldRender ctx) {
        if (stage == Stage.OBSIDIAN) {
            dev.erebus.client.render.Visuals.glowBox(new AABB(base), 0xFF818CF8, 1.6f, 0x70);
            dev.erebus.client.render.Visuals.brackets(new AABB(base).inflate(0.06), 0xFFA5B4FC, 2.2f);
            dev.erebus.client.render.Visuals.arc(ctx.tracerStart(), net.minecraft.world.phys.Vec3.atCenterOf(base), 0.3, 0xCCA5B4FC, 1.5f);
            return;
        }
        int c = 0xFFC084FC;
        net.minecraft.world.phys.Vec3 cc = crystalBoxCenter();
        dev.erebus.client.render.Visuals.brackets(new AABB(base).inflate(0.06), c, 2.2f);
        dev.erebus.client.render.Visuals.brackets(new AABB(cc.x - 1, cc.y - 1, cc.z - 1, cc.x + 1, cc.y + 1, cc.z + 1), 0xAAE9D5FF, 1.6f);
        // a slow spin around the crystal, and its blast (power 6)
        double a = dev.erebus.client.render.Visuals.time() * 2.4;
        for (int i = 0; i < 3; i++) {
            double ang = a + i * Math.PI * 2 / 3;
            Gizmos.point(cc.add(Math.cos(ang) * 0.9, Math.sin(a * 1.7 + i) * 0.35, Math.sin(ang) * 0.9), c, 7f).setAlwaysOnTop();
        }
        dev.erebus.client.render.Visuals.ring(cc.add(0, -0.95, 0), 0.9, dev.erebus.client.render.Visuals.fade(c, 0.8f), 1.5f, 24);
        dev.erebus.client.render.Visuals.sphere(cc, 6, dev.erebus.client.render.Visuals.alpha(0xFFFF5A3C, 0x50), 1.1f);
        dev.erebus.client.render.Visuals.ripple(cc.add(0, -0.95, 0), 6, 0xFFFF5A3C, 1.6f, 1.2, 0);
        if (target != null && target.isAlive()) {
            net.minecraft.world.phys.Vec3 lerp = target.getPosition(ctx.partialTick()).subtract(target.position());
            AABB tb = target.getBoundingBox().move(lerp.x, lerp.y, lerp.z);
            dev.erebus.client.render.Visuals.brackets(tb.inflate(0.12), 0xFFFF4D6D, 2.2f);
            dev.erebus.client.render.Visuals.arc(cc, tb.getCenter(), 0.8, 0xFFFF4D6D, 1.5f);
        }
    }

    @Override
    public void onRenderOverlay(dev.erebus.client.gui.Ui ui) {
        if (!visuals() || stage == Stage.IDLE || base == null || mc.options.hideGui) return;
        if (stage == Stage.OBSIDIAN) {
            dev.erebus.client.render.Visuals.label(ui, net.minecraft.world.phys.Vec3.atCenterOf(base).add(0, 0.9, 0),
                    dev.erebus.client.render.font.Icon.PLUS, "Obsidian", "for a better spot", 0xFFA5B4FC);
            return;
        }
        String dmg = visualLabel != null ? visualLabel : "";
        dev.erebus.client.render.Visuals.label(ui, crystalBoxCenter().add(0, 1.1, 0), dev.erebus.client.render.font.Icon.TARGET,
                target != null ? target.getName().getString() : "Crystal", dmg, 0xFFC084FC);
    }

    @Override
    public String suffix() {
        // while idle the status is the point: "no spot on the hit: too much self damage" is what tells a user why
        // nothing moved, and the name of the opponent it could not help would hide it
        if (stage == Stage.IDLE && info != null) return info;
        return target != null ? target.getName().getString() : info; // why it's idle when there's no one
    }
}
