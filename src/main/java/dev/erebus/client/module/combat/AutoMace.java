package dev.erebus.client.module.combat;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.crystal.WeaponMath;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Smashes with a mace for you: while you are falling with someone in reach, it turns your view onto them, predicts
 * where they will be when the hit lands, and clicks attack for the smash, picking the mace out of your hotbar first.
 * The click is a real attack press, so the game sends its own hit; the turn is simulated mouse movement, through
 * your sensitivity and a speed limit, never a written rotation.
 *
 * <p>Any part of the opponent's hitbox is enough: the game's crosshair pick is what sends the attack, so the turn only
 * has to bring any of it under the crosshair, and the click goes out then. The gate is that pick exactly as the game
 * is about to make it this tick ({@code LocalPlayer.raycastHitResult} from the end of last tick, with the item in hand),
 * not the pick of the last rendered frame: falling two blocks a tick, the two are a block or more apart. The turn
 * starts as soon as you are airborne, so the crosshair is already on them when the fall is long enough to smash, and it
 * aims where the next tick's pick will look from (your eye after this tick's move) at where their box will be by then.
 * A spear in hand is the exception: its Lunge follows your aim, so the rise stays yours until you are falling.
 *
 * <p><b>The hands.</b> The mace is picked by its number key in the same input step as the attack click. The game
 * handles hotbar keys before the attack, and sends the slot before the attack packet; the server sets the slot at
 * once but only re-reads the held item's attack damage and resets its attack charge in the player's next tick. So the
 * smash goes out with the charge, the critical hit and the base damage of the item you were holding, and the fall
 * bonus, enchantments and Wind Burst of the mace. A charged sword makes a critical smash, where a mace taken out
 * mid-fall would still be recharging; a spear in hand also picks the target at its own longer reach, and the mace hit
 * that follows is inside the server's reach allowance. Swapping back straight after the hit lets that item recharge
 * for the next fall. With Swap on the hit off, the mace comes out early in the fall instead, for servers that patch
 * this.
 *
 * <p>The fall is what the game checks for a smash ({@code MaceItem.canSmashAttack}: more than 1.5 blocks and not
 * gliding), so the module waits for it and adds a configurable minimum on top. A smash hit resets your fall, and the
 * next one needs a new fall; a click that missed does not reset it, so it doesn't keep swinging while you drop. One
 * retry is allowed when the server never answered the swing (no health drop and no hurt flash), so a miss at speed
 * costs that swing and not the whole fall.
 *
 * <p>A critical hit needs a charged item and no sprint on the server's side. With Drop sprint on, the forward key is
 * let go for the one tick before a hit lines up, so the game's own sprint check ends the sprint and tells the server
 * before the attack goes out; the key comes back on the tick of the hit.
 *
 * <p>With a Wind Burst mace the smash throws you back up, which is the new drop the next smash needs. With Swap on the
 * hit, the slot goes back after every hit so your item recharges during the bounce; with it off, the mace stays in
 * hand across those bounces and the slot only comes back once you stand on the ground for a moment.
 *
 * <p><b>Elytra.</b> Gliding blocks the smash, so an elytra mace is a dive, the elytra off at the right moment, and the
 * hit before the ground. You fly the dive: while you are gliding the module never moves the camera. It works out from
 * your own fall (and from the ticks still spent gliding while the server answers) how soon the fall could bring the
 * target into reach, and takes the elytra off (one inventory click, a chestplate from your hotbar) when that is just
 * past your ping, so the server has you falling by the time the click goes out. It never clicks while the game still
 * thinks you are gliding. From the tick the glide ends it turns and hits like any other smash. {@code Re-equip} puts
 * the elytra back after the hit, so a Wind Burst bounce can be caught instead of falling without wings.
 */
public final class AutoMace extends Module {
    /** What the smash is doing at a time: RELEASE waits for the game to agree the glide has ended. */
    private enum Stage { IDLE, SWAPPED, HIT, BACK, RELEASE }

    /** Ticks the turn takes to reach full speed, and the fraction of it the first tick uses. */
    private static final int RAMP_TICKS = 4;
    private static final double START_PULL = 0.4;

    private final NumberSetting minFall;
    private final NumberSetting range;
    private final NumberSetting minCharge;
    private final BoolSetting dropSprint;
    private final BoolSetting autoSwitch;
    private final BoolSetting swapOnHit;
    private final BoolSetting swapBack;
    private final RangeSetting backDelay;
    private final BoolSetting mobs;
    // aim
    private final BoolSetting aim;
    private final NumberSetting aimRange;
    private final NumberSetting aimFov;
    private final RangeSetting turnSpeed;
    private final NumberSetting reaction;
    private final NumberSetting prediction;
    private final BoolSetting flickRelease;
    private final BoolSetting quickAim;
    // elytra
    private final BoolSetting elytra;
    private final BoolSetting autoUnequip;
    private final NumberSetting elytraRange;
    private final NumberSetting releaseEarly;
    private final BoolSetting reEquip;

    private Stage stage = Stage.IDLE;
    private LivingEntity target;
    /** The slot the player had, when the module swapped to the mace; -1 when it was already holding one. */
    private int originalSlot = -1;
    private int maceSlot = -1;
    /** Ticks left before putting the old slot back. */
    private int wait;
    /** A smash was sent during this fall: one is enough, unless the server never answered it, when one retry is allowed. */
    private boolean smashedThisFall;
    /** The target of the last swing, while the server has not said it landed yet; null when there is nothing to wait for. */
    private LivingEntity swungAt;
    /** Their health just before that swing: a drop is the server's own word that the hit landed. */
    private double swungHealth;
    /** Their hurt flash just before that swing, so a flash already running is not mistaken for this hit. */
    private int swungHurt;
    /** Ticks since that swing. */
    private int swingTicks;
    /** Swings sent this fall, so a run of misses can't become a stream of them. */
    private int swingTries;
    /** The mace is out on purpose between smashes (early swap or Wind Burst chain): the old slot is still owed back. */
    private boolean holding;
    /** This run is a Wind Burst chain (smash again on the next fall) rather than a single smash. */
    private boolean chain;
    /** Ticks the run has been over (standing on the ground) while holding: the mace goes back once it stays that way. */
    private int overTicks;
    /** Ticks spent in the current stage, for the ones that must not wait forever. */
    private int stageTicks;
    /** Ticks left for the server to end the glide after the chest swap. */
    private int releaseWait;
    /** Ticks left for the fall to become a smash once the glide has ended, so a bad release can't hold the hands. */
    private int smashWait;
    /** The hotbar slot the elytra was swapped into, while it is off; -1 when it is on. */
    private int elytraSlot = -1;
    /** The server never answered a chest swap: don't take the wings off again on the same glide. */
    private boolean releaseRefused;
    /** Why it isn't smashing right now (shown in the module list) or null. */
    private String why;
    /** The forward key was let go this tick to end the sprint before a hit: it is given back on the next one. */
    private boolean forwardDropped;
    /** Whether forward was the player's own key when it was let go, rather than held by a macro or another module. */
    private boolean forwardPhysical;
    /** Sprint drops this fall: a hit that doesn't line up after two of them is left to the player's sprint. */
    private int sprintDrops;
    /** Ticks the current drop has kept forward let go of. */
    private int dropTicks;
    /** Forward was let go of last tick, and may be kept that way this tick. */
    private boolean holdingDrop;
    /** The most ticks one drop keeps forward let go of while the hit is still a tick away. */
    private static final int DROP_TICKS = 4;
    /** The game's pick for this tick, worked out once and reused while the view has not moved. */
    private HitResult pick;
    private int pickTick = -1;
    private float pickYaw;
    private float pickPitch;

