package dev.erebus.client.module.combat;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.input.PlayerActs;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.WorldRender;
import dev.erebus.client.module.combat.crystal.PlaceRules;
import dev.erebus.client.module.combat.guard.GuardMath;
import dev.erebus.client.module.movement.AntiVoid;
import dev.erebus.client.module.movement.AutoClutch;
import dev.erebus.client.module.movement.BlockClutch;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.render.Visuals;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.setting.TextSetting;
import dev.erebus.client.util.ExplosionDamage;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Defends against the opponent's crystals. It watches for crystal spots that would hurt you (a crystal already
 * standing near you that they can hit, and the obsidian or bedrock they could put one on, or the spot they could
 * put obsidian first) and answers the worst of them: obsidian where it cuts the blast the most, or a raised shield
 * turned towards the danger when blocks can't make you safe. Inspired by Nyx's Ledge Guard; written for Erebus.
 *
 * <p>The obsidian is planned, not just placed around you: every candidate (a block at your feet or head on any of
 * eight sides, a two-high pillar, or the cell a dangerous crystal would sit in) is rated by the worst blast you would
 * still take with it in place plus a share of every spot's damage over the safe level, counting the new base the block
 * itself hands the opponent (a feet block next to you is a base for a crystal at your head). The planner keeps adding the best one until you're safe or it runs out of
 * blocks. Everything is done with simulated mouse and key input: the camera turns, the slot is picked and the use
 * key is pressed, as by hand.
 */
public final class CrystalGuard extends Module {
    private static final int SCAN_RADIUS = 6;
    private static final int MAX_THREATS = 12;
    private static final int PLAN_THREATS = 6;
    private static final double SHIELD_MARGIN = 15;

    /** A blast it guards against: where it goes off, the block under it, how much it would do now, and whether a crystal is already there. */
    private record Threat(Vec3 center, BlockPos base, float damage, boolean placed) {
    }

    // general
    private final ModeSetting respond;
    private final NumberSetting dangerDamage;
    private final NumberSetting targetRange;
    private final NumberSetting enemyReach;
    private final BoolSetting assumeObsidian;
    private final BoolSetting onlyArmed;
    private final BoolSetting takeOver;
    private final TextSetting ignoreNames;
    // obsidian
    private final NumberSetting stillTime;
    private final NumberSetting maxBlocks;
    private final NumberSetting placeDelay;
    private final NumberSetting randomExtra;
    // shield
    private final ModeSetting shieldWhen;
    private final BoolSetting faceDanger;
    private final NumberSetting releaseDelay;
    // input
    private final RangeSetting turnSpeed;
    private final NumberSetting settleTicks;
    private final NumberSetting swapDelay;
    private final BoolSetting swapBack;
    private final BoolSetting lookBack;
    private final BoolSetting warnings;
    // render
    private final BoolSetting showDanger;

    private int ticks;
    private int groundStill;
    private int viewStill;
    /** The sub-tick jitter on the times checked every tick, each rolled once per streak, swap or danger. */
    private final Jitter.Held releaseRoll = new Jitter.Held(), shieldReleaseRoll = new Jitter.Held(), stillRoll = new Jitter.Held(),
            settleRoll = new Jitter.Held(), swapRoll = new Jitter.Held();
    private float lastYaw = Float.NaN, lastPitch;

    private List<Threat> threats = List.of();
    private float worst;
    private List<Threat> potential = List.of();
    private int potentialTick = -100;

    // crystals we put down ourselves (Crystal Aura, or by hand) are never a threat
    private final IntOpenHashSet seenCrystals = new IntOpenHashSet();
    private final IntOpenHashSet ownCrystals = new IntOpenHashSet();
    private final ArrayDeque<long[]> recentLooks = new ArrayDeque<>(); // {block pos, tick} while holding a crystal
    private int crystalInHandTick = -100;

    // obsidian
    private final ArrayDeque<BlockPos> wall = new ArrayDeque<>();
    private final Set<BlockPos> failedCells = new HashSet<>();
    private BlockPos pending;
    private int clickTick;
    private int wait;
    private int placed;
    /** Where the blocks counted in {@link #placed} went down: a new spot gets a fresh budget. */
    private Vec3 budgetOrigin;
    private int swapTick = -100;
    private Vec3 wallOrigin;
    private Crosshair.Aim aim;
    private BlockPos aimBlock;
    private Direction aimFace;

    // shield
    private boolean shielding;
    private boolean pressedUse;
    private int raiseTick;
    private int lastShieldNeed = -1000;
    private float shieldYaw = Float.NaN;

    // what to give back afterwards
    private int originalSlot = -1;
    private float startYaw, startPitch;
    private boolean viewSaved;
    private boolean holding;
    /** The hands were taken from another module, so the slot in them was that module's. */
    private boolean taken;
    private int lastDanger = -1000;
    private boolean warned;
    /** The hotbar slot this module picked last (0-8), so a swap back never undoes the player's own pick. */
    private int ourSlot = -1;
    /** When planning for a wall last came back empty: the whole search is not run again every tick. */
    private int planFailedTick = -100;
    /** What the player does by hand meanwhile, and until when the hands are left to them for it. */
    private final PlayerActs.Watch hands = new PlayerActs.Watch();
    private int standDownUntil;
    private int lastHit = -1000;
    /** The view this module last turned to, so it only ever stops its own turn. */
    private float turnYaw = Float.NaN, turnPitch;
    /** The world the saved slot and view belong to. */
    private net.minecraft.client.multiplayer.ClientLevel seenLevel;
    /** The body the saved slot and view belong to (a respawn is a new one, in the same world). */
    private net.minecraft.client.player.LocalPlayer seenPlayer;

