package dev.erebus.client.module.combat;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.CursorLock;
import dev.erebus.client.input.HotbarUse;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.input.PlayerActs;
import dev.erebus.client.input.SlotGuard;
import dev.erebus.client.mixin.ContainerScreenAccess;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.legacy.LegacyCombat;
import dev.erebus.client.module.combat.pot.BorrowedSlot;
import dev.erebus.client.module.combat.pot.PotMath;
import dev.erebus.client.module.movement.AntiVoid;
import dev.erebus.client.module.movement.BlockClutch;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.util.Hovered;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CartographyTableBlock;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DaylightDetectorBlock;
import net.minecraft.world.level.block.DragonEggBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.GrindstoneBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.LoomBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.StonecutterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import dev.erebus.client.util.Swings;

/**
 * Throws splash potions at your feet for you: Instant Health when your health drops to a threshold, and the buffs you
 * pick (Strength, Speed, Fire Resistance...) when they run out or are about to. Only splash potions are used.
 *
 * <p>On the modern side it does nothing of its own while a player is attacking you: a player's hit on you in the last
 * five seconds, a player swinging at you in reach, one drawing a bow, crossbow or trident at you, or one near you with a
 * crystal in hand, stops everything. A go already under way stops at once and gives your use key, slot and view back.
 * The second a potion takes is worth less than the hit it draws. On the legacy (1.8) side pot PvP is fought under
 * pressure: the module keeps healing and buffing while a player hits or swings at you, and still refuses an inventory
 * refill that would leave you open.
 *
 * <p>Everything is real input, the way you would do it by hand: the camera is turned down by simulated mouse movement,
 * the potion's hotbar slot picked with its number key, each potion thrown with a use click, and then the slot and the
 * view go back to where they were. A potion that isn't in the hotbar is brought there from the inventory first: the
 * inventory key, the cursor moved over the potion, the hotbar key for a free slot, the inventory key again. With no
 * slot
 * free, it borrows the one whose item you use least (never a weapon) and puts that item back afterwards. Every
 * pause is a Gaussian draw inside a range you set, the camera's aim gets Gaussian noise, and each decision to act can
 * be left to a chance roll.
 *
 * <p>Vanilla facts this relies on (1.21.11): a splash potion thrown looking straight down flies straight down
 * (Projectile.shootFromRotation tilts only the vertical part by the item's -20°), the server throws it with the
 * rotation the use packet carries (ServerGamePacketListenerImpl.handleUseItem), and a potion that breaks at your feet
 * gives the full effect (see {@link PotMath}). Splash potions have no item cooldown, so several can be thrown in a
 * row. A use click on a block that reacts to clicks (a chest, a door, a respawn anchor) uses the block instead of
 * throwing, unless you sneak (MultiPlayerGameMode.performUseItemOn), so over such a block the sneak key is held for
 * the throw.
 */
public final class AutoPot extends Module {
    /** A kind of potion the module looks after: Instant Health, or one buff effect. */
    private record Kind(String name, Holder<MobEffect> effect, BoolSetting on) {
        boolean heal() {
            return effect == MobEffects.INSTANT_HEALTH;
        }
    }

    private enum Phase { IDLE, OPENING, MOVING, PRESS, NEXT_MOVE, CLOSING, SWITCH, AIM, GAP, RETURN }

    // ---- settings
    private final BoolSetting heal;
    private final NumberSetting health;
    private final NumberSetting healthJitter;
    private final BoolSetting absorption;
    private final NumberSetting healTo;
    private final NumberSetting maxPotions;
    private final NumberSetting healChance;
    private final NumberSetting takeOver;
    private final BoolSetting buffs;
    private final List<Kind> buffKinds = new ArrayList<>();
    private final NumberSetting refreshAt;
    private final NumberSetting refreshJitter;
    private final NumberSetting buffChance;
    private final BoolSetting buffsTogether;
    private final BoolSetting withHits;
    private final BoolSetting onlyNearPlayers;
    private final NumberSetting playerRange;
    private final BoolSetting sideEffects;
    private final BoolSetting onlyOnGround;
    private final BoolSetting interrupt;
    private final RangeSetting reaction;
    private final RangeSetting switchPause;
    private final RangeSetting throwGap;
    private final RangeSetting returnPause;
    private final RangeSetting cooldown;
    private final RangeSetting recheck;
    private final NumberSetting pitch;
    private final NumberSetting aimJitter;
    private final NumberSetting throwFrom;
    private final RangeSetting turnSpeed;
    private final RangeSetting returnSpeed;
    private final BoolSetting lookBack;
    private final BoolSetting backToThem;
    private final BoolSetting swapBack;
    private final BoolSetting sneakOverBlocks;
    private final ModeSetting refill;
    private final NumberSetting refillSlot;
    private final BoolSetting borrow;
    private final BoolSetting safeOpen;
    private final NumberSetting safeRange;
    private final RangeSetting openPause;
    private final RangeSetting cursorTime;
    private final RangeSetting closePause;

    private final Kind healKind;

    // ---- state
    private Phase phase = Phase.IDLE;
    private int wait;
    /** The potions still to throw in this go, in order. */
    private final List<Kind> queue = new ArrayList<>();
    /** Inventory moves still to make, each {inventory index, hotbar slot}. */
    private final List<int[]> moves = new ArrayList<>();
    private int[] move;
    private int originalSlot = -1;
    /** The hands were taken from another module for this go, so the slot in them was that module's. */
    private boolean handsTaken;
    /** The hotbar slot this module picked last, so a swap back never undoes the player's own pick. */
    private int ourSlot = -1;
    private boolean turned;
    private float startYaw, startPitch;
    private float aimYaw, aimPitch;
    private int thrownThisGo;
    private int midGoRefills;
    /** When the current throw started waiting for the view (0 = not waiting). */
    private long aimSince;
    private boolean sneaking;
    private int sneakTicks;
    private boolean useHeldBack;
    /**
     * Whether this go may stop the player eating, drinking or blocking (Interrupt eating and blocking, or healing
     * below Take over): then the use key is let go even while an item is in use. Decided when the go is planned.
     */
    private boolean interruptUse;
    /** What the player does by hand meanwhile: their own slot pick ends a go. */
    private final PlayerActs.Watch hands = new PlayerActs.Watch();
    /** The player pressed a number key while the inventory was held: that slot is where they want to end up. */
    private boolean pickOwed;
    private boolean deferred;
    private boolean openedByUs;
    private int openTicks;
    private double[] from, to;
    private int steps, step, pressTries;
    private MouseSim.Profile turnProfile, backProfile;
    /** The tick the last slot pick was made: its number key is handled later this tick, before the throw's click. */
    private int pickTick = -1;
    /** The player in your crosshair when the camera went down, and the angles to them then, for the look back. */
    private Player backTo;
    private float backToYaw, backToPitch;
    /** The tick you last hit a player (see {@link #attacked}). */
    private static int lastHitTick = -1000;
    /** The tick a player last hit you (see {@link #playerAttacking}). */
    private int lastAttackedTick = -1000;
    /** The player those ticks belong to: a respawn makes a new one, whose tick count starts over. */
    private Player watchedPlayer;

    /** A need noticed, waiting out its reaction time; the time it may act; when a lost chance roll may be tried again. */
    private boolean pending;
    private long actAt;
    private long recheckAt;
    private long cooldownUntil;
    private long lastThrowAt;
    /** Health threshold for this episode, with its jitter; re-rolled after each go. */
    private double rolledHealth = -1;
    /** Per buff: the seconds-left threshold rolled for it, and when it may be thrown again (the effect takes a moment to arrive). */
    private final java.util.Map<Kind, Double> rolledRefresh = new java.util.HashMap<>();
    private final java.util.Map<Kind, Long> buffBackoff = new java.util.HashMap<>();
    private String why;