    // aim
    /** When the current target may be turned to: the reaction time after picking them. */
    private long aimFrom;
    /** The target the player flicked away from: not turned to again until the next fall. */
    private LivingEntity gaveUp;
    /** Whether the MouseSim turn running now is this module's. */
    private boolean turning;
    /** The view last asked for, so a turn this module owns can be told from another module's. */
    private float lastYaw;
    private float lastPitch;
    private boolean haveAim;
    /** Ticks the current turn has been running, for the smooth start: a hand speeds up into a turn, it doesn't jerk. */
    private int aimTicks;

    public AutoMace() {
        super("Auto Mace", "Swings the mace for you at the end of a fall: it turns your view onto someone in range, leads " +
                "their movement, and clicks attack for the smash with the mace picked from your hotbar first, then swaps back. " +
                "The turn is simulated mouse movement with a speed limit, a smooth ease in and out and an optional reaction " +
                "time, and it gives the camera back when you flick. With an elytra you fly the dive and it takes the wings off " +
                "for the hit. " +
                "It still never writes your rotation.", Category.COMBAT);
        group("Smash");
        minFall = add(new NumberSetting("Min fall", "Only smash after falling at least this far. The game's own smash needs more " +
                "than 1.5 blocks, and a hit resets your fall, so the next one needs a new drop. Higher is a stronger hit but a " +
                "harder one to line up.", 1.6, 1.6, 20, 0.1).unit(" blocks"));
        range = add(new NumberSetting("Range", "Only smash someone within this many blocks, eyes to the nearest point of their " +
                "hitbox. The game's own crosshair pick still limits the hit: 3 blocks with most items in hand, 4.5 with a " +
                "spear, whose pick the mace hit uses when it is swapped in on the hit.", 4.5, 1, 6, 0.1).unit(" blocks"));
        minCharge = add(new NumberSetting("Min charge", "Only hit once the item the hit is made with is at least this charged: " +
                "the one in your hand at the click (with Swap on the hit, the item you were holding, not the mace). The fall " +
                "bonus doesn't need a full bar: 0 hits at any charge. Above 90% also makes it a crit when you aren't " +
                "sprinting.", 0, 0, 100, 5).unit("%"));
        dropSprint = add(new BoolSetting("Drop sprint", "Let go of forward for the one tick before a hit lines up, so the " +
                "sprint ends before the attack and the smash is a critical hit (x1.5 on the whole hit, fall bonus included). " +
                "Forward comes back on the tick of the hit; holding sprint starts it again straight after.", true));

        group("Aim");
        aim = add(new BoolSetting("Aim", "Turn onto the target for you instead of waiting for your crosshair to be on them. " +
                "The turn is simulated mouse movement: a speed limit, a smooth ease in and out, an optional reaction time, " +
                "never a snap, and your own flick takes the camera back. Off: it only smashes what is already under your crosshair.", true));
        aimRange = add(new NumberSetting("Aim range", "Farthest it starts turning to someone in the air. Range still " +
                "decides whether the hit can land.", 8, 2, 24, 0.5).unit(" blocks").visibleWhen(aim::get));
        aimFov = add(new NumberSetting("Aim FOV", "Only someone whose hitbox is within this cone around your crosshair is " +
                "turned to (full angle), so a target you already aim at any part of still counts. Narrower never spins you " +
                "round like a turret.", 120, 20, 180, 5).unit("°").visibleWhen(aim::get));
        turnSpeed = add(new RangeSetting("Turn speed", "Fastest the turn moves, in degrees per second, at the high end, easing " +
                "down to the low end so it lands instead of snapping.", 30, 540, 5, 3000, 5).unit("°/s").logScale().legacyNumber()
                .visibleWhen(aim::get));
        reaction = add(new NumberSetting("Reaction", "How long after picking someone before the turn starts. Fast aim skips " +
                "it in the air, where the fall is too short for the pause.", 160, 0, 600, 10)
                .unit(" ms").visibleWhen(aim::get));
        prediction = add(new NumberSetting("Prediction", "The aim always looks from where your eyes will be at the next " +
                "tick to where their box will be by then. This leads the point further inside that box, by this many ticks of " +
                "how you are moving against each other, towards the edge they are moving to; it never goes past them, " +
                "because the game only sends an attack when its own crosshair pick is on them.", 1, 0, 4, 0.25)
                .unit(" ticks").visibleWhen(aim::get));
        flickRelease = add(new BoolSetting("Flick to release", "Moving the mouse quickly away from the target gives the camera " +
                "back for the rest of the fall.", true).visibleWhen(aim::get));
        quickAim = add(new BoolSetting("Fast aim", "While you are in the air, turn onto the target at full speed and skip the " +
                "Reaction pause, so the crosshair is on them when the fall is long enough to smash. It does not turn while you " +
                "are rising with a spear in hand, so a Lunge keeps your aim.", true).visibleWhen(aim::get));

        group("Hands");
        autoSwitch = add(new BoolSetting("Auto switch", "Pick a mace from the hotbar when you aren't holding one. Off: it only " +
                "smashes with the mace already in your hand.", true));
        swapOnHit = add(new BoolSetting("Swap on the hit", "Pick the mace with its number key in the same input step as the " +
                "attack click. The server only re-reads your held item's damage and attack charge on your next tick, so the " +
                "smash keeps the charge, crit and base damage of what you were holding (a charged sword: a critical smash) " +
                "with the mace's fall bonus and enchantments, and a spear's longer reach picks the target. Off: the mace " +
                "comes out early in the fall and charges in hand, for a server that patches this.", true)
                .visibleWhen(autoSwitch::get));
        swapBack = add(new BoolSetting("Swap back", "Go back to the slot you had after the smash. With Swap on the hit, that " +
                "item recharges during a Wind Burst bounce for the next smash.", true)
                .visibleWhen(autoSwitch::get));
        backDelay = add(new RangeSetting("Swap back after", "Ticks after the hit before swapping back: the wait is drawn " +
                "from this range for every hit, so it doesn't land on the same tick every time.", 2, 4, 1, 10, 1)
                .unit(" ticks").legacyExact().visibleWhen(() -> autoSwitch.get() && swapBack.get()));

        group("Elytra");
        elytra = add(new BoolSetting("Elytra mace", "While gliding, take the elytra off when the dive has brought the target " +
                "into reach, then smash after it. You fly the dive: this never turns the camera while you are gliding. A smash " +
                "can't land while gliding, so this is what an elytra mace is: dive, wings off, hit before the ground.", true));
        autoUnequip = add(new BoolSetting("Auto unequip", "Take the elytra off for you with one chest swap, a chestplate from " +
                "your hotbar, timed so the server has you falling before the click. Off: it leaves the wings on and aims the " +
                "smash once you end the glide yourself.", true).visibleWhen(elytra::get));
        elytraRange = add(new NumberSetting("Elytra range", "Farthest it will dive from. A dive covers a lot of ground, so " +
                "this is much longer than the melee aim range.", 40, 8, 128, 2).unit(" blocks").visibleWhen(elytra::get));
        releaseEarly = add(new NumberSetting("Release early", "Take the elytra off this many ticks sooner than the ping " +
                "suggests, for a server whose real lag is worse than the tab list says. At dive speed a tick is a few blocks.",
                1, 0, 8, 1).unit(" ticks").visibleWhen(() -> elytra.get() && autoUnequip.get()));
        reEquip = add(new BoolSetting("Re-equip", "Put the elytra back on after the hit, so a Wind Burst bounce doesn't leave " +
                "you falling without wings.", true).visibleWhen(elytra::get));

        group("Targets");
        mobs = add(new BoolSetting("Target mobs", "Hostile mobs count too (players always do).", false));
    }