    public CrystalGuard() {
        super("Anti Crystal", "Protects you from enemy crystals by placing obsidian in the way, or by raising your "
                + "shield when blocks aren't enough.", Category.COMBAT);
        group("General");
        respond = add(new ModeSetting("Respond with", "Auto: obsidian if it can protect you, otherwise your shield. "
                + "You can also pick just one of them.",
                "Auto", "Auto", "Obsidian", "Shield"));
        dangerDamage = add(new NumberSetting("Danger damage", "How much damage a crystal has to deal before it "
                + "protects you. Crystals that could kill you always count.", 8, 1, 36, 0.5));
        targetRange = add(new NumberSetting("Opponent range", "Only count opponents within this distance, in blocks.", 10, 4, 16, 0.5));
        enemyReach = add(new NumberSetting("Opponent reach", "How far from their eyes an opponent can place or hit a crystal, in blocks.", 5, 3, 6.5, 0.1));
        assumeObsidian = add(new BoolSetting("Assume obsidian", "Also protect you from spots where your opponent "
                + "would have to place obsidian first.", true));
        onlyArmed = add(new BoolSetting("Only armed opponents", "Ignore opponents who aren't holding crystals or "
                + "obsidian. Crystals that are already placed always count.", true).defaultFlipped(3));
        takeOver = add(new BoolSetting("Take over when lethal", "Take over from other modules when a placed crystal "
                + "could kill you and you're not holding a totem.", true));
        ignoreNames = add(Friends.list(new TextSetting("Ignore names", "Player names that never count as a threat, "
                + "separated by commas.", "", 256).personal()));

        group("Obsidian");
        stillTime = add(new NumberSetting("Still time", "Only place obsidian after you've stood still for this many "
                + "ticks.", 4, 0, 20, 1));
        maxBlocks = add(new NumberSetting("Max blocks", "Maximum obsidian placed for one danger at one spot. Moving on resets the limit.", 6, 1, 12, 1));
        placeDelay = add(new NumberSetting("Place delay", "Ticks between blocks.", 1, 0, 10, 1));
        randomExtra = add(new NumberSetting("Random extra", "Maximum random extra ticks added to each placement delay.", 1, 0, 5, 1));

        group("Shield");
        shieldWhen = add(new ModeSetting("Shield for", "Placed crystal: only for crystals that are already there. "
                + "Lethal: also for spots that could kill you. Any danger: for every dangerous spot. Obsidian is "
                + "always tried first.",
                "Lethal", "Placed crystal", "Lethal", "Any danger"));
        faceDanger = add(new BoolSetting("Face danger", "Turn to the blast, since shields only block what's in front "
                + "of you.", true));
        releaseDelay = add(new NumberSetting("Release delay", "Ticks to keep the shield raised after the danger passes.", 10, 0, 60, 1));

        group("Input");
        turnSpeed = add(new RangeSetting("Turn speed", "How fast the camera turns, in degrees per second. It starts "
                + "fast and slows down as it lines up.", 25, 900, 5, 3000, 5).unit("°/s").logScale().legacyNumber());
        settleTicks = add(new NumberSetting("Settle time", "Ticks the camera must be steady before clicking, so the server receives the view first.", 1, 0, 5, 1));
        swapDelay = add(new NumberSetting("Swap delay", "Ticks between selecting the obsidian slot and clicking.", 1, 0, 5, 1));
        swapBack = add(new BoolSetting("Swap back", "Return to your previous slot afterward.", true));
        lookBack = add(new BoolSetting("Look back", "Return to your original view afterward.", true));
        warnings = add(new BoolSetting("Warnings", "Notify you when danger is present but there is nothing to defend with.", true));

        group("Render");
        showDanger = add(new BoolSetting("Show danger", "Mark dangerous crystal spots, blocks about to be placed, and the shield's coverage.", true));
        addVisuals("Shows damage on each dangerous spot, highlights the planned obsidian, and draws the angle the shield covers.");
        advanced("Danger damage", "Opponent range", "Opponent reach", "Assume obsidian", "Still time", "Random extra",
                "Release delay", "Settle time", "Swap delay", "Warnings");
    }

    // =====================================================================================================
    // Lifecycle
    // =====================================================================================================

    @Override
    public String[] formerNames() {
        return new String[]{"Crystal Guard"};
    }

    @Override
    public String modernOnly() {
        return "1.8 servers have no end crystals.";
    }

    @Override
    protected void onEnable() {
        ticks = 0;
        hands.reset();
        standDownUntil = 0;
        lastHit = -1000;
        turnYaw = Float.NaN;
        groundStill = 0;
        viewStill = 0;
        threats = List.of();
        potential = List.of();
        potentialTick = -100;
        seenCrystals.clear();
        ownCrystals.clear();
        recentLooks.clear();
        resetWall();
        placed = 0;
        budgetOrigin = null;
        shielding = false;
        pressedUse = false;
        originalSlot = -1;
        ourSlot = -1;
        viewSaved = false;
        holding = false;
        warned = false;
        planFailedTick = -100;
        seenLevel = mc.level;
        seenPlayer = mc.player;
        lastYaw = Float.NaN; // the view has to hold still again after an enable, even with settle time 0
    }

    @Override
    protected void onDisable() {
        stopShield();
        resetWall();
        giveBack();
        releaseHands(); // switching the module off by its key must not leave every other module waiting on it
        threats = List.of();
        info = null;
    }

    private void resetWall() {
        wall.clear();
        failedCells.clear();
        pending = null;
        wait = 0;
        aim = null;
        wallOrigin = null;
    }