    public AutoPot() {
        super("Auto Pot", "Throws splash potions at your feet to heal you and keep your buffs up. Can also refill "
                + "your hotbar from your inventory.", Category.COMBAT);

        group("Healing");
        heal = add(new BoolSetting("Heal", "Throw Instant Health potions when health drops to the threshold.", true));
        health = add(new NumberSetting("Health", "Health threshold in half hearts (20 is full).", 10, 1, 39, 1)
                .visibleWhen(heal::get));
        healthJitter = add(new NumberSetting("Health jitter", "Random variation on the health threshold in half hearts.",
                1, 0, 6, 0.5)
                .visibleWhen(heal::get));
        absorption = add(new BoolSetting("Count absorption", "Include absorption hearts when checking health. Off: only real health counts.",
                false).visibleWhen(heal::get));
        healTo = add(new NumberSetting("Heal to", "Target health per heal in half hearts. Each potion counts as 4 or 8.", 18, 2, 40, 1)
                .visibleWhen(heal::get));
        maxPotions = add(new NumberSetting("Max per go", "Maximum healing potions thrown in one look down.", 2, 1, 5, 1)
                .visibleWhen(heal::get));
        healChance = add(new NumberSetting("Heal chance", "Chance to heal each time it is needed. Missed rolls retry after Recheck.",
                100, 1, 100, 1).unit("%").visibleWhen(heal::get));
        takeOver = add(new NumberSetting("Take over below", "Take over from other modules when your health is this "
                + "low. Never interrupts Auto Totem. 0 always waits.",
                6, 0, 20, 1).visibleWhen(heal::get));

        group("Buffs");
        buffs = add(new BoolSetting("Buffs", "Keep the selected splash potion buffs active.",
                true));
        buff("Strength", MobEffects.STRENGTH, true);
        buff("Speed", MobEffects.SPEED, true);
        buff("Fire Resistance", MobEffects.FIRE_RESISTANCE, true);
        buff("Regeneration", MobEffects.REGENERATION, false);
        buff("Resistance", MobEffects.RESISTANCE, false);
        buff("Jump Boost", MobEffects.JUMP_BOOST, false);
        buff("Invisibility", MobEffects.INVISIBILITY, false);
        buff("Night Vision", MobEffects.NIGHT_VISION, false);
        buff("Water Breathing", MobEffects.WATER_BREATHING, false);
        buff("Slow Falling", MobEffects.SLOW_FALLING, false);
        refreshAt = add(new NumberSetting("Refresh at", "Refresh a buff when this many seconds remain. 0 waits until it expires.",
                4, 0, 60, 1).unit(" s").visibleWhen(buffs::get));
        refreshJitter = add(new NumberSetting("Refresh jitter", "Random variation on refresh timing in seconds.",
                1, 0, 10, 0.5).unit(" s").visibleWhen(buffs::get));
        buffChance = add(new NumberSetting("Buff chance", "Chance to refresh each due buff. Missed rolls retry after Recheck.",
                100, 1, 100, 1).unit("%").visibleWhen(buffs::get));
        buffsTogether = add(new BoolSetting("Buffs together", "Also throw buffs due within 15 seconds in the same look down.",
                true).visibleWhen(buffs::get));
        withHits = add(new BoolSetting("Time with your hits", "Refresh your buffs right after a hit while your weapon "
                + "recharges. Buffs that ran out are thrown right away.",
                true).visibleWhen(() -> !LegacyMode.active()));
        onlyNearPlayers = add(new BoolSetting("Only near players", "Only refresh buffs while another player is nearby. "
                + "Healing is unaffected.", false).visibleWhen(buffs::get));
        playerRange = add(new NumberSetting("Player range", "Player detection distance in blocks.", 16, 4, 64, 1)
                .visibleWhen(() -> buffs.get() && onlyNearPlayers.get()));
        sideEffects = add(new BoolSetting("Allow side effects", "Allow potions with harmful side effects, such as Turtle "
                + "Master for Resistance.", false));

        group("When");
        onlyOnGround = add(new BoolSetting("Only on ground", "Only throw while standing on the ground.", false));
        interrupt = add(new BoolSetting("Interrupt eating and blocking", "Release use to interrupt eating, drinking, or "
                + "blocking when a potion is due.", false));
        reaction = add(new RangeSetting("Reaction", "Reaction time in milliseconds before starting to heal or buff.",
                90, 220, 0, 1000, 5).unit(" ms"));
        recheck = add(new RangeSetting("Recheck", "Delay after a missed chance roll before trying again, in milliseconds.",
                200, 600, 50, 3000, 10).unit(" ms"));
        cooldown = add(new RangeSetting("Cooldown", "Delay after each throw in milliseconds. Healing also waits for the "
                + "potion to land.", 250, 600, 0, 3000, 10).unit(" ms"));

        group("Throwing");
        switchPause = add(new RangeSetting("Switch pause", "Extra delay after selecting a potion slot before throwing, "
                + "in milliseconds.", 0, 40, 0, 500, 5).unit(" ms").formerDefault(1, 50, 110));
        throwGap = add(new RangeSetting("Throw gap", "Delay between potions in one go, in milliseconds.", 0, 50, 0, 600, 5)
                .unit(" ms").formerDefault(1, 60, 140));
        returnPause = add(new RangeSetting("Return pause", "Delay after the last throw before looking back, in milliseconds.",
                0, 50, 0, 800, 5).unit(" ms").formerDefault(1, 40, 120));
        sneakOverBlocks = add(new BoolSetting("Sneak over usable blocks", "Sneak when you're looking at something "
                + "like a chest, so you throw the potion instead of opening it.", true));

        group("Camera");
        pitch = add(new NumberSetting("Look down", "Pitch to look down to in degrees (90 is straight down).", 89, 60, 90, 0.5)
                .unit("°"));
        aimJitter = add(new NumberSetting("Aim jitter", "Random variation on the final pitch in degrees.", 1.5, 0, 6, 0.1)
                .unit("°"));
        throwFrom = add(new NumberSetting("Throw from", "Pitch at which to throw while still turning down. Lower is faster.",
                80, 45, 90, 0.5).unit("°"));
        turnSpeed = add(new RangeSetting("Turn speed", "Camera turn speed in degrees per second, from low to high end.",
                25, 800, 5, 3000, 5)
                .unit("°/s").logScale().legacyNumber());
        lookBack = add(new BoolSetting("Look back", "Turn back to your original view after throwing.", true));
        backToThem = add(new BoolSetting("Look back at them", "If a player was near your crosshair, look back at their current "
                + "position.", true)
                .visibleWhen(lookBack::get));
        returnSpeed = add(new RangeSetting("Return speed", "Camera turn speed when looking back, in degrees per second.",
                25, 650, 5, 3000, 5).unit("°/s")
                .logScale().legacyNumber().visibleWhen(lookBack::get));
        swapBack = add(new BoolSetting("Swap back", "Return to your previous hotbar slot afterwards.", true));

        group("Refill");
        refill = add(new ModeSetting("Refill", "When needed: take a potion from your inventory when you need it. Keep "
                + "stocked: keep your hotbar full. Off: only use what's in your hotbar.", "When needed",
                "When needed", "Keep stocked", "Off"));
        refillSlot = add(new NumberSetting("Refill slot", "Hotbar slot (1-9) to restock into. 0 uses your empty slots.",
                0, 0, 9, 1)
                .visibleWhen(() -> !refill.is("Off")));
        borrow = add(new BoolSetting("Borrow a slot", "If your hotbar is full, swap out the item you use the least for "
                + "a potion, then put it back afterwards. Never swaps out a weapon.", true)
                .visibleWhen(() -> !refill.is("Off")));
        safeOpen = add(new BoolSetting("Safe refill", "Only open the inventory when no other player is near and you were not "
                + "hit recently.", true).visibleWhen(() -> !refill.is("Off")));
        safeRange = add(new NumberSetting("Safe distance", "Minimum distance from other players before opening the inventory.",
                20, 4, 64, 1).unit(" blocks").visibleWhen(() -> !refill.is("Off") && safeOpen.get()));
        openPause = add(new RangeSetting("Open pause", "Delay after opening the inventory before moving the cursor, in milliseconds.",
                30, 90, 0, 500, 5).unit(" ms").visibleWhen(() -> !refill.is("Off")));
        cursorTime = add(new RangeSetting("Cursor time", "Time for the cursor to reach each potion, in milliseconds.",
                60, 130, 0, 500, 5).unit(" ms").visibleWhen(() -> !refill.is("Off")));
        closePause = add(new RangeSetting("Close pause", "Delay before closing the inventory after moving potions, in milliseconds.",
                40, 110, 0, 500, 5).unit(" ms").visibleWhen(() -> !refill.is("Off")));

        healKind = new Kind("Healing", MobEffects.INSTANT_HEALTH, heal);
        advanced("Health jitter", "Count absorption", "Max per go", "Heal chance", "Take over below", "Refresh at",
                "Refresh jitter", "Buff chance", "Buffs together", "Time with your hits", "Player range", "Recheck",
                "Cooldown", "Switch pause", "Throw gap", "Return pause", "Sneak over usable blocks", "Look down",
                "Aim jitter", "Throw from", "Look back at them", "Return speed", "Borrow a slot", "Safe distance",
                "Open pause", "Cursor time", "Close pause");
    }