    @Override
    public String modernOnly() {
        return "The mace is a 1.21 weapon: a 1.8 server has no smash attack.";
    }

    @Override
    public String warning() {
        if (mc.player == null) return null;
        if (mc.player.isSprinting() && !dropSprint.get()) {
            return "Sprinting: the smash still lands, but it won't crit. Let go of sprint before you fall, or turn on Drop sprint.";
        }
        return null;
    }

    @Override
    protected void onEnable() {
        reset();
        InputLock.release(this);
    }

    @Override
    protected void onDisable() {
        if (forwardDropped) giveForwardBack();
        if (mc.player != null) {
            reEquip();
            if (originalSlot >= 0 && swapBack.get() && InputSim.selectedSlot() == maceSlot) {
                InputSim.selectSlot(originalSlot); // switching off mid-run still gives the slot back
            }
        }
        releaseAim();
        reset();
        InputLock.release(this);
    }

    private void reset() {
        stage = Stage.IDLE;
        stageTicks = 0;
        target = null;
        originalSlot = -1;
        maceSlot = -1;
        wait = 0;
        smashedThisFall = false;
        holding = false;
        chain = false;
        overTicks = 0;
        releaseWait = 0;
        smashWait = 0;
        elytraSlot = -1;
        releaseRefused = false;
        why = null;
        gaveUp = null;
        aimFrom = 0;
        haveAim = false;
        aimTicks = 0;
        swungAt = null;
        swingTicks = 0;
        swingTries = 0;
        sprintDrops = 0;
        pick = null;
        pickTick = -1;
    }

    @Override
    public String suffix() {
        if (why != null) return why; // a reason (no mace, charge, out of reach) is the useful state
        if (target == null || !target.isAlive() || mc.player == null) return null;
        return String.format(Locale.ROOT, "%s · ~%.0f dmg", target.getName().getString(), damage());
    }

    @Override
    public void onPreTick() {
        // forward let go of last tick for a hit expected on this one: it comes back at the end of this pre-tick, before
        // the game reads the movement keys, unless the hit is still a tick away and the drop is held for one more
        boolean dropped = forwardDropped;
        forwardDropped = false;
        try {
            tickBody(dropped);
        } finally {
            if (dropped && !forwardDropped) giveForwardBack();
        }
    }

    private void tickBody(boolean dropped) {
        holdingDrop = dropped;
        if (mc.player == null || mc.level == null) {
            releaseAim();
            reset();
            InputLock.release(this);
            return;
        }
        stageTicks++;
        if (rising() && spearInHand()) releaseAim(); // a Lunge goes where you look: the rise is the player's with a spear out
        // A smash resets the fall: the next one needs a new drop. A missed click doesn't reset it, so this stays set
        // until checkSwing() finds the server never answered it. After a Wind Burst the new drop starts with the burst
        // throwing you up, which shows as upward motion: the client only clamps its fall distance (1.21.9+) instead of
        // zeroing it, so that has to count as a new fall too.
        if (mc.player.onGround() || mc.player.fallDistance <= 0.5 || mc.player.getDeltaMovement().y > 0) {
            smashedThisFall = false;
            gaveUp = null; // a new fall: a flick away in the last one doesn't carry over
            swungAt = null; // and its own swings, so a miss last time can't be counted against this one
            swingTries = 0;
            sprintDrops = 0;
        }
        if (!mc.player.isFallFlying()) releaseRefused = false; // a glide that ended is a fresh chance
        checkSwing(); // the server's word on the last swing, before anything new goes out
        switch (stage) {
            case IDLE -> idle();
            case SWAPPED -> swapped();
            case HIT -> hit();
            case BACK -> back();
            case RELEASE -> releasing();
        }
    }

    /** Waits for a fall and someone in range, then takes the mace and swings. */
    private void idle() {
        // a glide is the player's: another module turning the camera doesn't stand this one down, the chest swap does not need it
        if (!(mc.player.isFallFlying() ? freeForDive() : free())) return;
        if (elytraSlot >= 0) reEquip(); // retried until it works, on the ground too
        if (holding) {
            if (!maceStillOut()) {
                resetHands(); // the player picked another slot after the smash: nothing to give back
                return;
            }
            Player p = mc.player;
            if (p.isFallFlying() || p.getAbilities().flying || p.hasEffect(MobEffects.SLOW_FALLING)) {
                endHold(); // no smash can come from here: hand the slot back
                return;
            }
            overTicks = p.onGround() ? overTicks + 1 : 0;
            if (overTicks > holdTicks()) {
                endHold(); // the run is over: put the old slot back
                return;
            }
        }
        if (smashedThisFall) {
            why = null;
            releaseAim();
            return;
        }
        if (mc.player.isFallFlying()) {
            releaseAim(); // you fly the dive: the module keeps off the camera until the wings are off
            if (!elytra.get()) {
                why = "gliding";
                return;
            }
            // a scan, not a turn: with Aim off the player still gets the wings timed, they just fly it themselves
            LivingEntity t = chooseVisible(elytraRange.get());
            if (t == null) return; // nothing to take the wings off for; the dive is still yours
            setTarget(t);
            dive(t);
            return;
        }
        LivingEntity t = chooseTarget(aim.get() && mayAim() ? aimRange.get() : range.get());
        if (t == null) return;
        setTarget(t);
        if (!swapOnHit.get() && earlySwapWanted(t)) {
            swapEarly(); // the mace comes out early in the fall; the turn starts on this tick, not the next
            steer(t, prediction.get()); // the click waits for the swap, but the aim does not
            return;
        }
        boolean on = steer(t, prediction.get());
        boolean ready = smashReady();
        if (!(ready && on && canReach(t))) {
            // not this tick: if it lines up on the next one, end the sprint now so that hit is a crit
            if (dropSprint.get()) dropSprintBefore(t, holdingDrop);
            if (ready && on) why = "out of reach"; // the aim can be on them before they are close enough to hit
            return;
        }
        int mace = findMace();
        if (mace < 0) {
            why = autoSwitch.get() ? "no mace in hotbar" : "hold a mace";
            return;
        }
        boolean inHand = InputSim.selectedSlot() == mace;
        if (!inHand && !autoSwitch.get()) {
            why = "hold a mace";
            return;
        }
        if (inHand || swapOnHit.get()) {
            swing(mace); // in hand already, or picked by its key in this same input step
            return;
        }
        maceSlot = mace;
        if (!InputLock.tryClaim(this)) {
            why = hands();
            return;
        }
        originalSlot = InputSim.selectedSlot();
        InputSim.selectSlot(maceSlot);
        why = null;
        stage(Stage.SWAPPED); // the hit goes out next tick, once the server has the mace in hand
    }

    /** The tick after the swap: checks the mace really is in hand, then swings at the same target. */
    private void swapped() {
        if (InputLock.lost(this)) {
            resetHands();
            return;
        }
        if (!free()) {
            finish(); // a screen, an item in use or another module's hands: don't spend the click
            return;
        }
        if (InputSim.selectedSlot() != maceSlot || !isMace(mc.player.getMainHandItem())) {
            finish(); // the swap didn't happen (or the mace is gone)
            return;
        }
        if (!smashReady()) {
            finish(); // landed first: nothing to smash
            return;
        }
        if (target == null || !allowed(target) || !canReach(target)) {
            finish(); // they are gone, out of sight, or out of reach by the time the click lands
            return;
        }
        if (!steer(target, prediction.get())) { // keep turning onto them, with the same lead as every other click
            if (!aim.get()) {
                finish(); // the crosshair isn't on them and the module isn't the one aiming
                return;
            }
            if (stageTicks <= 12) return;
            finish();
            return;
        }
        if (charge() * 100 < minCharge.get()) {
            why = String.format(Locale.ROOT, "charge %.0f%%", charge() * 100);
            // keep the mace out while the fall lasts: swapping back and forth would cost the hit
            return;
        }
        if (!InputSim.click(mc.options.keyAttack)) {
            why = "bind attack";
            finish();
            return;
        }
        smashedThisFall = true;
        swingSent(target);
        chain = chaining();
        holding = chain;
        why = null;
        stage(Stage.HIT);
        wait = swapBackTicks();
    }