    // =====================================================================================================
    // Tick
    // =====================================================================================================

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            // a death or a disconnect: nothing saved from the old body is put back on the next one
            stopShield();
            resetWall();
            releaseHands();
            originalSlot = -1;
            ourSlot = -1;
            viewSaved = false;
            threats = List.of();
            stopOwnTurn();
            return;
        }
        if (seenLevel != null && mc.level != seenLevel) {
            // another dimension: the old world's slot and view mean nothing here
            stopShield();
            resetWall();
            releaseHands();
            originalSlot = -1;
            ourSlot = -1;
            viewSaved = false;
            threats = List.of();
            potential = List.of();
            seenLevel = mc.level;
            stopOwnTurn();
            return;
        }
        seenLevel = mc.level;
        if (seenPlayer != null && mc.player != seenPlayer) {
            // a respawn in the same world: the old body's slot and view must not be put back on the new one
            stopShield();
            resetWall();
            releaseHands();
            originalSlot = -1;
            ourSlot = -1;
            viewSaved = false;
            threats = List.of();
            stopOwnTurn();
        }
        seenPlayer = mc.player;
        ticks++;
        track();
        if (ourSlot >= 0 && InputSim.selectedSlot() != ourSlot && !InputSim.slotLent(this, ourSlot)) {
            // the player picked a slot themselves: the hand is theirs, and what they held before means nothing now
            ourSlot = -1;
            originalSlot = -1;
        }
        if (holding && InputLock.lost(this)) { // something the player triggered took the hands: drop what we were doing
            holding = false;
            taken = false;
            stopShield();
            resetWall();
            stopOwnTurn(); // whoever has the hands now may have started a turn of their own already
        }
        // A slot and view saved before a loss are not put back here: once the hands are free, idle() (no danger) or the
        // no-answer branch gives them back, and a danger that is still there is answered with them still saved, so the
        // look back and swap back after it go to what the player had. Giving them back first and then answering at once
        // read the slot before the swap-back key was handled (the obsidian slot became "the player's") and saved the
        // other module's view as the one to look back to.

        float hp = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        ExplosionDamage.Reduction red = ExplosionDamage.reduction(mc.player);
        List<Player> foes = foes();
        threats = scan(foes, red, hp);
        worst = threats.isEmpty() ? 0 : threats.get(0).damage();
        boolean danger = !threats.isEmpty();
        if (danger) lastDanger = ticks;
        boolean shieldNeeded = danger && shieldWanted(hp);
        if (shieldNeeded) lastShieldNeed = ticks;

        if (!danger && ticks - lastDanger > releaseRoll.ticks(releaseDelay.intValue(), lastDanger)) {
            placed = 0; // the next danger gets a fresh block budget
            budgetOrigin = null;
            warned = false;
        }
        if (budgetOrigin != null && mc.player.position().distanceToSqr(budgetOrigin) > 1) {
            placed = 0; // you moved on: the blocks back there don't protect this spot
            budgetOrigin = null;
        }

        if (yieldToPlayer(danger, hp)) return;

        if (shielding) {
            if (ticks - lastShieldNeed > shieldReleaseRoll.ticks(releaseDelay.intValue(), lastShieldNeed) || !shieldInHand()) {
                stopShield();
                idle();
                return;
            }
            if (!canAct(hp)) return;
            holdShield();
            info = ticks - raiseTick < GuardMath.RAISE_TICKS ? "raising shield" : "shield";
            return;
        }

        if (!danger && wall.isEmpty() && pending == null) {
            idle();
            return;
        }

        // a wall in progress is for where you stood: moving away drops it
        if ((!wall.isEmpty() || pending != null) && wallOrigin != null && mc.player.position().distanceToSqr(wallOrigin) > 0.25) resetWall();

        if (!canAct(hp)) return;

        if (!wall.isEmpty() || pending != null) {
            stepWall();
            return;
        }
        if (!danger) {
            idle();
            return;
        }

        // a new answer to the danger
        boolean placedThreat = threats.stream().anyMatch(Threat::placed);
        int obsidian = countInHotbar(Items.OBSIDIAN);
        boolean mayWall = !respond.is("Shield") && obsidian > 0 && groundStill >= stillRoll.ticks(stillTime.intValue(), ticks - groundStill) && placed < maxBlocks.intValue()
                && !mc.player.isUsingItem() && ticks - planFailedTick >= 5;
        List<BlockPos> plan = List.of();
        float after = worst;
        if (mayWall) {
            // against a crystal already standing there is time for one block at most
            int budget = Math.min(obsidian, maxBlocks.intValue() - placed);
            if (placedThreat) budget = Math.min(budget, 1);
            Plan p = planWall(foes, red, budget);
            plan = p.cells();
            after = p.after();
            if (plan.isEmpty()) planFailedTick = ticks; // nothing helps here: don't run the whole search again next tick
        }
        // the planner rates the worst few spots; a seventh blast still hurts, so it counts against calling this safe
        if (threats.size() > PLAN_THREATS) after = Math.max(after, threats.get(PLAN_THREATS).damage());
        boolean safeAfter = after < dangerDamage.floatValue() && after < hp;
        // eating or drinking is a decision too: don't take the hands and then stand there (a lethal blast still gets the
        // shield). The guard already declined to interrupt it in startShield; this keeps the lock out of it as well.
        boolean mayShield = !respond.is("Obsidian") && shieldNeeded && shieldAvailable()
                && (!mc.player.isUsingItem() || worst >= hp);
        if (!plan.isEmpty() && (safeAfter || !mayShield)) {
            startWall(plan);
            return;
        }
        if (mayShield) {
            startShield();
            return;
        }
        // nothing to answer with
        giveBack(); // slot and view back to you while there is nothing to do
        releaseHands();
        String why = respond.is("Shield") ? "no shield"
                : obsidian == 0 ? "no obsidian"
                : placed >= maxBlocks.intValue() ? "block limit reached"
                : groundStill < stillRoll.ticks(stillTime.intValue(), ticks - groundStill) ? "moving"
                : mc.player.isUsingItem() ? "using an item"
                : mc.options.keyUse.isUnbound() ? "use key unbound"
                : "no spot for obsidian";
        info = "danger " + Math.round(worst) + ", " + why;
        if (warnings.get() && !warned && (worst >= hp || placedThreat)) {
            warned = true;
            Notifications.push(name, "in danger (" + Math.round(worst) + " damage), " + why, Notifications.Kind.WARNING);
        }
    }

    /** Ticks the hands are left to the player after they pick a slot of their own. */
    private static final int STAND_DOWN = 20;
    /** Ticks after a click of the player's own in which they are in a fight: more than slow clicking leaves between. */
    private static final int FIGHTING = 10;

    /**
     * The player's own hands come first. A slot they pick is where they want to be, whatever the danger: what was being
     * done is dropped and their slot kept. A hit of theirs, a block they are mining or placing only gives way to a
     * crystal that already stands there and could kill: a spot someone might use can wait until they are done.
     */
    private boolean yieldToPlayer(boolean danger, float hp) {
        hands.poll();
        if (hands.picked()) {
            standDownUntil = ticks + STAND_DOWN;
            ourSlot = -1; // their key is only handled later this tick: the slot held now still looks like ours
        }
        if (hands.attacked()) lastHit = ticks;
        boolean picked = ticks < standDownUntil;
        String work = ticks - lastHit <= FIGHTING ? "fighting" : PlayerActs.work();
        boolean leave = picked || !deadlyCrystal(hp) && pending == null && !shielding && work != null;
        if (!leave) return false;
        // a wall half built is dropped too: kept, it would leave them hitting with obsidian in hand
        stopShield();
        resetWall();
        giveBack();
        releaseHands();
        info = danger ? "danger " + Math.round(worst) + ", " + (picked ? "you switched slots" : work) : null;
        return true;
    }

    /** Whether a crystal already standing could kill, with no totem in hand to take it. */
    private boolean deadlyCrystal(float hp) {
        if (mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)
                || mc.player.getMainHandItem().is(Items.TOTEM_OF_UNDYING)) {
            return false;
        }
        for (Threat t : threats) if (t.placed() && t.damage() >= hp) return true;
        return false;
    }

    private void turn(float yaw, float pitch, boolean hold) {
        turnYaw = yaw;
        turnPitch = pitch;
        MouseSim.aim(yaw, pitch, profile(), hold);
    }

    private void stopOwnTurn() {
        if (!Float.isNaN(turnYaw) && !MouseSim.returning() && MouseSim.turningTo(turnYaw, turnPitch)) MouseSim.stop();
        turnYaw = Float.NaN;
    }

    /** Whether the hands are ours to use now (taking them when a blast could kill and Take over allows). */
    private boolean canAct(float hp) {
        if (mc.gui.screen() != null || mc.player.isDeadOrDying() || dev.erebus.client.module.render.Freecam.active() != null) return false;
        if (!holding) {
            if (InputLock.heldByOther(this)) {
                Object holder = InputLock.holder();
                if (takeOver.get() && deadlyCrystal(hp) && !(holder instanceof BlockClutch)
                        && !(holder instanceof AntiVoid) && !(holder instanceof AutoClutch)
                        && !(holder instanceof AutoTotem) && !(holder instanceof AutoPearlCatch)) { // those are saving
                    // you already, or taking you away from it
                    InputLock.take(this);
                    taken = true;
                } else {
                    info = "waiting: " + InputLock.holderName() + " has control";
                    return false;
                }
            } else if (!InputLock.tryClaim(this)) {
                return false;
            }
            holding = true;
        }
        return true;
    }

    /** Danger is over (or nothing to do): give back the slot, the view and the hands. */
    private void idle() {
        info = null;
        if (wall.isEmpty() && pending == null && !shielding) {
            giveBack();
            releaseHands();
        }
    }

    private void releaseHands() {
        if (holding) InputLock.release(this);
        holding = false;
        taken = false;
    }

    private void giveBack() {
        if (mc.player == null) return;
        if (InputLock.heldByOther(this)) return; // another module is working: given back once it lets go (idle)
        // only a slot this module picked: the player pressing their sword key must never be undone by the swap back
        if (originalSlot >= 0 && swapBack.get() && ourSlot >= 0 && InputSim.selectedSlot() == ourSlot
                && InputSim.selectedSlot() != originalSlot) {
            InputSim.returnSlot(originalSlot);
        }
        originalSlot = -1;
        ourSlot = -1;
        if (viewSaved) {
            if (lookBack.get()) MouseSim.returnTo(startYaw, startPitch, profile());
            else stopOwnTurn();
        }
        viewSaved = false;
    }

    private void saveState() {
        if (originalSlot < 0) originalSlot = InputSim.slotToGiveBack(taken);
        if (!viewSaved) {
            startYaw = mc.player.getYRot();
            startPitch = mc.player.getXRot();
            viewSaved = true;
        }
    }

    // =====================================================================================================
    // Tracking
    // =====================================================================================================

    private void track() {
        var p = mc.player;
        boolean still = p.onGround() && p.getDeltaMovement().horizontalDistanceSqr() < 0.0025 && Math.abs(p.getDeltaMovement().y) < 0.1;
        groundStill = still ? groundStill + 1 : 0;
        float yaw = p.getYRot(), pitch = p.getXRot();
        viewStill = yaw == lastYaw && pitch == lastPitch ? viewStill + 1 : 0;
        lastYaw = yaw;
        lastPitch = pitch;

        // own crystals: one that shows up where we were looking while holding crystals is ours
        if (p.getMainHandItem().is(Items.END_CRYSTAL) || p.getOffhandItem().is(Items.END_CRYSTAL)) {
            crystalInHandTick = ticks;
            if (Crosshair.current() instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK) {
                recentLooks.addLast(new long[]{b.getBlockPos().asLong(), ticks});
            }
        }
        while (!recentLooks.isEmpty() && ticks - recentLooks.peekFirst()[1] > 6) recentLooks.removeFirst();
        IntOpenHashSet alive = new IntOpenHashSet();
        for (EndCrystal c : mc.level.getEntitiesOfClass(EndCrystal.class, p.getBoundingBox().inflate(16), e -> !e.isRemoved())) {
            alive.add(c.getId());
            if (seenCrystals.add(c.getId()) && ticks - crystalInHandTick <= 6) {
                long base = BlockPos.containing(c.position()).below().asLong();
                for (long[] look : recentLooks) {
                    if (look[0] == base) {
                        ownCrystals.add(c.getId());
                        break;
                    }
                }
            }
        }
        if (seenCrystals.size() > 64) {
            seenCrystals.retainAll(alive);
            ownCrystals.retainAll(alive);
        }
    }

    private List<Player> foes() {
        List<Player> out = new ArrayList<>();
        // creative players are attackers too: their crystals hurt you even though an aura can't hurt them
        for (LivingEntity e : Targets.find(targetRange.get(), false, true, false, ignoreNames.get()).list()) {
            if (e instanceof Player pl) out.add(pl);
        }
        return out;
    }

    private static boolean armed(Player p) {
        return holdsAny(p.getMainHandItem()) || holdsAny(p.getOffhandItem());
    }

    private static boolean holdsAny(ItemStack s) {
        return s.is(Items.END_CRYSTAL) || s.is(Items.OBSIDIAN);
    }

    // =====================================================================================================
    // Danger
    // =====================================================================================================

    private boolean dangerous(float damage, float hp) {
        return damage >= dangerDamage.floatValue() || damage >= hp;
    }

    /** Every blast worth guarding against, worst first. */
    private List<Threat> scan(List<Player> foes, ExplosionDamage.Reduction red, float hp) {
        List<Threat> out = new ArrayList<>();
        if (foes.isEmpty()) return out;
        double reach = enemyReach.get();
        // crystals already standing that an opponent can hit
        for (EndCrystal c : mc.level.getEntitiesOfClass(EndCrystal.class, mc.player.getBoundingBox().inflate(12), e -> e.isAlive())) {
            if (ownCrystals.contains(c.getId())) continue;
            if (!reachedBy(foes, c.getBoundingBox(), reach)) continue;
            float d = ExplosionDamage.damage(mc.player, c.position(), ExplosionDamage.CRYSTAL_POWER, null, null, red);
            if (dangerous(d, hp)) out.add(new Threat(c.position(), BlockPos.containing(c.position()).below(), d, true));
        }
        // spots they could use; walking the box costs, so every third tick (standing crystals are checked every tick)
        if (ticks - potentialTick >= 3) { // 6.7 Hz is enough for spots they haven't placed yet; standing crystals are checked every tick
            potential = potentialSpots(foes, red, hp, reach);
            potentialTick = ticks;
        }
        for (Threat t : potential) {
            boolean taken = false;
            for (Threat o : out) if (o.base().equals(t.base())) taken = true;
            if (!taken) out.add(t);
        }
        out.sort(Comparator.comparingDouble(t -> -t.damage()));
        return out.size() > MAX_THREATS ? new ArrayList<>(out.subList(0, MAX_THREATS)) : out;
    }

    private List<Threat> potentialSpots(List<Player> foes, ExplosionDamage.Reduction red, float hp, double reach) {
        List<Threat> out = new ArrayList<>();
        List<Player> placers = new ArrayList<>();
        for (Player f : foes) if (!onlyArmed.get() || armed(f)) placers.add(f);
        if (placers.isEmpty()) return out;
        Vec3 me = mc.player.position();
        BlockPos feet = mc.player.blockPosition();
        List<Entity> entities = mc.level.getEntities((Entity) null, mc.player.getBoundingBox().inflate(SCAN_RADIUS + 3),
                e -> !e.isSpectator() && !e.isRemoved());
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dy = -4; dy <= 2; dy++) {
            for (int dx = -SCAN_RADIUS; dx <= SCAN_RADIUS; dx++) {
                for (int dz = -SCAN_RADIUS; dz <= SCAN_RADIUS; dz++) {
                    m.set(feet.getX() + dx, feet.getY() + dy, feet.getZ() + dz);
                    Vec3 center = new Vec3(m.getX() + 0.5, m.getY() + 1, m.getZ() + 0.5);
                    if (center.distanceToSqr(me) > 144) continue;
                    if (!reachedBy(placers, new AABB(m), reach)) continue;
                    BlockState s = mc.level.getBlockState(m);
                    boolean planned;
                    if (PlaceRules.isBase(s)) planned = false;
                    else if (assumeObsidian.get() && obsidianFitsForThem(m, entities)) planned = true;
                    else continue;
                    if (!mc.level.getBlockState(m.above()).isAir()) continue;
                    if (columnBlocked(m, entities)) continue;
                    if (!dangerous(ExplosionDamage.maxDamage(mc.player, center, ExplosionDamage.CRYSTAL_POWER, red), hp)) continue;
                    BlockPos base = m.immutable();
                    float d = ExplosionDamage.damage(mc.player, center, ExplosionDamage.CRYSTAL_POWER, planned ? base : null, null, red);
                    if (dangerous(d, hp)) out.add(new Threat(center, base, d, false));
                }
            }
        }
        return out;
    }

    /** Whether any of {@code who} has {@code box} within {@code reach} of their eyes. */
    private static boolean reachedBy(List<Player> who, AABB box, double reach) {
        for (Player p : who) {
            Vec3 eye = p.getEyePosition();
            double cx = clamp(eye.x, box.minX, box.maxX), cy = clamp(eye.y, box.minY, box.maxY), cz = clamp(eye.z, box.minZ, box.maxZ);
            if (eye.distanceToSqr(cx, cy, cz) <= reach * reach) return true;
        }
        return false;
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    /** Whether an opponent could put obsidian into {@code cell}: it's air or replaceable, nothing stands in it and it has a face to click. */
    private boolean obsidianFitsForThem(BlockPos cell, List<Entity> entities) {
        BlockState s = mc.level.getBlockState(cell);
        if (!s.isAir() && !(s.canBeReplaced() && s.getFluidState().isEmpty())) return false;
        AABB box = new AABB(cell);
        for (Entity e : entities) if (e.blocksBuilding && e.getBoundingBox().intersects(box)) return false;
        for (Direction d : Direction.values()) {
            // any solid face counts, a chest, a door or a waterlogged slab too: an opponent holding the block and
            // sneaking places against it without opening it (MC ServerPlayerGameMode.java:348-351). The guard plans
            // for what they can do, not for what its own clicks avoid.
            BlockState n = mc.level.getBlockState(cell.relative(d));
            if (!n.isAir() && !n.canBeReplaced()) return true;
        }
        return false;
    }

    /** Whether something stands in the two blocks a crystal on {@code base} would take (the server refuses the crystal then). */
    private static boolean columnBlocked(BlockPos base, List<Entity> entities) {
        AABB col = PlaceRules.crystalColumn(base);
        for (Entity e : entities) if (e.getBoundingBox().intersects(col)) return true;
        return false;
    }

    private boolean shieldWanted(float hp) {
        boolean placedThreat = false;
        for (Threat t : threats) placedThreat |= t.placed();
        if (placedThreat) return true;
        return switch (shieldWhen.get()) {
            case "Any danger" -> true;
            case "Lethal" -> worst >= hp;
            default -> false;
        };
    }

    // =====================================================================================================
    // Obsidian
    // =====================================================================================================

    private record Plan(List<BlockPos> cells, float after) {
    }

    /** How much a blast over the safe level counts next to the worst one, so closing one of several equal spots is progress. */
    private static final float EXCESS_WEIGHT = 0.25f;

    /**
     * Greedy: the candidate (a block or a two-high pillar beside you, or a dangerous crystal's cell) that lowers the
     * rating most, again and again, until you're safe, nothing helps by half a heart, or {@code budget} runs out. The
     * rating is the worst blast left plus a share of every blast's excess over the safe level: with several equally bad
     * spots around you no single block lowers the worst, yet each one closed is one the opponent no longer has.
     */
    private Plan planWall(List<Player> foes, ExplosionDamage.Reduction red, int budget) {
        float hp = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        float safe = Math.min(dangerDamage.floatValue(), hp);
        List<Threat> top = threats.size() > PLAN_THREATS ? threats.subList(0, PLAN_THREATS) : threats;
        BlockPos feet = BlockPos.containing(mc.player.getX(), mc.player.getY() + 0.2, mc.player.getZ());
        List<Entity> entities = mc.level.getEntities((Entity) null, mc.player.getBoundingBox().inflate(6), e -> !e.isSpectator() && !e.isRemoved());

        List<List<BlockPos>> units = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                BlockPos f = feet.offset(dx, 0, dz);
                if (!facesAnyThreat(f, top) && !facesAnyThreat(f.above(), top)) continue; // nowhere near a line to a blast
                units.add(List.of(f));
                units.add(List.of(f.above()));
                units.add(List.of(f, f.above()));
            }
        }
        for (Threat t : top) if (!t.placed()) units.add(List.of(t.base().above()));

        List<BlockPos> chosen = new ArrayList<>();
        Rating current = rate(chosen, top, foes, red, safe, Float.MAX_VALUE);
        float initial = current.worst();
        while (budget > 0 && current.worst() >= safe) {
            List<BlockPos> best = null;
            float bestScore = current.score() - 0.5f; // a block has to help by at least half a heart
            Rating bestRating = current;
            for (List<BlockPos> u : units) {
                if (u.size() > budget || !java.util.Collections.disjoint(u, chosen) || !feasible(u, chosen, entities)) continue;
                List<BlockPos> with = new ArrayList<>(chosen);
                with.addAll(u);
                float extra = 0.25f * (u.size() - 1); // a second block has to earn its place
                Rating r = rate(with, top, foes, red, safe, bestScore - extra);
                if (r.score() + extra < bestScore) {
                    best = u;
                    bestScore = r.score() + extra;
                    bestRating = r;
                }
            }
            if (best == null) break;
            chosen.addAll(best);
            budget -= best.size();
            current = bestRating;
        }
        return new Plan(chosen, chosen.isEmpty() ? initial : current.worst());
    }

    /** A set of blocks rated: the worst blast left, and the sum of every blast's damage over the safe level. */
    private record Rating(float worst, float excess) {
        float score() {
            return worst + EXCESS_WEIGHT * excess;
        }
    }

    /** Whether {@code cell} sits on your side of some blast: between you and it, roughly. */
    private boolean facesAnyThreat(BlockPos cell, List<Threat> top) {
        Vec3 me = mc.player.position().add(0, 0.9, 0);
        Vec3 c = Vec3.atCenterOf(cell).subtract(me);
        for (Threat t : top) {
            Vec3 d = t.center().subtract(me);
            if (c.dot(d) > 0.2 * c.length() * d.length()) return true;
        }
        return false;
    }

    /**
     * The blasts you'd still take with {@code solids} in place: every threat that can still happen, plus the crystals the
     * new blocks themselves would carry. Stops early once the score reaches {@code cutoff} (it can't win then).
     */
    private Rating rate(List<BlockPos> solids, List<Threat> top, List<Player> foes, ExplosionDamage.Reduction red, float safe,
                        float cutoff) {
        float worst = 0, excess = 0;
        Set<BlockPos> set = new HashSet<>(solids);
        for (Threat t : top) {
            if (!t.placed() && set.contains(t.base().above())) continue; // the crystal's cell is filled: no crystal there
            float d = solids.isEmpty() ? t.damage()
                    : ExplosionDamage.damageWithSolids(mc.player, t.center(), ExplosionDamage.CRYSTAL_POWER, solids, null, red);
            worst = Math.max(worst, d);
            excess += Math.max(0, d - safe);
            if (worst + EXCESS_WEIGHT * excess >= cutoff) return new Rating(worst, excess);
        }
        double reach = enemyReach.get();
        AABB me = mc.player.getBoundingBox();
        for (BlockPos p : solids) {
            BlockPos above = p.above();
            if (set.contains(above) || !mc.level.getBlockState(above).isAir()) continue;
            if (PlaceRules.crystalColumn(p).intersects(me)) continue;
            if (!reachedBy(foes, new AABB(p), reach)) continue;
            Vec3 center = new Vec3(p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5);
            float d = ExplosionDamage.damageWithSolids(mc.player, center, ExplosionDamage.CRYSTAL_POWER, solids, null, red);
            worst = Math.max(worst, d);
            excess += Math.max(0, d - safe);
            if (worst + EXCESS_WEIGHT * excess >= cutoff) return new Rating(worst, excess);
        }
        return new Rating(worst, excess);
    }

    /** Whether the cells of {@code unit} can go down in order, after {@code chosen}: empty, unobstructed, in reach, each with a face to click. */
    private boolean feasible(List<BlockPos> unit, List<BlockPos> chosen, List<Entity> entities) {
        Set<BlockPos> solidSoon = new HashSet<>(chosen);
        for (BlockPos c : unit) {
            if (failedCells.contains(c) || !cellFree(c, entities) || !inReach(c)) return false;
            if (!replaceable(c) && support(c, solidSoon) == null) return false;
            solidSoon.add(c);
        }
        return true;
    }

    private boolean cellFree(BlockPos c, List<Entity> entities) {
        BlockState s = mc.level.getBlockState(c);
        if (!s.isAir() && !replaceable(c)) return false;
        if (!PlaceRules.loadedAndInside(mc.level, c)) return false;
        AABB box = new AABB(c);
        for (Entity e : entities) if (e.blocksBuilding && e.getBoundingBox().intersects(box)) return false;
        return true;
    }

    /** A replaceable block (short grass, one snow layer) a block click replaces: clicked itself. */
    private boolean replaceable(BlockPos c) {
        BlockState s = mc.level.getBlockState(c);
        if (s.isAir() || !s.canBeReplaced() || !s.getFluidState().isEmpty()) return false;
        if (s.getBlock() instanceof SnowLayerBlock && s.getValue(SnowLayerBlock.LAYERS) != 1) return false;
        return !s.getShape(mc.level, c).isEmpty();
    }

    private boolean inReach(BlockPos c) {
        double r = mc.player.blockInteractionRange() - 0.3;
        return mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(c)) <= r * r;
    }

    /** The neighbour to click to put a block in {@code cell} (below first, then the sides, then above), or null. */
    private BlockPos support(BlockPos cell, Set<BlockPos> solidSoon) {
        for (Direction d : SUPPORT_ORDER) {
            BlockPos n = cell.relative(d);
            if (solidSoon.contains(n) || PlaceRules.clickableSolid(mc.level.getBlockState(n))) return n;
        }
        return null;
    }

    private static final Direction[] SUPPORT_ORDER = {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP};

    private void startWall(List<BlockPos> cells) {
        saveState();
        wall.addAll(cells);
        wallOrigin = mc.player.position();
        if (budgetOrigin == null) budgetOrigin = wallOrigin;
        failedCells.clear();
        info = "obsidian " + cells.size();
        stepWall();
    }

    private void stepWall() {
        info = "obsidian " + (wall.size() + (pending != null ? 1 : 0));
        if (pending != null) {
            BlockState s = mc.level.getBlockState(pending);
            if (!s.isAir() && !s.canBeReplaced()) { // it's down
                pending = null;
                placed++;
                wait = delay(placeDelay);
                return;
            }
            if (ticks - clickTick < 5) return; // the server's answer can take a few ticks
            failedCells.add(pending);
            pending = null;
            wall.clear(); // the rest may have stood on it
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        if (mc.player.isUsingItem()) return; // the game ignores clicks while eating or blocking
        BlockPos cell = wall.peekFirst();
        if (cell == null) return;
        BlockState s = mc.level.getBlockState(cell);
        if (!s.isAir() && !replaceable(cell)) { // filled meanwhile
            wall.pollFirst();
            return;
        }
        int slot = slotOf(Items.OBSIDIAN);
        if (slot < 0) {
            wall.clear();
            return;
        }
        BlockPos clickOn;
        Direction face;
        if (replaceable(cell)) {
            clickOn = cell;
            face = null;
        } else {
            clickOn = support(cell, Set.of());
            if (clickOn == null) {
                failedCells.add(cell);
                wall.pollFirst();
                return;
            }
            face = faceTowards(clickOn, cell);
        }
        switch (useOn(slot, clickOn, face)) {
            case CLICKED -> {
                pending = wall.pollFirst();
                clickTick = ticks;
            }
            case REFUSED -> {
                failedCells.add(cell);
                wall.pollFirst();
            }
            default -> {
            }
        }
    }

    private static Direction faceTowards(BlockPos from, BlockPos to) {
        for (Direction d : Direction.values()) {
            if (from.relative(d).equals(to)) return d;
        }
        return Direction.UP;
    }

    private enum Click { CLICKED, AIMING, REFUSED }

    /** Picks the slot, turns the crosshair onto {@code face} of {@code block} and presses use once the view has settled. */
    private Click useOn(int slot, BlockPos block, Direction face) {
        if (InputSim.selectedSlot() != slot) {
            InputSim.selectSlot(slot);
            ourSlot = slot;
            swapTick = ticks;
        }
        boolean onIt = Crosshair.hits(Crosshair.current(), block, face);
        if (!onIt || MouseSim.overshooting()) {
            if (aim == null || !block.equals(aimBlock) || face != aimFace || !Crosshair.hits(aim.yaw(), aim.pitch(), block, face)) {
                aim = Crosshair.solve(block, face, Crosshair.AimPoint.NEAREST, 0.12);
                aimBlock = block;
                aimFace = face;
            }
            if (aim == null) return onIt ? Click.AIMING : Click.REFUSED;
            turn(aim.yaw(), aim.pitch(), false);
            return Click.AIMING;
        }
        turn(mc.player.getYRot(), mc.player.getXRot(), true); // hold still for the settle
        // each rolled once per still streak or swap (Jitter.Held): the client-wide sub-tick jitter
        if (viewStill < settleRoll.ticks(settleTicks.intValue(), ticks - viewStill)) return Click.AIMING;
        if (ticks - swapTick < swapRoll.ticks(swapDelay.intValue(), swapTick)) return Click.AIMING;
        if (!InputSim.use()) return Click.REFUSED;
        MouseSim.stop();
        aim = null;
        return Click.CLICKED;
    }

    // =====================================================================================================
    // Shield
    // =====================================================================================================

    private boolean shieldAvailable() {
        if (mc.player.getOffhandItem().is(Items.SHIELD)) return harmlessSlot() >= 0;
        return slotOf(Items.SHIELD) >= 0;
    }

    private boolean shieldInHand() {
        return mc.player.getOffhandItem().is(Items.SHIELD) || mc.player.getMainHandItem().is(Items.SHIELD);
    }

    private void startShield() {
        // a gapple or a potion is a decision too: only a blast that could kill interrupts it
        if (mc.player.isUsingItem() && worst < mc.player.getHealth() + mc.player.getAbsorptionAmount()) return;
        saveState();
        resetWall();
        int slot;
        if (mc.player.getOffhandItem().is(Items.SHIELD)) {
            // use goes to the main hand first: hold something that does nothing on a right click
            slot = harmlessSlot();
        } else {
            slot = slotOf(Items.SHIELD);
        }
        if (slot < 0) return;
        if (InputSim.selectedSlot() != slot) {
            InputSim.selectSlot(slot);
            ourSlot = slot;
        }
        shielding = true;
        raiseTick = ticks;
        shieldYaw = Float.NaN;
        info = "shield";
        holdShield();
    }

    private void holdShield() {
        if (!mc.options.keyUse.isDown()) {
            InputSim.setKey(mc.options.keyUse, true);
            pressedUse = true;
        }
        if (!faceDanger.get() || threats.isEmpty()) return;
        double[] dirs = new double[threats.size() * 2];
        double[] weights = new double[threats.size()];
        Vec3 me = mc.player.position();
        for (int i = 0; i < threats.size(); i++) {
            Threat t = threats.get(i);
            dirs[i * 2] = t.center().x - me.x;
            dirs[i * 2 + 1] = t.center().z - me.z;
            weights[i] = t.damage() * (t.placed() ? 3 : 1); // a crystal already standing goes first
        }
        float yaw = mc.player.getYRot();
        float want = GuardMath.bestYaw(dirs, weights, yaw, SHIELD_MARGIN);
        shieldYaw = want;
        boolean turning = Math.abs(GuardMath.wrap(want - yaw)) > 2;
        // keep the crosshair off anything a right click would open (a chest, a door) whether or not the view is turning:
        // the shield's use key is held down, and one click on a chest drops it to the screen
        float pitch = mc.player.getXRot();
        if (Crosshair.current() instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && AnchorSequence.isClickable(mc.level.getBlockState(b.getBlockPos()))) pitch = -20;
        if (turning || pitch != mc.player.getXRot()) {
            turn(want, pitch, false);
        } else if (MouseSim.active() && !MouseSim.returning()) {
            MouseSim.stop();
        }
    }

    private void stopShield() {
        if (pressedUse && mc.options != null) InputSim.handBack(mc.options.keyUse);
        pressedUse = false;
        shielding = false;
        shieldYaw = Float.NaN;
    }

    /** A hotbar slot whose right click does nothing (empty, a sword, a totem), the held one first; -1 for none. */
    private int harmlessSlot() {
        int held = InputSim.selectedSlot();
        if (harmless(mc.player.getInventory().getItem(held))) return held;
        for (int i = 0; i < 9; i++) if (harmless(mc.player.getInventory().getItem(i))) return i;
        return -1;
    }

    private static boolean harmless(ItemStack s) {
        return s.isEmpty() || s.is(ItemTags.SWORDS) || s.is(Items.TOTEM_OF_UNDYING);
    }

    // =====================================================================================================
    // Helpers
    // =====================================================================================================

    private int slotOf(net.minecraft.world.item.Item item) {
        for (int i = 0; i < 9; i++) if (mc.player.getInventory().getItem(i).is(item)) return i;
        return -1;
    }

    private int countInHotbar(net.minecraft.world.item.Item item) {
        if (mc.player.isCreative()) return slotOf(item) >= 0 ? 64 : 0;
        int n = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (s.is(item)) n += s.getCount();
        }
        return n;
    }

    private int delay(NumberSetting base) {
        int extra = randomExtra.intValue();
        return Jitter.ticks(base.intValue() + (extra > 0 ? ThreadLocalRandom.current().nextInt(extra + 1) : 0));
    }

    private MouseSim.Profile profile() {
        MouseSim.Profile d = MouseSim.Profile.DEFAULT;
        return new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), d.ease(), d.curve(), 0f,
                d.overshootDeg(), d.overshootMin());
    }

    // =====================================================================================================
    // Render
    // =====================================================================================================

    @Override
    public void onRenderWorld(WorldRender ctx) {
        if (!showDanger.get() || mc.player == null || threats.isEmpty() && wall.isEmpty() && pending == null && !shielding) return;
        float hp = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        for (Threat t : threats) {
            int c = t.damage() >= hp ? 0xFFFF3B3B : t.placed() ? 0xFFFF7A3C : 0xFFFFC14D;
            AABB cell = new AABB(t.base().above());
            Visuals.brackets(cell.inflate(-0.25), Visuals.alpha(c, 0xC0), 1.6f);
            if (t.placed()) Visuals.ring(t.center(), 1.2, c, 1.6f);
        }
        for (BlockPos p : wall) Visuals.glowBox(new AABB(p), 0xFF60A5FA, 1.4f, 0x50);
        if (pending != null) Visuals.glowBox(new AABB(pending), 0xFF93C5FD, 1.8f, 0x80);
        if (shielding && !Float.isNaN(shieldYaw)) {
            // the arc the shield covers, at chest height
            Vec3 me = mc.player.getPosition(ctx.partialTick()).add(0, 1.0, 0);
            for (int a = -75; a <= 75; a += 15) {
                double r = Math.toRadians(shieldYaw + a);
                Vec3 p = me.add(-Math.sin(r) * 1.4, 0, Math.cos(r) * 1.4);
                Visuals.arc(me, p, 0.0, Visuals.alpha(0xFF60A5FA, 0x70), 1.2f);
            }
        }
    }

    @Override
    public void onRenderOverlay(dev.erebus.client.gui.Ui ui) {
        if (!showDanger.get() || !visuals() || threats.isEmpty() || mc.gui.hud.isHidden() || mc.player == null) return;
        Threat t = threats.get(0);
        float hp = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        String state = shielding ? "Shield up" : (!wall.isEmpty() || pending != null) ? "Walling" : t.damage() >= hp ? "Lethal" : "Danger";
        Visuals.label(ui, t.center().add(0, 1.2, 0), dev.erebus.client.render.font.Icon.TARGET, state,
                Math.round(t.damage()) + " dmg", t.damage() >= hp ? 0xFFFF3B3B : 0xFFFFC14D);
    }
}