    private void buff(String name, Holder<MobEffect> effect, boolean def) {
        BoolSetting on = add(new BoolSetting(name, "Keep " + name + " active with splash potions.", def).visibleWhen(buffs::get));
        buffKinds.add(new Kind(name, effect, on));
    }

    // =====================================================================================================
    // Lifecycle
    // =====================================================================================================

    @Override
    protected void onEnable() {
        phase = Phase.IDLE;
        pending = false;
        rolledHealth = -1;
        rolledRefresh.clear();
        buffBackoff.clear();
        cooldownUntil = 0;
        why = null;
        ourSlot = -1;
        backTo = null;
        hands.reset();
        // the last hit is kept across a toggle: enabling in a fight still counts it (see playerAttacking)
    }

    @Override
    protected void onDisable() {
        if (phase != Phase.IDLE) finish(true);
        InputLock.release(this);
    }

    @Override
    public String suffix() {
        if (mc.player == null) return null;
        int n = count(healKind);
        String s = n + (n == 1 ? " pot" : " pots");
        return why != null ? s + " · " + why : s;
    }

    // =====================================================================================================
    // Each tick
    // =====================================================================================================


    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            if (phase != Phase.IDLE) finish(false);
            pending = false;
            lentSlot = -1;
            return;
        }
        hands.poll();
        if (lentSlot >= 0 && !openedByUs && mc.gui.screen() instanceof AbstractContainerScreen<?>) lentTouched = true;
        if (mc.player.isDeadOrDying()) {
            if (phase != Phase.IDLE) finish(false);
            pending = false;
            deferred = false;
            lentSlot = -1; // what you carried is on the ground
            return;
        }
        if (phase != Phase.IDLE && InputLock.lost(this)) { // another module took the hands: it handles slot and view now
            abandon();
            return;
        }
        if (phase != Phase.IDLE && mc.gui.screen() == null && hands.picked()) {
            // the player reached for something else (a pearl, their sword): their pick stands, and it isn't undone by
            // the swap back or by the next potion. Their key is only handled later this tick, so the slot held now
            // still looks like ours
            originalSlot = -1;
            finish(true);
            cooldownUntil = Math.max(cooldownUntil, System.currentTimeMillis() + PICK_PAUSE);
            why = "you switched slots";
            return;
        }
        boolean attacked = playerAttacking();
        if (attacked && !LegacyCombat.potsUnderPressure(LegacyMode.active())) {
            // in a modern fight the potion is rarely worth the second the camera spends at your feet: stop everything,
            // and stop a go already under way before it touches the slot, the use key or the view again. On the 1.8
            // side pot PvP happens under pressure, so the go keeps going; safeToOpen still refuses an unsafe refill.
            if (phase != Phase.IDLE) finish(true);
            pending = false;
            deferred = false;
            why = "player attacking";
            return;
        }
        if (backTo != null && phase == Phase.IDLE) followBack();
        if (phase != Phase.IDLE && openedByUs && !safeToOpen()) {
            // someone came near or a hit landed while the inventory was open: a screen is the one thing that stops
            // your movement and attacks, so close it now instead of finishing the move
            why = "refill unsafe";
            finish(true);
            return;
        }
        switch (phase) {
            case IDLE -> idle();
            case OPENING -> opening();
            case MOVING -> moving();
            case PRESS -> press();
            case NEXT_MOVE -> nextMove();
            case CLOSING -> closing();
            case SWITCH -> switchSlot();
            case AIM -> aim();
            case GAP -> gap();
            case RETURN -> back();
        }
    }

    // ---- deciding

    /** The full slot this go borrows, or -1. */
    private int borrowed = -1;
    /** The slot whose item is in the inventory for now, or -1; where that item is, and what it is. */
    private int lentSlot = -1;
    private int lentInv;
    private Item lentItem;
    /** You opened a container since: what is in the slot now may be your own choice. */
    private boolean lentTouched;
    private int lentTries;
    /** This go only puts the borrowed slot's item back. */
    private boolean givingBack;

    /** How long the hands stay the player's after they pick a slot of their own mid-go (ms). */
    private static final long PICK_PAUSE = 1000;
    /** How far below the feet a thrown potion still finds ground near enough to splash you (blocks). */
    private static final double GROUND_BELOW = 6;

    /** Why a potion thrown at your feet now would break too far from you to work, or null. */
    private static String wasted() {
        if (mc.player.isFallFlying()) return "gliding";
        if (mc.player.onGround()) return null;
        var below = mc.player.getBoundingBox().expandTowards(0, -GROUND_BELOW, 0);
        return mc.level.noCollision(mc.player, below) ? "nothing below" : null;
    }

    private void idle() {
        why = null;
        if (deferred) { // the hands were taken a tick early to stop another module's queued click (see below)
            deferred = false;
            if (!InputLock.lost(this)) startGo(); // unless someone (Auto Totem) took them in between
            return;
        }
        if (mc.player.isCreative() || mc.player.isSpectator()) {
            pending = false;
            return;
        }
        long now = System.currentTimeMillis();
        if (mc.gui.screen() != null) return;
        if (lentSlot >= 0 && giveBackItem(now)) return;
        if (now < cooldownUntil || now < recheckAt) return;
        boolean healNeed = healNeeded();
        List<Kind> due = dueBuffs(0);
        boolean wantStock = !healNeed && due.isEmpty() && refill.is("Keep stocked") && !stockMoves().isEmpty();
        boolean stock = wantStock && safeToOpen();
        if (wantStock && !stock) why = "refill unsafe";
        if (!healNeed && due.isEmpty() && !stock) {
            pending = false;
            return;
        }
        if (onlyOnGround.get() && !mc.player.onGround() && !stock) {
            why = "in the air";
            return;
        }
        String wasted = stock ? null : wasted();
        if (wasted != null) {
            why = wasted;
            return;
        }
        boolean urgent = healNeed && takeOver.get() > 0 && hp() <= takeOver.get();
        String work = PlayerActs.work();
        if (work != null && !urgent) { // it takes the camera and the slot: not off a block half mined, or a bridge edge
            why = work;
            return;
        }
        if (!pending) { // just noticed: roll the chance, then wait out a reaction time
            double chance = healNeed ? healChance.get() : stock ? 100 : buffChance.get();
            if (ThreadLocalRandom.current().nextDouble() * 100 >= chance) {
                recheckAt = now + Math.round(gaussMs(recheck));
                why = "chance";
                return;
            }
            pending = true;
            actAt = now + Math.round(gaussMs(reaction));
        }
        if (now < actAt && !urgent) return;
        if (!healNeed && !stock && waitForHit(due)) {
            why = "after your hit";
            return;
        }
        if (mc.player.isUsingItem() && (stock || !(interrupt.get() || urgent))) { // stocking up never interrupts
            why = "using an item";
            return;
        }
        interruptUse = !stock && (interrupt.get() || urgent); // also for the deferred start a tick later
        // the hands: a free set is claimed; at low health they're taken from anyone but Auto Totem or a block clutch
        handsTaken = InputLock.heldByOther(this);
        if (InputLock.tryClaim(this)) {
            if (clickQueued()) {
                // a press queued earlier this tick (a swap back, or the player's click): let it be handled first
                InputLock.release(this);
                return;
            }
        } else {
            Object holder = InputLock.holder();
            if (!urgent || holder instanceof AutoTotem || holder instanceof BlockClutch
                    || holder instanceof AntiVoid || holder instanceof AutoPearlCatch) {
                why = "waiting for " + InputLock.holderName();
                return;
            }
            // the holder ran its tick before this one and may have queued a click already: a slot change now would
            // change what that click uses. Take the hands now, so it sees them lost on its next tick, and act a tick later.
            InputLock.take(this);
            if (clickQueued()) {
                deferred = true;
                return;
            }
        }
        startGo();
    }

    /** Plans this go: which potions to throw, which to bring from the inventory first; then starts on it. */
    private void startGo() {
        pending = false;
        queue.clear();
        moves.clear();
        boolean healing = healNeeded();
        if (healing) {
            // what the hotbar really holds: a stronger potion in the inventory can't be counted for a throw from here
            ItemStack best = bestStack(healKind, 0, 9);
            if (best == null) best = bestStack(healKind, 9, 36);
            if (best != null) {
                int each = PotMath.heal(amplifier(best, healKind), 1.0);
                double h = hp();
                int n = PotMath.potionsToReach(h, Math.max(healTo.get(), h), each, maxPotions.intValue());
                for (int i = 0; i < n; i++) queue.add(healKind);
            }
        }
        // buffs that are due now; when anything goes anyway, also those due soon, so they share this look down
        List<Kind> dueNow = dueBuffs(0);
        boolean going = !queue.isEmpty() || !dueNow.isEmpty();
        for (Kind k : going && buffsTogether.get() ? dueBuffs(15) : dueNow) queue.add(k);
        // A heal the hotbar can do goes out before any screen: opening the inventory takes your movement and your
        // attacks away, so it never delays a potion that is already in hand. It waits for a safe moment in any case.
        boolean hotbarHeal = count(healKind, 0, 9) > 0;
        boolean safe = safeToOpen();
        boolean canRefill = safe && !(healing && hotbarHeal);
        boolean hotbarBuff = queue.stream().anyMatch(k -> !k.heal() && count(k, 0, 9) > 0);
        if (healing && !hotbarHeal && !canRefill && !hotbarBuff) {
            why = "no healing in hotbar";
            InputLock.release(this);
            recheckAt = System.currentTimeMillis() + 500;
            return;
        }
        // what has to come from the inventory: more of a kind than the hotbar holds
        List<Integer> targets = freeHotbarSlots();
        borrowed = -1;
        java.util.Set<Integer> takenInv = new java.util.HashSet<>();
        java.util.Map<Kind, Integer> wanted = new java.util.LinkedHashMap<>();
        for (Kind k : queue) wanted.merge(k, 1, Integer::sum);
        List<Kind> dropped = new ArrayList<>();
        for (var e : wanted.entrySet()) {
            Kind k = e.getKey();
            int missing = e.getValue() - count(k, 0, 9);
            for (int i = 0; i < missing; i++) {
                int inv = refill.is("Off") || !canRefill ? -1 : bestSlot(k, 9, 36, takenInv);
                if (inv < 0) {
                    if (refill.is("Off") || !canRefill) continue; // throw what the hotbar holds; no refill this go
                    dropped.add(k);
                    continue;
                }
                takenInv.add(inv);
                // no room now: it's brought in mid-go, into the slot an earlier throw empties (see switchSlot)
                if (!targets.isEmpty()) moves.add(new int[]{inv, targets.remove(0)});
                // a full hotbar without this kind: one slot is borrowed, and any more come in through it mid-go
                else if (borrowed < 0 && count(k, 0, 9) == 0 && (borrowed = borrowSlot()) >= 0) {
                    moves.add(new int[]{inv, borrowed});
                }
            }
        }
        for (Kind k : dropped) queue.remove(k);
        if (queue.isEmpty() && moves.isEmpty() && refill.is("Keep stocked") && canRefill) moves.addAll(stockMoves());
        boolean hotbarThrow = queue.stream().anyMatch(k -> count(k, 0, 9) > 0);
        if (!hotbarThrow && moves.isEmpty()) {
            why = !safe ? "refill unsafe" : "none in hotbar";
            InputLock.release(this);
            recheckAt = System.currentTimeMillis() + 1000;
            return;
        }
        noteSlots();
        turned = false;
        thrownThisGo = 0;
        midGoRefills = 0;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double vary = 1 + Math.max(-0.25, Math.min(0.25, r.nextGaussian() * 0.1));
        // the go varies the top speed, but never outside the two ends it was given, so a narrow band stays a band
        float turnTop = (float) Math.min(turnSpeed.high(), Math.max(turnSpeed.low(), turnSpeed.high() * vary));
        float backTop = (float) Math.min(returnSpeed.high(), Math.max(returnSpeed.low(), returnSpeed.high() * vary));
        turnProfile = new MouseSim.Profile(turnTop, turnSpeed.lowFloat(), EASE, 0.1f, 0f, 0f, 1e9f);
        backProfile = new MouseSim.Profile(backTop, returnSpeed.lowFloat(), EASE, 0.1f, 0f, 0f, 1e9f);
        holdBackUse();
        if (!moves.isEmpty()) openInventory();
        else beginSwitch();
    }

    /** The slot to come back to after this go; none picked by us yet. */
    private void noteSlots() {
        originalSlot = InputSim.slotToGiveBack(handsTaken);
        handsTaken = false;
        ourSlot = -1;
        pickOwed = false;
    }

    /**
     * How quickly the turns close in: twice the usual. The throw goes out about 9° short of the turn's end, and at the
     * usual rate those last degrees before it crawl. In a test (two potions, with the pick made as the turn starts),
     * the first throw went 4 ticks after the go began instead of 8 to 10, and the view was back 6 to 7 ticks after the
     * last throw instead of 8.
     */
    private static final float EASE = 28f;

    /**
     * Time with your hits: whether a buff-only go waits for your next hit. Only while you're trading hits (you hit a
     * player in the last 2 seconds, and not in the last 3 ticks), and only while every buff it would throw is still
     * running: one that has run out goes at once. Your weapon recharges for half a second or more after a hit, so a
     * look down then costs no hit. (The slot switch restarts the recharge, but from a hit just made, little is lost.)
     */
    private boolean waitForHit(List<Kind> due) {
        if (LegacyMode.active() || !withHits.get() || due.isEmpty()) return false;
        int since = mc.player.tickCount - lastHitTick;
        if (since <= 3 || since > 40) return false;
        for (Kind k : due) {
            MobEffectInstance fx = mc.player.getEffect(k.effect());
            if (fx == null) return false;
        }
        return true;
    }

    /** Called when the game has sent an attack: your hits on players are what Time with your hits waits for. */
    public static void attacked(Player player, net.minecraft.world.entity.Entity target) {
        if (player == mc.player && target instanceof Player) lastHitTick = player.tickCount;
    }

    /**
     * Whether a player is attacking you: one hit you in the last five seconds, one is swinging at you within melee
     * reach, one is drawing a bow, crossbow or trident at you, or one near enough to set off a crystal has one in
     * hand. A hit counts from your own hurt animation, since the client is not told who hurt it by
     * {@code getLastHurtByMob}: only the damage source comes with the hurt.
     */
    private boolean playerAttacking() {
        if (mc.player != watchedPlayer) { // a respawn makes a new player, whose tick count starts over
            watchedPlayer = mc.player;
            lastAttackedTick = -1000;
        }
        if (mc.player.hurtTime > 0 && hurtByPlayer()) lastAttackedTick = mc.player.tickCount;
        if (PotMath.recentlyAttacked(mc.player.tickCount, lastAttackedTick)) return true;
        for (Player p : mc.level.players()) {
            if (p == mc.player || !p.isAlive() || p.isSpectator()) continue;
            double distance = p.distanceTo(mc.player);
            if (distance > PotMath.AIM_RANGE) continue;
            Vec3 toMe = mc.player.getEyePosition().subtract(p.getEyePosition());
            double facing = toMe.lengthSqr() < 1e-9 ? 1 : p.getViewVector(1f).dot(toMe.normalize());
            if (PotMath.swingingAtYou(distance, Swings.ticks(p), facing)) return true;
            if (p.isUsingItem() && aimed(p.getUseItem()) && PotMath.drawingAtYou(distance, facing)) return true;
            boolean crystal = !LegacyMode.active()
                    && (p.getMainHandItem().is(Items.END_CRYSTAL) || p.getOffhandItem().is(Items.END_CRYSTAL));
            if (crystal && PotMath.crystalAtYou(distance, facing)) return true;
        }
        return false;
    }

    /** Whether this is aimed by drawing or charging it: a bow, a crossbow or a trident. */
    private static boolean aimed(ItemStack s) {
        return s.getItem() instanceof BowItem || s.getItem() instanceof CrossbowItem || s.is(Items.TRIDENT);
    }

    /** Whether your last damage came from a player, by their hand or from what they shot. */
    private static boolean hurtByPlayer() {
        DamageSource src = mc.player.getLastDamageSource();
        if (src == null) return false;
        return src.getEntity() instanceof Player p && p != mc.player || src.getDirectEntity() instanceof Player;
    }

    /** Whether healing is due: on, below the (jittered) threshold, and the last potion has landed and shown. */
    private boolean healNeeded() {
        if (!heal.get() || LegacyHeal.handles()) return false; // Auto Heal picks the moment on the 1.8 side
        if (rolledHealth < 0) rolledHealth = health.get() + ThreadLocalRandom.current().nextGaussian() * healthJitter.get();
        double threshold = Math.max(1, Math.min(health.max, rolledHealth));
        if (hp() > threshold) return false;
        return !ownPotionInFlight() && System.currentTimeMillis() - lastThrowAt > 400;
    }

    /** Buffs due within {@code aheadSeconds} more than their refresh point, that a splash potion is around for. */
    private List<Kind> dueBuffs(double aheadSeconds) {
        List<Kind> out = new ArrayList<>();
        if (!buffs.get()) return out;
        if (onlyNearPlayers.get() && !playerNear()) return out;
        long now = System.currentTimeMillis();
        for (Kind k : buffKinds) {
            if (!k.on().get() || now < buffBackoff.getOrDefault(k, 0L)) continue;
            double at = rolledRefresh.computeIfAbsent(k, x -> rollRefresh());
            MobEffectInstance fx = mc.player.getEffect(k.effect());
            int left = fx == null ? -1 : fx.getDuration();
            if (!PotMath.due(left, fx != null && fx.isInfiniteDuration(), at + aheadSeconds)) continue;
            if (count(k) == 0) continue; // nothing to throw: not a need
            out.add(k);
        }
        return out;
    }

    private double rollRefresh() {
        return Math.max(0, refreshAt.get() + ThreadLocalRandom.current().nextGaussian() * refreshJitter.get());
    }

    private boolean playerNear() {
        double r = playerRange.get();
        for (Player p : mc.level.players()) if (p != mc.player && p.isAlive() && p.distanceTo(mc.player) <= r) return true;
        return false;
    }

    /**
     * Whether the inventory can be opened without handing the fight over: on the ground, no other player within Safe
     * distance, and not hit in the last three seconds. A screen stops your movement and your attacks, so a refill in a
     * fight costs more than the potion is worth.
     */
    private boolean safeToOpen() {
        if (!safeOpen.get()) return true;
        if (!mc.player.onGround() || mc.player.isPassenger()) return false;
        double r = safeRange.get();
        for (Player p : mc.level.players()) {
            if (p == mc.player || !p.isAlive() || p.isSpectator()) continue;
            if (p.distanceToSqr(mc.player) <= r * r) return false;
        }
        if (mc.player.hurtTime > 0) return false;
        return !PotMath.recentlyAttacked(mc.player.tickCount, lastAttackedTick, 60);
    }

    /** Keep stocked: one potion of each kind in use brought into the hotbar, if there's one in the inventory and room for it. */
    private List<int[]> stockMoves() {
        List<int[]> out = new ArrayList<>();
        List<Integer> targets = freeHotbarSlots();
        if (targets.isEmpty()) return out;
        List<Kind> kinds = new ArrayList<>();
        if (heal.get()) kinds.add(healKind);
        if (buffs.get()) for (Kind k : buffKinds) if (k.on().get()) kinds.add(k);
        for (Kind k : kinds) {
            if (targets.isEmpty()) break;
            if (count(k, 0, 9) > 0) continue;
            int inv = bestSlot(k, 9, 36, java.util.Set.of());
            if (inv >= 0) out.add(new int[]{inv, targets.remove(0)});
        }
        return out;
    }

    /**
     * Hotbar slots a potion may be brought into: the Refill slot first if one is set (unless it already holds a potion
     * this module throws), then the empty ones.
     */
    private List<Integer> freeHotbarSlots() {
        List<Integer> out = new ArrayList<>();
        int fixed = refillSlot.intValue() - 1;
        if (fixed >= 0 && kindOf(mc.player.getInventory().getItem(fixed)) == null) out.add(fixed);
        for (int i = 0; i < 9; i++) if (i != fixed && mc.player.getInventory().getItem(i).isEmpty()) out.add(i);
        return out;
    }

    /**
     * The full hotbar slot a potion may take the place of for a moment, or -1: the one whose item you use least
     * ({@link HotbarUse}), never a weapon and never a potion this module throws. Only one is out at a time.
     */
    private int borrowSlot() {
        if (!borrow.get() || lentSlot >= 0) return -1;
        List<BorrowedSlot.Offer> offers = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (s.isEmpty() || weapon(s) || kindOf(s) != null) continue;
            // a spare totem is never held, so it always looks unused, and low health is when you want it: it goes last
            double use = s.is(Items.TOTEM_OF_UNDYING) ? Double.MAX_VALUE : HotbarUse.of(s);
            offers.add(new BorrowedSlot.Offer(i, use, i == InputSim.selectedSlot(), lifeline(s)));
        }
        return BorrowedSlot.pick(offers);
    }

    private static boolean weapon(ItemStack s) {
        return Targets.weapon(s) || s.getItem() instanceof BowItem || s.getItem() instanceof CrossbowItem;
    }

    private static boolean lifeline(ItemStack s) {
        return s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE)
                || s.is(Items.ENDER_PEARL);
    }

    /** How long after the last throw a borrowed slot's item goes back (ms): any second heal is decided by then. */
    private static final long GIVE_BACK_AFTER = 700;
    /** Tries at putting a borrowed slot's item back before it's left in the inventory. */
    private static final int GIVE_BACK_TRIES = 5;

    /**
     * Puts the item a potion took the place of back into its slot, once nothing is left to throw and the inventory is
     * safe to open. Returns whether it started. Forgets it when the item isn't where it was put any more, or when
     * you've filled the slot yourself.
     */
    private boolean giveBackItem(long now) {
        ItemStack there = mc.player.getInventory().getItem(lentSlot);
        boolean yours = lentTouched && !there.isEmpty() && kindOf(there) == null;
        if (there.is(lentItem) || yours || !mc.player.getInventory().getItem(lentInv).is(lentItem)
                || lentTries >= GIVE_BACK_TRIES) {
            lentSlot = -1;
            return false;
        }
        if (now - lastThrowAt < GIVE_BACK_AFTER || healNeeded() || !dueBuffs(0).isEmpty() || !safeToOpen()
                || mc.player.isUsingItem() || PlayerActs.work() != null || !InputLock.tryClaim(this)) return false;
        if (clickQueued()) {
            InputLock.release(this);
            return false;
        }
        lentTries++;
        queue.clear();
        moves.clear();
        moves.add(new int[]{lentInv, lentSlot});
        givingBack = true;
        noteSlots();
        openInventory();
        return true;
    }

    // ---- the inventory: bring potions into the hotbar

    /** The player's slot input goes back to them; a number key they pressed meanwhile is where to switch back to. */
    private void letGoOfSlots() {
        int pick = SlotGuard.release(this);
        if (pick >= 0) {
            originalSlot = pick;
            // the slot held now isn't the player's choice any more, whoever picked it: their key is. A go that only
            // stocked up throws nothing and picks no slot, and would otherwise drop the key they pressed
            ourSlot = InputSim.selectedSlot();
            pickOwed = true;
        }
    }

    private void openInventory() {
        if (!safeToOpen()) { // a screen stops your movement: never open it in a fight, whatever asked
            why = "refill unsafe";
            finish(true);
            return;
        }
        if (!InputSim.click(mc.options.keyInventory)) {
            why = "inventory key unbound";
            finish(true);
            return;
        }
        openedByUs = true;
        openTicks = 0;
        phase = Phase.OPENING;
        wait = Math.max(1, ticks(openPause));
        SlotGuard.take(this); // the player's number keys and clicks would act on the slot the cursor is over
    }

    private void opening() {
        if (mc.gui.screen() instanceof InventoryScreen) {
            if (--wait > 0) return;
            move = moves.remove(0);
            startMove();
        } else if (++openTicks > 10) { // it never opened
            finish(true);
        }
    }

    private void startMove() {
        double[] at = slotCenter(move[0]);
        if (at == null) {
            phase = Phase.CLOSING;
            wait = 1;
            return;
        }
        CursorLock.take(this); // the cursor is ours until the press: a twitch of the mouse can't drag it off the potion
        from = InputSim.cursorGui();
        to = new double[]{at[0] + clamp(gauss() * 2.5, 5), at[1] + clamp(gauss() * 2.5, 5)};
        steps = Math.max(1, ticks(cursorTime));
        step = 0;
        pressTries = 0;
        phase = Phase.MOVING;
    }

    private void moving() {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?>) || !carriedEmpty()) {
            phase = Phase.CLOSING;
            wait = 1;
            return;
        }
        step++;
        double t = Math.min(1, (double) step / steps);
        double e = t * t * (3 - 2 * t); // eased, like a hand
        double wob = t < 1 ? 1.5 : 0;
        InputSim.moveCursorGui(from[0] + (to[0] - from[0]) * e + gauss() * wob, from[1] + (to[1] - from[1]) * e + gauss() * wob);
        if (step >= steps) phase = Phase.PRESS; // the screen picks up the hovered slot on its next frame
    }

    private void press() {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen) || !carriedEmpty()) {
            phase = Phase.CLOSING;
            wait = 1;
            return;
        }
        Slot hovered = Hovered.slot(screen);
        ItemStack there = hovered == null ? ItemStack.EMPTY : hovered.getItem();
        // still the slot picked, still a splash potion we throw: items can move while the inventory is open
        if (hovered == null || hovered.container != mc.player.getInventory() || hovered.getContainerSlot() != move[0]
                || !(givingBack ? there.is(lentItem) : kindOf(there) != null)) {
            if (++pressTries > 3) {
                phase = Phase.CLOSING;
                wait = 1;
                return;
            }
            double[] at = slotCenter(move[0]);
            if (at != null) InputSim.moveCursorGui(at[0], at[1]);
            return;
        }
        // the target must still be free (or the set Refill slot, or the borrowed one), or the press would swap in
        // something else
        ItemStack target = mc.player.getInventory().getItem(move[1]);
        boolean lending = !target.isEmpty() && move[1] == borrowed && !weapon(target);
        if (!target.isEmpty() && move[1] != refillSlot.intValue() - 1 && !lending && !givingBack) {
            phase = Phase.CLOSING;
            wait = 1;
            return;
        }
        KeyMapping key = mc.options.keyHotbarSlots[move[1]];
        if (!InputSim.pressInScreen(key)) {
            why = "hotbar keys unbound";
            finish(true); // no key, no move: don't keep the inventory open for one that can never press
            return;
        }
        if (lending) { // the press puts it where the potion was: that is where it comes back from
            lentSlot = move[1];
            lentInv = move[0];
            lentItem = target.getItem();
            lentTouched = false;
            lentTries = 0;
            borrowed = -1;
        }
        ourSlot = move[1];
        CursorLock.release(this);
        phase = Phase.NEXT_MOVE;
        wait = Math.max(1, ticks(throwGap));
    }

    private void nextMove() {
        if (--wait > 0) return;
        if (!moves.isEmpty() && mc.gui.screen() instanceof InventoryScreen) {
            move = moves.remove(0);
            startMove();
            return;
        }
        phase = Phase.CLOSING;
        wait = Math.max(1, ticks(closePause));
    }

    private void closing() {
        if (--wait > 0 && mc.gui.screen() instanceof InventoryScreen) return;
        if (openedByUs && mc.gui.screen() instanceof InventoryScreen) {
            InputSim.closeScreen();
            KeyMapping.setAll(); // pick up the keys you're still holding (a screen lets go of them all)
        }
        openedByUs = false;
        CursorLock.release(this);
        letGoOfSlots();
        moves.clear();
        holdBackUse(); // setAll put the use key back down if it's held: keep it up for the throws
        if (queue.isEmpty()) {
            finish(true);
            return;
        }
        beginSwitch();
    }

    // ---- throwing

    private void beginSwitch() {
        phase = Phase.SWITCH;
        wait = 0;
    }

    private void switchSlot() {
        if (mc.gui.screen() != null) { // a key can't go in now, and a click would fire when it closes
            finish(true);
            return;
        }
        if (queue.isEmpty()) {
            startReturn();
            return;
        }
        Kind k = queue.get(0);
        if (matches(mc.player.getMainHandItem(), k)) {
            wait = 0;
            phase = Phase.AIM;
            aim();
            return;
        }
        int slot = bestSlot(k, 0, 9, java.util.Set.of());
        if (slot < 0) {
            // none left in the hotbar: bring one from the inventory now, into a slot that's free by now (the one the
            // last throw emptied, say), then carry on from there with the camera still down
            int inv = refill.is("Off") ? -1 : bestSlot(k, 9, 36, java.util.Set.of());
            List<Integer> free = freeHotbarSlots();
            int into = inv < 0 ? -1 : !free.isEmpty() ? free.get(0) : (borrowed = borrowSlot());
            if (into >= 0 && midGoRefills++ < 4 && safeToOpen()) {
                moves.add(new int[]{inv, into});
                openInventory();
                return;
            }
            queue.remove(0); // none anywhere (or nowhere to put it): skip it
            return;
        }
        InputSim.selectSlot(slot);
        ourSlot = slot;
        pickTick = mc.player.tickCount;
        // the camera starts down in this same tick: the pick and the turn overlap. The game sends the selected slot
        // before every use (MultiPlayerGameMode.useItem -> ensureHasSentCarriedItem), and handles the number key
        // before the use click (Minecraft.handleKeybinds), so the throw may even go in this tick
        wait = ticks(switchPause);
        phase = Phase.AIM;
        aim();
    }

    /** The potion in hand by the time this tick's click is handled: a number key pressed this tick is handled first. */
    private ItemStack inHand() {
        if (pickTick == mc.player.tickCount && ourSlot >= 0) return mc.player.getInventory().getItem(ourSlot);
        return mc.player.getMainHandItem();
    }

    private void aim() {
        if (mc.gui.screen() != null) {
            finish(true);
            return;
        }
        holdBackUse();
        if (!turned) {
            startYaw = mc.player.getYRot();
            startPitch = mc.player.getXRot();
            ThreadLocalRandom r = ThreadLocalRandom.current();
            aimYaw = startYaw + (float) (r.nextGaussian() * aimJitter.get());
            aimPitch = (float) Math.min(90, pitch.get() + r.nextGaussian() * aimJitter.get() * 0.6 - Math.abs(r.nextGaussian()) * 0.3);
            turned = true;
            noteBackTo();
        }
        if (aimSince == 0) aimSince = System.currentTimeMillis();
        MouseSim.aim(aimYaw, aimPitch, turnProfile, true);
        if (System.currentTimeMillis() - aimSince > 2000) { // never got to throw: don't hold the camera down
            why = "couldn't throw";
            finish(true);
            return;
        }
        if (mc.player.isUsingItem()) return; // the release of the use key ends it this tick
        Kind k = queue.isEmpty() ? null : queue.get(0);
        if (k == null || !matches(inHand(), k)) {
            beginSwitch();
            return;
        }
        if (wait > 0) { // the Switch pause, run while the camera turns
            wait--;
            return;
        }
        float from = Math.min(throwFrom.floatValue(), aimPitch - 0.5f);
        if (!PotMath.lowEnough(mc.player.getXRot(), from)) return;
        // the pick the click is resolved against is this tick's, made after our turn: sample it now, not last tick's
        HitResult hit = Crosshair.current();
        if (hit != null && hit.getType() == HitResult.Type.ENTITY) { // a click would use the entity: look past it
            if (!MouseSim.settled()) return; // wait for the turn before adding another offset, or it spirals
            aimYaw += (ThreadLocalRandom.current().nextBoolean() ? 1 : -1) * 35f;
            return;
        }
        if (hit instanceof BlockHitResult bh && bh.getType() == HitResult.Type.BLOCK && clickable(mc.level.getBlockState(bh.getBlockPos()))) {
            if (!sneakOverBlocks.get()) { // a click would use the block, and the camera shouldn't stay down waiting
                why = "usable block below";
                finish(true);
                return;
            }
            boolean shifted = mc.player.isShiftKeyDown();
            if (!sneaking && !shifted) {
                InputSim.sneak(true);
                sneaking = true;
                sneakTicks = 0;
                return;
            }
            // the client sees our sneak after this tick's movement, the server with the next tick's input: click after both
            if (sneaking && (!shifted || ++sneakTicks < 2)) return;
        }
        if (!InputSim.use()) {
            why = "use key unbound";
            finish(true);
            return;
        }
        queue.remove(0);
        thrownThisGo++;
        lastThrowAt = System.currentTimeMillis();
        if (!k.heal()) {
            buffBackoff.put(k, lastThrowAt + 1500);
            rolledRefresh.put(k, rollRefresh());
        }
        aimSince = 0;
        phase = queue.isEmpty() ? Phase.RETURN : Phase.GAP;
        wait = queue.isEmpty() ? Math.max(1, ticks(returnPause)) : Math.max(1, ticks(throwGap));
    }

    private void gap() {
        MouseSim.aim(aimYaw, aimPitch, turnProfile, true); // keep the camera down between throws
        holdBackUse();
        if (--wait > 0) return;
        beginSwitch();
        switchSlot(); // the next potion's pick and throw can go in this tick
    }

    private void startReturn() {
        phase = Phase.RETURN;
        wait = Math.max(1, ticks(returnPause));
    }

    private void back() {
        if (turned) MouseSim.aim(aimYaw, aimPitch, turnProfile, true);
        if (--wait > 0) return;
        finish(true);
    }

    /** Done (or stopped): sneak and use key back as the player holds them, slot and view back, the hands let go. */
    private void finish(boolean giveBack) {
        if (sneaking) {
            InputSim.sneak(InputSim.sneakHeldPhysically());
            sneaking = false;
        }
        if (openedByUs && mc.gui.screen() instanceof InventoryScreen) {
            InputSim.closeScreen();
            KeyMapping.setAll();
        }
        openedByUs = false;
        CursorLock.release(this);
        letGoOfSlots();
        if (giveBack && mc.player != null) {
            // only from a slot this module picked (or held while the player's key was kept back), never the player's
            // own later pick; a number key the player pressed in the inventory is theirs, so it goes in even with Swap
            // back off, as the inventory guard promises
            if ((swapBack.get() || pickOwed) && originalSlot >= 0 && ourSlot >= 0 && InputSim.selectedSlot() == ourSlot
                    && InputSim.selectedSlot() != originalSlot && mc.gui.screen() == null) {
                InputSim.selectSlot(originalSlot);
            }
            if (turned) {
                if (lookBack.get()) {
                    float[] v = backView();
                    MouseSim.returnTo(v[0], v[1], backProfile, 0, this);
                } else {
                    backTo = null;
                    if (MouseSim.aimingAt(aimYaw, aimPitch)) MouseSim.stop();
                }
            }
        } else {
            backTo = null;
            if (turned && MouseSim.aimingAt(aimYaw, aimPitch)) MouseSim.stop();
        }
        restoreUse();
        if (thrownThisGo > 0) rolledHealth = -1; // a new threshold for the next time
        queue.clear();
        moves.clear();
        turned = false;
        aimSince = 0;
        originalSlot = -1;
        ourSlot = -1;
        pickOwed = false;
        borrowed = -1;
        givingBack = false;
        interruptUse = false;
        thrownThisGo = 0;
        phase = Phase.IDLE;
        cooldownUntil = System.currentTimeMillis() + Math.round(gaussMs(cooldown));
        InputLock.release(this);
    }

    /**
     * Look back at them: the player nearest your crosshair (within 10°, 12 blocks) as the camera starts down, and the
     * angles to them then. The look back adds how far they have moved across your view since, so you come back onto
     * them rather than onto the empty spot they left.
     */
    private void noteBackTo() {
        backTo = null;
        if (!backToThem.get()) return;
        double best = 10;
        for (Player p : mc.level.players()) {
            if (p == mc.player || !p.isAlive() || p.isSpectator() || p.distanceTo(mc.player) > 12) continue;
            double a = Targets.angleTo(p);
            if (a < best) {
                best = a;
                backTo = p;
            }
        }
        if (backTo == null) return;
        float[] at = anglesTo(backTo);
        backToYaw = at[0];
        backToPitch = at[1];
    }

    /** Whether the player the look back is for can still be followed. */
    private boolean backToValid() {
        return backTo != null && backTo.isAlive() && !backTo.isRemoved() && backTo.distanceTo(mc.player) <= 16;
    }

    /** Where the look back goes: where you looked, moved by how far they have moved across your view since. */
    private float[] backView() {
        if (!backToValid()) {
            backTo = null;
            return new float[]{startYaw, startPitch};
        }
        float[] at = anglesTo(backTo);
        return new float[]{startYaw + Mth.wrapDegrees(at[0] - backToYaw), Math.clamp(startPitch + at[1] - backToPitch, -90f, 90f)};
    }

    /** While our look back runs, it keeps following them; it ends the way any look back does, or with your own mouse. */
    private void followBack() {
        // gone mid-turn (dead, out of sight): the look back carries on to where they were last, not to the old view
        if (mc.player == null || !MouseSim.returningFor(this) || !backToValid()) {
            backTo = null;
            return;
        }
        float[] v = backView();
        MouseSim.returnTo(v[0], v[1], backProfile, 0, this);
    }

    /** Yaw and pitch from your eyes to the middle of their box. */
    private float[] anglesTo(Player p) {
        var eye = mc.player.getEyePosition();
        var c = p.getBoundingBox().getCenter();
        double dx = c.x - eye.x, dy = c.y - eye.y, dz = c.z - eye.z;
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) -(Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG);
        return new float[]{yaw, pitch};
    }

    /** The hands were taken by another module mid-go: drop everything without touching slot or view. */
    private void abandon() {
        finish(false);
    }

    /**
     * Keeps the use key up while this module throws: held (to block with a shield, or eat), the game would use whatever
     * is in hand every four ticks on its own, a potion included. It goes back to the player's real key state after.
     */
    private void holdBackUse() {
        // while you're eating or blocking the use key IS the item use: putting it up cancels the shield or the eat
        // (MC Minecraft.java:1983-1985). That is what Interrupt eating and blocking (or healing below Take over) asks
        // for; any other go leaves it alone and waits for you to stop
        if (mc.player != null && mc.player.isUsingItem() && !interruptUse) return;
        if (mc.options.keyUse.isDown()) {
            InputSim.setKey(mc.options.keyUse, false);
            useHeldBack = true;
        }
    }

    private void restoreUse() {
        if (!useHeldBack) return;
        useHeldBack = false;
        InputSim.handBack(mc.options.keyUse);
    }

    // =====================================================================================================
    // Potions
    // =====================================================================================================

    /** The kind this module would throw this stack as (healing first), or null: only splash potions count. */
    private Kind kindOf(ItemStack s) {
        if (!s.is(Items.SPLASH_POTION)) return null;
        if (heal.get() && matches(s, healKind)) return healKind;
        if (buffs.get()) for (Kind k : buffKinds) if (k.on().get() && matches(s, k)) return k;
        return null;
    }

    /** Whether a stack is a splash potion with this kind's effect (and nothing harmful, unless that's allowed). */
    private boolean matches(ItemStack s, Kind k) {
        if (!s.is(Items.SPLASH_POTION)) return false;
        PotionContents c = s.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        boolean has = false;
        for (MobEffectInstance fx : c.getAllEffects()) {
            if (fx.is(k.effect())) has = true;
            else if (fx.getEffect().value().getCategory() == MobEffectCategory.HARMFUL && !sideEffects.get()) return false;
        }
        return has;
    }

    /** The amplifier of this kind's effect in a stack (0 = level I). */
    private static int amplifier(ItemStack s, Kind k) {
        PotionContents c = s.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        int best = 0;
        for (MobEffectInstance fx : c.getAllEffects()) if (fx.is(k.effect())) best = Math.max(best, fx.getAmplifier());
        return best;
    }

    /** How strong a stack is for this kind: amplifier first, then duration. */
    private static long strength(ItemStack s, Kind k) {
        PotionContents c = s.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        long best = -1;
        for (MobEffectInstance fx : c.getAllEffects()) {
            if (fx.is(k.effect())) best = Math.max(best, fx.getAmplifier() * 1_000_000L + Math.min(fx.getDuration(), 999_999));
        }
        return best;
    }

    /** Inventory index in [from, to) of the strongest potion of this kind, skipping {@code skip}, or -1. */
    private int bestSlot(Kind k, int from, int to, java.util.Set<Integer> skip) {
        int best = -1;
        long bestStrength = -1;
        for (int i = from; i < to; i++) {
            if (skip.contains(i)) continue;
            ItemStack s = mc.player.getInventory().getItem(i);
            if (!matches(s, k)) continue;
            long st = strength(s, k);
            if (st > bestStrength) {
                bestStrength = st;
                best = i;
            }
        }
        return best;
    }

    private ItemStack bestStack(Kind k, int from, int to) {
        int i = bestSlot(k, from, to, java.util.Set.of());
        return i < 0 ? null : mc.player.getInventory().getItem(i);
    }

    /** Potions of this kind in [from, to) of the inventory (a potion stack can hold more than one with some servers' rules). */
    private int count(Kind k, int from, int to) {
        int n = 0;
        for (int i = from; i < to; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (matches(s, k)) n += s.getCount();
        }
        return n;
    }

    private int count(Kind k) {
        return count(k, 0, 36);
    }

    /** One of your own splash potions still in the air nearby: its effect hasn't shown yet. */
    private boolean ownPotionInFlight() {
        var box = mc.player.getBoundingBox().inflate(8);
        return !mc.level.getEntitiesOfClass(ThrownSplashPotion.class, box, p -> p.getOwner() == mc.player).isEmpty();
    }

    private double hp() {
        return mc.player.getHealth() + (absorption.get() ? mc.player.getAbsorptionAmount() : 0);
    }

    /**
     * Whether a use click on this block would use the block instead of the item in hand: anything with a block entity
     * (chests, furnaces, signs, beds, shulkers...) and the common blocks that react to a click without one.
     */
    public static boolean clickable(BlockState s) {
        if (s.hasBlockEntity()) return true;
        if (s.is(BlockTags.DOORS) || s.is(BlockTags.TRAPDOORS) || s.is(BlockTags.FENCE_GATES) || s.is(BlockTags.BUTTONS)
                || s.is(BlockTags.CANDLES) || s.is(BlockTags.CANDLE_CAKES)) {
            return true;
        }
        var b = s.getBlock();
        return b instanceof LeverBlock || b instanceof RepeaterBlock || b instanceof NoteBlock || b instanceof RespawnAnchorBlock
                || b instanceof CakeBlock || b instanceof CraftingTableBlock || b instanceof AnvilBlock || b instanceof GrindstoneBlock
                || b instanceof StonecutterBlock || b instanceof LoomBlock || b instanceof CartographyTableBlock
                || b instanceof AbstractCauldronBlock || b instanceof ComposterBlock || b instanceof FlowerPotBlock
                || b instanceof DragonEggBlock || b instanceof ComparatorBlock || b instanceof DaylightDetectorBlock;
    }

    // =====================================================================================================
    // Input helpers
    // =====================================================================================================

    /** Whether a use or attack press is queued for this tick and not handled yet. */
    private static boolean clickQueued() {
        return InputSim.clickOrSlotQueued();
    }

    private boolean carriedEmpty() {
        return mc.player.containerMenu.getCarried().isEmpty();
    }

    /** Screen position (GUI coordinates) of the middle of the slot holding inventory index {@code index}, or null. */
    private double[] slotCenter(int index) {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) return null;
        var acc = (ContainerScreenAccess) screen;
        for (Slot s : screen.getMenu().slots) {
            if (s.container == mc.player.getInventory() && s.getContainerSlot() == index) {
                return new double[]{acc.erebus$leftPos() + s.x + 8, acc.erebus$topPos() + s.y + 8};
            }
        }
        return null;
    }

    /** A Gaussian time in a range's milliseconds, with the client-wide sub-tick jitter on top. */
    private static double gaussMs(RangeSetting r) {
        return Jitter.ms(PotMath.gaussianIn(r.low(), r.high(), ThreadLocalRandom.current().nextGaussian()));
    }

    /** A Gaussian time in a range, as game ticks rounded at random. */
    private static int ticks(RangeSetting r) {
        return PotMath.ticks(gaussMs(r), ThreadLocalRandom.current().nextDouble());
    }

    private static double gauss() {
        return ThreadLocalRandom.current().nextGaussian();
    }

    private static double clamp(double v, double m) {
        return Math.max(-m, Math.min(m, v));
    }
}