    /**
     * Clicks attack for the smash, then holds the hands until the old slot goes back. With the mace elsewhere in the
     * hotbar its number key is pressed first, in this same input step: the game handles hotbar keys before the attack
     * and sends the slot ahead of the attack packet, so the hit lands with the mace while the server still reads the
     * attack charge and damage of the item that was in hand. The charge gate is that item's bar for the same reason.
     */
    private void swing(int mace) {
        boolean picking = InputSim.selectedSlot() != mace;
        if (charge() * 100 < minCharge.get()) {
            why = String.format(Locale.ROOT, "charge %.0f%%", charge() * 100);
            return; // wait out the bar instead of spending an uncharged hit
        }
        if (!attackBound()) {
            why = "bind attack"; // checked before the slot key, so a click that can't go out doesn't leave the mace in hand
            return;
        }
        if (!InputLock.tryClaim(this)) {
            why = hands();
            return;
        }
        if (picking) {
            if (originalSlot < 0) originalSlot = InputSim.selectedSlot(); // an early swap already noted the slot to give back
            InputSim.selectSlot(mace);
        }
        maceSlot = mace;
        InputSim.click(mc.options.keyAttack);
        smashedThisFall = true;
        swingSent(target);
        chain = chaining();
        holding = chain; // with the mace held between falls, a Wind Burst hit is followed by the next fall on it
        why = null;
        stage(Stage.HIT);
        wait = originalSlot >= 0 ? swapBackTicks() : 1;
    }

    /** Whether the attack key has a binding, so a click queued on it will really go out. */
    private static boolean attackBound() {
        var key = net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.getBoundKeyOf(mc.options.keyAttack);
        return key != null && !key.equals(com.mojang.blaze3d.platform.InputConstants.UNKNOWN);
    }

    /**
     * Whether this hit is followed by another on the same mace: Wind Burst throws you up into the next fall. Only when
     * the mace stays out between falls (Swap on the hit off): swapped in on the hit, the slot goes back after every
     * smash instead, so the item you hold recharges during the bounce and the next smash has its charge again.
     */
    private boolean chaining() {
        if (swapOnHit.get() || originalSlot < 0 || maceSlot < 0) return false;
        return enchantmentLevel(Enchantments.WIND_BURST, mc.player.getInventory().getItem(maceSlot)) > 0;
    }

    /** Notes a swing the server has not answered yet, and counts it against this fall's allowance. */
    private void swingSent(LivingEntity t) {
        releaseAim(); // the click ends this turn: the camera goes back before a bounce can carry it on
        swungAt = t;
        swungHealth = t.getHealth();
        swungHurt = t.hurtTime;
        swingTicks = 0;
        swingTries++;
    }

    /**
     * Reads the server's answer to the last swing. A drop in their health is that answer; with none after the grace
     * (their ping plus a few ticks) the swing was a whiff, and it stops counting as this fall's one so that one more
     * try can go out while the fall lasts. Two swings is the limit: a stream of them while you drop is exactly what
     * the one-per-fall rule is there to stop.
     */
    private void checkSwing() {
        if (swungAt == null) return;
        swingTicks++;
        boolean gone = !swungAt.isAlive() || swungAt.isRemoved(); // nothing left to hit: the swing is settled
        boolean answered = MaceTiming.answered(gone, swungHealth, swungAt.getHealth(), swungHurt, swungAt.hurtTime,
                swingTicks);
        int grace = MaceTiming.grace(rawPingTicks());
        if (MaceTiming.mayRetry(answered, swingTries, swingTicks, grace)) {
            smashedThisFall = false; // no health drop and no hurt flash: one more go, while the fall lasts
            swungAt = null;
        } else if (answered || swingTicks > grace) {
            swungAt = null;
        }
    }

    /** The ticks this run waits before the old slot goes back: a new draw every hit, so it isn't the same tick each time. */
    private int swapBackTicks() {
        return MaceTiming.swapBack(backDelay.lowInt(), backDelay.highInt(), ThreadLocalRandom.current().nextDouble());
    }

    /** The tick after the hit: a chain stays on the mace for the fall the burst gives; anything else gives the slot back. */
    private void hit() {
        if (--wait > 0) return;
        if (holding && !mc.player.onGround() && maceStillOut()) {
            // the burst threw you back up: keep the mace and smash again on the way down
            stage(Stage.IDLE);
            target = null;
            why = null;
            haveAim = false;
            overTicks = 0;
            InputLock.release(this);
            return;
        }
        finish();
    }

    /** Whether the mace this module took out is still the one in hand. */
    private boolean maceStillOut() {
        return InputSim.selectedSlot() == maceSlot && isMace(mc.player.getMainHandItem());
    }

    /** How long the mace may stay out once the run is over: a chain waits a little longer, for another jump. */
    private int holdTicks() {
        return chain ? 12 : 5;
    }

    /** The run between smashes is over: give the slot back (when this module took one) and go idle. */
    private void endHold() {
        holding = false;
        chain = false;
        finish();
    }

    /**
     * Whether to take the mace out now, early in the fall, so it is in hand and charging when the fall is long enough
     * to smash instead of being picked on the tick before the click. The rise stays the player's: a spear's Lunge goes
     * where they look, so the swap waits for the first falling tick.
     */
    private boolean earlySwapWanted(LivingEntity t) {
        if (!autoSwitch.get() || holding || t == null) return false;
        Player p = mc.player;
        if (p.getDeltaMovement().y > 0 || p.fallDistance < 0.15) return false; // still rising: the player's aim
        if (!MaceMath.possible(p.onGround(), p.isFallFlying(), p.hasEffect(MobEffects.SLOW_FALLING), p.getAbilities().flying)) {
            return false;
        }
        int slot = findMace();
        if (slot < 0) {
            why = "no mace in hotbar";
            return false;
        }
        return slot != InputSim.selectedSlot(); // already in hand: nothing to swap
    }

    /** Takes the mace out early; the hit is left for the tick the fall is long enough. */
    private void swapEarly() {
        int slot = findMace();
        if (slot < 0) {
            why = "no mace in hotbar";
            return;
        }
        if (!InputLock.tryClaim(this)) {
            why = hands();
            return;
        }
        originalSlot = InputSim.selectedSlot();
        maceSlot = slot;
        chain = false;
        holding = true;
        overTicks = 0;
        InputSim.selectSlot(slot);
        InputLock.release(this);
        why = null;
    }

    // =====================================================================================================
    // Elytra mace: the dive, the moment the wings come off, and the hit after it
    // =====================================================================================================

    /** From the eye, with this velocity and banked fall, when a smash could land after the glide ends, or null. */
    private DiveMath.Hit diveHit(LivingEntity t) {
        Vec3 eye = mc.player.getEyePosition(1f);
        Vec3 v = mc.player.getDeltaMovement();
        AABB box = MaceAim.lead(t.getBoundingBox(), velocity(t), prediction.get());
        double floor = floorBelow(eye);
        // the first ticks are still gliding: the chest swap only ends the glide when the server answers
        return DiveMath.solve(eye, v, mc.player.fallDistance, box, velocity(t), reach(),
                Math.max(MaceMath.MIN_FALL + 0.01, minFall.get()), floor, 60, pingTicks() + 1);
    }

    /** The lowest point the fall may reach before the hit: the first block under the eye, a long way down. */
    private double floorBelow(Vec3 eye) {
        double reachDown = 96;
        BlockHitResult hit = mc.level.clip(new ClipContext(eye, eye.add(0, -reachDown, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().y : eye.y - reachDown;
    }

    /** While gliding: takes the elytra off once the fall after it lands the hit in time. Never turns the camera. */
    private void dive(LivingEntity t) {
        if (!autoUnequip.get()) {
            why = "gliding"; // the wings are yours to end
            return;
        }
        if (releaseRefused) {
            why = "glide won't end"; // swapping again every tick would just burn the fall
            return;
        }
        DiveMath.Hit hit = diveHit(t);
        if (hit == null) {
            why = "no way in";
            return;
        }
        int mace = isMace(mc.player.getMainHandItem()) ? InputSim.selectedSlot()
                : autoSwitch.get() ? findMace() : -1;
        if (mace < 0) {
            why = autoSwitch.get() ? "no mace in hotbar" : "hold a mace";
            return;
        }
        // the wing swap takes a round trip to reach the server, so the fall has to have at least that long left: the
        // hit tick is where the fall brings them into reach, and the swap has to be answered before it
        int budget = pingTicks() + 1 + releaseEarly.intValue();
        if (hit.ticks() > budget + 2) {
            why = String.format(Locale.ROOT, "dive %dt", hit.ticks());
            return;
        }
        if (hit.ticks() < pingTicks() + 2) {
            why = "too close"; // the hit lands before the server has us falling: keep the wings and go round again
            return;
        }
        int slot = ChestSwap.slotFor(mc.player, mace, reEquip.get());
        if (slot < 0) {
            why = "no chestplate";
            return;
        }
        if (!InputLock.tryClaim(this)) {
            why = hands();
            return;
        }
        if (InputSim.selectedSlot() != mace && !swapOnHit.get()) {
            // in hand before the wings come off: the glide ends and the click can go out on the same answered tick.
            // Swapped in on the hit, it stays where it is: the item in hand keeps its charge for the smash
            originalSlot = InputSim.selectedSlot();
            maceSlot = mace;
            InputSim.selectSlot(mace);
        } else {
            maceSlot = mace;
        }
        if (!ChestSwap.swap(mc.player, slot)) {
            why = "inventory busy";
            // the swap never happened: hand back the slot the mace was picked from rather than leaving it out
            if (originalSlot >= 0 && InputSim.selectedSlot() == maceSlot) InputSim.selectSlot(originalSlot);
            originalSlot = -1;
            maceSlot = -1;
            InputLock.release(this);
            return;
        }
        maceSlot = mace;
        elytraSlot = slot;
        releaseWait = 20;
        smashWait = 15;
        why = "dropping in";
        stage(Stage.RELEASE);
    }

    /**
     * Waits for the game to agree the glide is over (the server ends it, so the client's flag arrives a ping later),
     * then aims and hits. Never clicks while the flag still says gliding: that hit would be a plain one and would
     * waste the dive's fall.
     */
    private void releasing() {
        if (mc.player == null) {
            resetHands();
            return;
        }
        if (InputLock.lost(this) || Freecam.active() != null || mc.player.isSpectator() || mc.player.isDeadOrDying()) {
            resetHands(); // something took the hands or the world: don't spend the click blind
            return;
        }
        if (stageTicks > 60) {
            why = "missed";
            finish(); // a release that never turns into a hit must not hold the hands until the ground
            return;
        }
        boolean looking = mc.screen == null && mc.mouseHandler.isMouseGrabbed();
        if (mc.player.isFallFlying()) {
            // the camera is the player's until the server ends the glide: only then does the smash aim it
            if (mc.player.onGround()) {
                why = "landed";
                finish();
            } else if (--releaseWait <= 0) {
                releaseRefused = true;
                why = "glide won't end";
                finish();
            }
            return;
        }
        if (mc.player.onGround() || mc.player.isInWater() || mc.player.isInLava()) {
            why = "landed";
            finish();
            return;
        }
        if (!looking || mc.player.isUsingItem()) {
            return; // the fall is still on; the click waits for the hands
        }
        if (mc.player.hasEffect(MobEffects.SLOW_FALLING) || mc.player.getAbilities().flying) {
            why = mc.player.hasEffect(MobEffects.SLOW_FALLING) ? "slow falling" : "flying";
            finish(); // no fall can build from here: don't keep the elytra off for nothing
            return;
        }
        if (!smashReady()) {
            if (--smashWait <= 0) {
                why = "no fall";
                finish();
                return;
            }
            if (target != null) steer(target, prediction.get());
            return; // released a little early: the fall still has to build
        }
        if (target == null || !allowed(target)) {
            why = "target gone";
            finish();
            return;
        }
        if (!steer(target, prediction.get())) return;
        if (!canReach(target)) {
            why = String.format(Locale.ROOT, "closing %.1f", reachTo(target));
            return; // the fall is still carrying us in: the release was timed a few ticks early on purpose
        }
        int slot = isMace(mc.player.getMainHandItem()) ? InputSim.selectedSlot()
                : autoSwitch.get() ? findMace() : -1;
        if (slot < 0) {
            why = autoSwitch.get() ? "no mace in hotbar" : "hold a mace";
            finish();
            return;
        }
        if (InputSim.selectedSlot() != slot && !swapOnHit.get()) {
            originalSlot = InputSim.selectedSlot();
            maceSlot = slot;
            InputSim.selectSlot(slot);
            stage(Stage.SWAPPED); // the hit goes out next tick, with the mace in hand
            return;
        }
        if (!attackBound()) {
            why = "bind attack";
            finish();
            return;
        }
        swing(slot); // a bar still charging waits here, for the ticks the fall still gives
    }

    /** Puts the elytra back on when this module took it off and the player is airborne without it. */
    private void reEquip() {
        if (elytraSlot < 0 || mc.player == null) return;
        if (!reEquip.get()) {
            elytraSlot = -1; // the setting was turned off mid-run: leave their chest alone
            return;
        }
        if (InputLock.heldByOther(this)) return;
        ItemStack chest = mc.player.getItemBySlot(EquipmentSlot.CHEST);
        if (chest.is(Items.ELYTRA)) {
            elytraSlot = -1; // already on
            return;
        }
        if (!mc.player.getInventory().getItem(elytraSlot).is(Items.ELYTRA)) {
            elytraSlot = -1; // it moved: the player's inventory is theirs again
            return;
        }
        if (ChestSwap.swap(mc.player, elytraSlot)) elytraSlot = -1;
    }

    /** The server's answer to the wing swap, in ticks: the chest click and its answer, plus the click's own tick. */
    private int pingTicks() {
        return Math.min(10, rawPingTicks());
    }

    /** The tab list's ping in whole ticks, uncapped: the answer to a smash can be much later than a wing swap allows for. */
    private int rawPingTicks() {
        if (mc.getConnection() == null || mc.player == null) return 2;
        var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? 2 : Math.max(0, Math.round(info.getLatency() / 50f));
    }

    // =====================================================================================================
    // Aim: picking someone, leading them, and turning there like a hand rather than a turret
    // =====================================================================================================

    /** Whether the camera may be taken at all: not on the ground, not in creative flight, not in a vehicle. */
    private boolean mayAim() {
        return !mc.player.onGround() && !mc.player.getAbilities().flying && !mc.player.isPassenger();
    }

    /** Whether the player is on the way up: a jump, a Lunge, or the Wind Burst bounce after a smash. */
    private boolean rising() {
        return mc.player.getDeltaMovement().y > 0;
    }

    /** Whether a spear is in hand: its Lunge follows the aim, so the module leaves the camera alone while rising. */
    private static boolean spearInHand() {
        return WeaponMath.spear(mc.player.getMainHandItem());
    }

    /** The opponent to smash: the one already picked while they stay fair game, else the nearest the crosshair. */
    private LivingEntity chooseTarget(double scan) {
        if (!aim.get() || !mayAim()) return crosshairTarget();
        return chooseVisible(scan);
    }

    /** The nearest allowed opponent with any part of their hitbox inside the aim cone and {@code scan}: a scan, with
     *  no turn of the camera. */
    private LivingEntity chooseVisible(double scan) {
        // the game's own pick proves that the part of them under the crosshair is in sight, even when the head, middle
        // and feet the scan samples are not: a shoulder round a corner is still a hit. The cone is measured to the
        // nearest part of the hitbox, so a target the crosshair is on counts even when their middle is well off to the
        // side. A held target may drift a little past the cone before the next one is picked, but not to the screen edge.
        LivingEntity under = crosshairEntity();
        if (target != null && pickable(target, scan, under) && angleTo(target) <= aimFov.get() / 2 + 10) return target;
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        Iterable<? extends Entity> pool = mobs.get() ? mc.level.entitiesForRendering() : mc.level.players();
        for (Entity e : pool) {
            if (!(e instanceof LivingEntity le) || le == mc.player) continue;
            if (!pickable(le, scan, under)) continue; // the kinds of target, the range, the filters and the line of sight
            double angle = angleTo(le);
            if (angle > aimFov.get() / 2) continue; // any part of the hitbox inside the cone keeps them in the scan
            double score = angle + mc.player.distanceTo(le) * 0.25;
            if (score < bestScore) {
                bestScore = score;
                best = le;
            }
        }
        if (best == null) {
            why = "nobody in range";
            target = null;
            releaseAim();
        }
        return best;
    }

    /** The opponent under the crosshair, or null with the reason in {@link #why} (the module without aiming). */
    private LivingEntity crosshairTarget() {
        LivingEntity le = crosshairEntity();
        if (le == null || le == mc.player) {
            why = "nobody in the crosshair";
            target = null;
            releaseAim();
            return null;
        }
        if (!allowed(le)) {
            why = "not a target";
            target = null;
            releaseAim();
            return null;
        }
        if (reachTo(le) > reach()) {
            why = "out of reach";
            target = null;
            releaseAim();
            return null;
        }
        why = null;
        return le;
    }

    /** Whether this one may be aimed at and hit at all: alive, a player or a wanted mob, not a friend. Their line of
     *  sight is checked where it matters, or proven by the game's own pick under the crosshair. */
    private boolean allowed(LivingEntity le) {
        if (!le.isAlive() || le.isDeadOrDying() || le.isRemoved() || le.isSpectator()) return false;
        if (le instanceof Player p) {
            // friends, teammates and creative players are never smashed, like every other combat module
            if (p.isCreative() || TriggerBot.spared(p)) return false;
        } else if (!(mobs.get() && le instanceof Enemy)) {
            return false;
        }
        return !TriggerBot.filtered(le);
    }

    /** Whether they may be picked from here: a target, within {@code scan}, in sight or under the crosshair. */
    private boolean pickable(LivingEntity le, double scan, LivingEntity under) {
        return allowed(le) && mc.player.distanceTo(le) <= scan && (le == under || Targets.visible(le));
    }

    /** The game's own crosshair pick on a living target, or null. */
    private LivingEntity crosshairEntity() {
        return gamePick() instanceof EntityHitResult e && e.getEntity() instanceof LivingEntity le ? le : null;
    }

    /**
     * The pick the game's attack will use this tick. {@code Minecraft.tick} picks with {@code raycastHitResult(1.0F)}
     * right after this pre-tick and before it handles the attack key, from the end of last tick's movement and with
     * the item in hand (a spear picks at its own reach), so the same call made now gives the same answer. The pick of
     * the last rendered frame ({@code mc.hitResult}) looked from somewhere between the last two ticks: falling fast,
     * that eye is a block or more from this one. Kept for the tick while the view has not moved.
     */
    private HitResult gamePick() {
        Player p = mc.player;
        if (pick == null || pickTick != p.tickCount || pickYaw != p.getYRot() || pickPitch != p.getXRot()) {
            pick = mc.player.raycastHitResult(1f, mc.getCameraEntity() != null ? mc.getCameraEntity() : p);
            pickTick = p.tickCount;
            pickYaw = p.getYRot();
            pickPitch = p.getXRot();
        }
        return pick;
    }

    /** Degrees from the crosshair to the nearest part of their hitbox: 0 when any part of it is under the crosshair. */
    private static double angleTo(LivingEntity le) {
        return MaceAim.angleTo(le.getBoundingBox(), mc.player.getEyePosition(), mc.player.getViewVector(1f));
    }

    /** Notes who is being aimed at, and starts their reaction time when it is someone new. */
    private void setTarget(LivingEntity t) {
        if (t != target) {
            target = t;
            haveAim = false;
            aimTicks = 0; // a new pick gets its own smooth start
            gaveUp = null;
            aimFrom = 0; // and its own reaction time
        }
        if (aimFrom == 0) {
            double ms = reaction.get() * (0.8 + 0.4 * ThreadLocalRandom.current().nextDouble());
            aimFrom = System.currentTimeMillis() + Math.round(ms);
        }
    }

    /**
     * Turns onto the target and says whether the game's own crosshair pick is on them, so the click that follows is an
     * attack on them rather than a swing at air. Any part of their hitbox under the crosshair counts. The turn is a
     * simulated mouse movement (never a written rotation) with a speed limit, a smooth start and an ease into the last
     * degrees. It starts as soon as you are airborne (a spear in hand keeps the rise for its Lunge), and a flick of the
     * player's own mouse away from them gives the camera back for the rest of the fall.
     */
    private boolean steer(LivingEntity t, double lead) {
        if (!aim.get() || !mayAim() || (rising() && spearInHand())) {
            // landed, flew away, or still rising with a spear (its Lunge follows the aim): the camera goes back at once,
            // not on a stale timeout. If the crosshair is already on any part of them, the click goes out; nothing is turned here.
            releaseAim();
            return aimedAt(t);
        }
        if (t == gaveUp) {
            why = "you took over";
            return false;
        }
        if (turning && MouseSim.active() && !MouseSim.turningTo(lastYaw, lastPitch)) turning = false; // someone else's turn
        if (!turning && MouseSim.active()) {
            // another module is already turning: click only when its turn has put them under the crosshair, never fight it
            if (aimedAt(t)) return true;
            why = "camera busy";
            return false;
        }
        boolean inAir = !mc.player.onGround();
        if (!(quickAim.get() && inAir) && System.currentTimeMillis() < aimFrom) return aimedAt(t); // the reaction: no turn yet
        if (flickRelease.get() && turning && MouseSim.active() && MouseSim.userMovedAway(30, 250)) {
            gaveUp = t;
            releaseAim();
            why = "you took over";
            return false;
        }
        // This tick's pick is already settled: the camera only moves in the frames after it. What the turn can still
        // change is the next tick's pick, which looks from the eye after this tick's move to their box after theirs, so
        // that is where it aims. The server is no constraint here: it accepts an attack up to three blocks past the
        // reach, against its own box, so a ping's lead would only aim the crosshair off the box the game picks. The
        // point stays inside that next box, led towards the edge they move to against us; MaceAim clamps a lead that
        // overshoots, so Prediction never sends it past them.
        Vec3 eye = nextEye();
        AABB box = nextBox(t);
        Vec3 drift = velocity(t).subtract(mc.player.getDeltaMovement()).scale(Math.max(0, lead));
        Vec3 point = MaceAim.point(box, 0.62, drift);
        MaceAim.View view = MaceAim.view(eye, point);
        double off = Math.hypot(Mth.wrapDegrees(view.yaw() - mc.player.getYRot()), view.pitch() - mc.player.getXRot());
        if (!haveAim) aimTicks = 0;
        if (!haveAim || off > 0.75) { // the last fraction of a degree is left alone, so the turn can settle
            lastYaw = view.yaw();
            lastPitch = view.pitch();
            haveAim = true;
        }
        // the camera is held only while the turn is still getting there; once it is on them the player's own mouse is
        // added again and this keeps correcting, which is what tracking looks like, rather than a frozen view
        boolean arriving = off > 0.75;
        MouseSim.aim(lastYaw, lastPitch, profile(), arriving, arriving ? turnPull(aimTicks) : 1);
        aimTicks++;
        turning = true;
        // the game's own pick is the gate: with the crosshair on them the click is an attack on them, whatever the
        // turn is still doing; off them it would send no attack at all
        boolean on = aimedAt(t);
        Vec3 now = mc.player.getEyePosition(1f);
        why = on ? null : MaceAim.hits(t.getBoundingBox(), now, now.add(mc.player.getViewVector(1f).scale(64))) ? "blocked" : null;
        return on;
    }

    /** Where the eye will be at the next tick's pick: this tick's move is the velocity the player has now. */
    private Vec3 nextEye() {
        return mc.player.getEyePosition(1f).add(mc.player.getDeltaMovement());
    }

    /** Their box at the next tick's pick, moved on as far as the client moved it last tick. */
    private static AABB nextBox(LivingEntity t) {
        return t.getBoundingBox().move(velocity(t));
    }

    /**
     * How much of the turn to apply this tick: a fraction of the full speed at the start, rising smoothly over the
     * first four ticks. A hand speeds up into a turn; starting at the speed limit in one frame is what reads as
     * mechanical. After that the profile's own easing takes the turn into the target and stops it.
     */
    private static double turnPull(int ticks) {
        double x = Math.min(1, ticks / (double) RAMP_TICKS);
        return START_PULL + (1 - START_PULL) * (x * x * (3 - 2 * x));
    }

    /**
     * The turn profile. In the air with Fast aim on it turns quickly enough to finish inside a fall, whatever the
     * hand-like setting says; on the ground (or with it off) it is the configured hand-like turn.
     */
    private MouseSim.Profile profile() {
        float high = turnSpeed.highFloat(), low = turnSpeed.lowFloat();
        if (quickAim.get() && !mc.player.onGround()) {
            return new MouseSim.Profile(Math.max(high, 900f), Math.max(low, 300f), 22f, 0.08f, 0f, 0f, 1e9f);
        }
        // one steady ease and a slight bow every time: the shape of a hand, not noise laid over a snap
        return new MouseSim.Profile(high, low, 14f, 0.15f, 0f, 1.5f, 1e9f);
    }

    /**
     * Whether they are within the Range setting from where this tick's pick looks. The game's pick (the gate in
     * {@link #aimedAt}) already holds the hit to the reach of the item in hand; this only adds the player's own limit.
     * The server is not the constraint: it checks the attack against its own box with three blocks to spare
     * ({@code ServerGamePacketListenerImpl.handleInteract}), so a ping's projection of where both of you will be
     * would only refuse hits that land. Falling two blocks a tick, that projection put the eye below them.
     */
    private boolean canReach(LivingEntity t) {
        return reachTo(t) <= reach();
    }

    /**
     * Ends the sprint before a hit lines up, so the server has it off when the attack arrives and the smash is a
     * critical hit ({@code Player.canCriticalAttack} wants no sprint). The game's own rule ends it: with no forward in
     * the tick's movement input, {@code LocalPlayer.aiStep} stops the sprint, and that tick's position update tells
     * the server, ahead of the next tick's attack. Only when the hit looks a tick away: the fall will be long enough,
     * the item will be charged past the crit line, they will be in reach, and the crosshair is close enough for the
     * turn to cover the rest. Forward stays let go while that still holds (a held sprint key would start the sprint
     * again the moment it came back), at most {@link #DROP_TICKS} ticks, and comes back on the tick of the hit, after
     * the attack has gone out; a fall loses a tick or two of forward input in the air.
     */
    private void dropSprintBefore(LivingEntity t, boolean holding) {
        Player p = mc.player;
        if (smashedThisFall) return;
        if (holding) {
            if (++dropTicks > DROP_TICKS) return; // the hit isn't coming: forward goes back
        } else {
            if (!p.isSprinting() || sprintDrops >= 2) return;
            if (!mc.options.keyUp.isDown()) return; // no forward to let go of: the sprint ends by itself without it
        }
        if (p.getDeltaMovement().y >= 0) return; // still rising: the rise is yours
        if (!MaceMath.possible(p.onGround(), p.isFallFlying(), p.hasEffect(MobEffects.SLOW_FALLING), p.getAbilities().flying)) return;
        double fallNext = p.fallDistance - p.getDeltaMovement().y;
        if (fallNext <= Math.max(MaceMath.MIN_FALL, minFall.get())) return;
        if (p.getAttackStrengthScale(1.5f) <= 0.9f) return; // a tick from now: no crit to gain from an uncharged item
        Vec3 eye = nextEye();
        AABB box = nextBox(t);
        if (Math.sqrt(box.distanceToSqr(eye)) > reach()) return;
        double turn = aim.get() && turning ? profile().minSpeed() / 20.0 : 0.25; // degrees the turn surely covers in a tick
        if (MaceAim.angleTo(box, eye, p.getViewVector(1f)) > turn) return;
        if (!holding) {
            forwardPhysical = InputSim.heldPhysically(mc.options.keyUp);
            dropTicks = 1;
            sprintDrops++;
        }
        mc.options.keyUp.setDown(false);
        forwardDropped = true;
    }

    /** Gives the forward key back after a sprint drop: the player's own key, or the held state another input gave it. */
    private void giveForwardBack() {
        forwardDropped = false;
        if (mc.screen != null) return; // a screen let go of every key: the game picks them up again when it closes
        mc.options.keyUp.setDown(!forwardPhysical || InputSim.heldPhysically(mc.options.keyUp));
    }

    /** Gives the camera back if this module is the one holding it. */
    private void releaseAim() {
        if (turning && MouseSim.active() && MouseSim.turningTo(lastYaw, lastPitch)) MouseSim.stop();
        turning = false;
        haveAim = false;
        aimTicks = 0;
    }

    /** How fast the target is moving across the world, per tick. */
    private static Vec3 velocity(LivingEntity t) {
        return new Vec3(t.getX() - t.xo, t.getY() - t.yo, t.getZ() - t.zo);
    }

    // =====================================================================================================
    // The smash's own gates
    // =====================================================================================================

    /** Puts the old slot back (when this module made the swap) and frees the hands. */
    private void finish() {
        reEquip(); // the wings come back before the hands are let go, so a burst bounce can be caught
        boolean back = swapBack.get() && originalSlot >= 0;
        if (back && mc.screen != null) {
            // the slot key can't go in with a screen open: keep the old slot and finish once it closes
            why = "swapping back";
            stage(Stage.BACK);
            InputLock.release(this);
            return;
        }
        if (back && InputSim.selectedSlot() == maceSlot) InputSim.selectSlot(originalSlot);
        resetHands();
    }

    /** After a screen closed during the swap-back: return the slot the player had. */
    private void back() {
        if (mc.player == null) {
            resetHands();
            return;
        }
        if (mc.screen != null) return; // still open: the slot key can't go in, so wait
        if (InputSim.selectedSlot() != maceSlot) {
            resetHands(); // the player picked another slot: leave it alone
            return;
        }
        if (!InputLock.tryClaim(this)) return; // another module has the hands: wait for them
        InputSim.selectSlot(originalSlot);
        resetHands();
    }

    private void resetHands() {
        reEquip(); // the wings are always settled before the hands are let go, whatever ended the run
        stage(Stage.IDLE);
        target = null;
        originalSlot = -1;
        maceSlot = -1;
        wait = 0;
        holding = false;
        chain = false;
        overTicks = 0;
        why = null;
        haveAim = false;
        releaseAim();
        InputLock.release(this);
    }

    /**
     * Whether the hands are free while gliding. The dive is the player's, so another module turning the camera is no
     * reason to leave the wings on: a glide needs the hands for the chest swap and nothing else.
     */
    private boolean freeForDive() {
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed()) return blocked("menu open");
        if (mc.player.isSpectator() || mc.player.isDeadOrDying() || mc.player.isHandsBusy()) return blocked(null);
        if (Freecam.active() != null) return blocked("freecam");
        if (mc.player.isUsingItem()) return blocked("using an item");
        if (((dev.erebus.client.mixin.MinecraftAccess) mc).erebus$missTime() > 0) return blocked(null);
        if (InputLock.heldByOther(this)) return blocked(hands());
        return true;
    }

    /** Whether the hands, the screen and the view are free to swap and click right now. */
    private boolean free() {
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed()) return blocked("menu open");
        if (mc.player.isSpectator() || mc.player.isDeadOrDying() || mc.player.isHandsBusy()) return blocked(null);
        if (Freecam.active() != null) return blocked("freecam");
        if (mc.player.isUsingItem()) return blocked("using an item");
        if (((dev.erebus.client.mixin.MinecraftAccess) mc).erebus$missTime() > 0) return blocked(null);
        if (MouseSim.active() && !(turning && MouseSim.turningTo(lastYaw, lastPitch))
                && !(Crosshair.current() instanceof EntityHitResult e && e.getEntity() instanceof LivingEntity le && allowed(le))) {
            return blocked("camera busy"); // another module's turn: click only if it already put a target under the crosshair
        }
        if (InputLock.heldByOther(this)) return blocked(hands());
        return true;
    }

    /**
     * Whether the game would count a smash this tick: airborne, falling more than 1.5 blocks, not gliding, not under
     * Slow Falling, not flying, and past the configured minimum fall.
     */
    private boolean smashReady() {
        Player p = mc.player;
        boolean gliding = p.isFallFlying();
        boolean slow = p.hasEffect(MobEffects.SLOW_FALLING);
        boolean flying = p.getAbilities().flying;
        if (!MaceMath.smash(p.onGround(), gliding, slow, flying, p.fallDistance)) {
            if (p.onGround()) return blocked("on ground");
            if (gliding) return blocked("gliding");
            if (slow) return blocked("slow falling");
            if (flying) return blocked("flying");
            return blocked(String.format(Locale.ROOT, "fall %.1f/%.1f", p.fallDistance, minFall.get()));
        }
        if (p.fallDistance < minFall.get()) {
            return blocked(String.format(Locale.ROOT, "fall %.1f/%.1f", p.fallDistance, minFall.get()));
        }
        return true;
    }

    /** Whether the game's own crosshair pick, the one its attack uses this tick, is on them (see {@link #gamePick}). */
    private boolean aimedAt(LivingEntity le) {
        return gamePick() instanceof EntityHitResult e && e.getEntity() == le;
    }

    /** The farthest a smash goes out from: the Range setting, within the reach the item in hand picks at. */
    private double reach() {
        return Math.min(range.get(), pickReach());
    }

    /**
     * The reach of this tick's pick, from the item in hand: a spear's attack range (its own reach plus its hitbox
     * margin, {@code AttackRange.getClosesetHit}), anything else the player's entity reach. A mace swapped in on the
     * hit has no attack range of its own, so {@code Minecraft.startAttack} sends the attack on whatever the spear
     * picked, and the server allows a hit within its own reach plus three blocks, which that is well inside.
     */
    private double pickReach() {
        double reach = mc.player.entityInteractionRange();
        AttackRange r = mc.player.getActiveItem().get(DataComponents.ATTACK_RANGE);
        return r == null ? reach : Math.max(reach, r.effectiveMaxRange(mc.player) + r.hitboxMargin());
    }

    private static double reachTo(LivingEntity le) {
        return Math.sqrt(le.getBoundingBox().distanceToSqr(mc.player.getEyePosition()));
    }

    private int findMace() {
        if (isMace(mc.player.getMainHandItem())) return InputSim.selectedSlot();
        for (int i = 0; i < 9; i++) {
            if (isMace(mc.player.getInventory().getItem(i))) return i;
        }
        return -1;
    }

    private static boolean isMace(ItemStack s) {
        return !s.isEmpty() && s.is(Items.MACE);
    }

    private static double charge() {
        return mc.player.getAttackStrengthScale(0.5f);
    }

    /**
     * The smash's damage if it went out now. The base and the bar are the item in hand: a mace already there, or the
     * item a mace swapped in on the hit leaves the server reading. The fall bonus and its Density are the mace's,
     * whichever slot it is in. A crit when the bar and the fall allow one. Enchantments like Smite are left out.
     */
    private double damage() {
        Player p = mc.player;
        int slot = isMace(p.getMainHandItem()) ? InputSim.selectedSlot() : maceSlot >= 0 ? maceSlot : findMace();
        ItemStack mace = slot >= 0 ? p.getInventory().getItem(slot) : ItemStack.EMPTY;
        // the client is never sent the attack damage attribute, so it is worked out from the item's own modifiers
        boolean held = swapOnHit.get() || isMace(p.getMainHandItem());
        double base = WeaponMath.attackDamage(held ? p.getMainHandItem() : mace, (net.minecraft.client.player.LocalPlayer) p);
        double bar = held ? charge() : 0; // a mace that comes out early is in hand, recharging, by the hit
        boolean crit = bar > 0.9 && critPossible();
        return MaceMath.hit(Math.max(0, p.fallDistance), density(mace), crit, bar, base);
    }

    /** Whether a hit now could be critical, but for the bar: {@code Player.canCriticalAttack} on the player's side. */
    private static boolean critPossible() {
        Player p = mc.player;
        return p.fallDistance > 0 && !p.onGround() && !p.onClimbable() && !p.isInWater() && !p.isMobilityRestricted()
                && !p.isPassenger() && !p.isSprinting();
    }

    private static int density(ItemStack stack) {
        return enchantmentLevel(Enchantments.DENSITY, stack);
    }

    /** The level of one enchantment on a stack, 0 when the registry has no such enchantment. */
    private static int enchantmentLevel(ResourceKey<Enchantment> key, ItemStack stack) {
        if (stack.isEmpty() || mc.level == null) return 0;
        try {
            Holder<Enchantment> h = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
            return EnchantmentHelper.getItemEnchantmentLevel(h, stack);
        } catch (Exception e) { // a datapack without it
            return 0;
        }
    }

    private String hands() {
        String holder = InputLock.holderName();
        return holder == null ? "hands busy" : holder + " has the hands";
    }

    private boolean blocked(String reason) {
        why = reason;
        return false;
    }

    /** Moves to a stage and starts its clock, so none of them waits forever. */
    private void stage(Stage next) {
        stage = next;
        stageTicks = 0;
    }
}
