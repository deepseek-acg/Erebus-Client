package dev.erebus.client.module.combat;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.movement.BlockClutch;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Your own pearls, turned into hit crystals. When a pearl you threw by hand lands with an opponent close, this takes
 * the hands for one hit — a weapon swapped in, the camera turned onto them, a charged click — and tells Crystal Aura
 * the hit is going out in the same tick, so its whole hit crystal (obsidian, crystal, timed break) runs with its own
 * settings, even while the aura is off. One hit per pearl it follows. A pearl thrown while the previous hit's crystal
 * is running, or while the followed pearl is still in flight, is followed once the current hit finishes. The hands go
 * back as soon as the hit is sent, and the next landed pearl takes them back from Crystal Aura's chained hit.
 *
 * <p>The landing is read on the tick it happens (the teleport's jump, or standing on the pearl's spot), not a tick
 * later, and the weapon comes out while the pearl is still flying so it has charged by the time you land: the click
 * can go out on the first tick after the landing, instead of two or three.
 *
 * <p>CPvP Tweaks has it do the same after an elytra mace smash that doesn't throw them high enough for a crystal: one
 * sprinting hit when their hurt time ends, even while this module is off ({@link #afterSmash}).
 *
 * <p>Only pearls this module saw appear are followed: one already in the air when it is switched on, one Auto Pearl
 * Catch owns, or one thrown while another module has the hands (an Auto Pearl mace drop) is never taken over. Real
 * input only: the hotbar key, the attack key and the game's own attack step.
 */
public final class AutoHitCrystal extends Module {
    private enum Stage { IDLE, FLYING, SMASHED, ENGAGE }

    private static AutoHitCrystal instance;

    /** A full hit, and the game's own crit gate. */
    private static final float CHARGED = 0.9f;
    /** Longest a followed pearl may stay in the air before it is given up on. */
    private static final int FLIGHT_TIMEOUT = 120;
    /** Extra ticks after the reach wait to line the click up. */
    private static final int ENGAGE_SLACK = 20;
    /** Ticks after a smash before the camera turns to them for the next hit: Auto Mace is done by then. */
    private static final int AIM_AFTER = 3;
    /** Ticks before the hit after a smash that the sprint for it starts. */
    private static final int SPRINT_EARLY = 1;
    /** Longest that hit waits for a sprint. */
    private static final int SPRINT_WAIT = 6;

    private final NumberSetting range;
    private final BoolSetting targetMobs;
    private final ModeSetting weapon;
    private final BoolSetting waitCharge;
    private final BoolSetting weaponEarly;
    private final NumberSetting reachWait;
    private final RangeSetting turnSpeed;
    private final BoolSetting swapBack;

    private Stage stage = Stage.IDLE;
    private int ticks;
    private int stageTick;
    private int pearlId = -1;
    /** The tick the followed pearl first went missing: a landing then has a few ticks to show as the teleport. */
    private int goneTick = -1;
    private LivingEntity target;
    private int originalSlot = -1;
    private int ourSlot = -1;
    private int landedTick = -1;
    private boolean hitSent;
    /** The player picked a slot themselves while a pearl flew: the hand is theirs, no more early weapon. */
    private boolean handBack;
    /** Who a dive just smashed, while this hit is for them. */
    private SmashWatch smash;
    /** When forward and sprint went down for the hit after a smash, or -1 while they aren't held. */
    private int sprintFrom = -1;
    /** On only for the hit after a smash, not by the player. */
    private boolean borrowed;
    private Vec3 lastPos;
    private Vec3 lastPearlPos;
    private Object level;
    /** Own pearls already seen: older ones never trigger, and neither does one already handled. */
    private final Set<Integer> seen = new HashSet<>();

    public AutoHitCrystal() {
        super("Auto Hit Crystal", "Hits your opponent after you pearl to them, then follows up with a hit crystal. "
                + "Works even with Crystal Aura off.",
                Category.COMBAT);
        instance = this;
        group("Trigger");
        range = add(new NumberSetting("Range", "How close an opponent must be when your pearl lands, in blocks.",
                5, 1, 16, 0.5).unit(" blocks"));
        targetMobs = add(new BoolSetting("Target mobs", "Also target hostile mobs.", false));

        group("Hit");
        weapon = add(new ModeSetting("Weapon", "Weapon to hit with. Keep: only hit with the weapon already in hand.",
                "Sword", "Sword", "Axe", "Any", "Keep"));
        waitCharge = add(new BoolSetting("Wait for charge", "Only hit with a charged weapon, for full damage and a crit while falling.", true));
        weaponEarly = add(new BoolSetting("Weapon early", "Take out your weapon while the pearl is still flying, so "
                + "it's charged by the time you land. Skipped while Trigger Bot has a target.", true));
        reachWait = add(new NumberSetting("Reach wait", "Ticks to wait for the opponent to come into reach after landing.", 20, 5, 60, 1).unit(" ticks"));

        group("Camera");
        turnSpeed = add(new RangeSetting("Turn speed", "How fast the camera turns, in degrees per second. It starts "
                + "fast and slows down as it lines up.", 400, 2000, 50, 3000, 10).unit("°/s").logScale());

        group("Items");
        swapBack = add(new BoolSetting("Swap back", "Return to your previous slot if the hit is cancelled before it lands.", true));
        advanced("Weapon early", "Reach wait");
    }

    @Override
    public String modernOnly() {
        return "1.8 servers have no end crystals.";
    }

    @Override
    protected boolean lent() {
        return borrowed;
    }

    @Override
    protected void onEnable() {
        ticks = 0;
        stageTick = 0;
        landedTick = -1;
        pearlId = -1;
        goneTick = -1;
        target = null;
        originalSlot = -1;
        ourSlot = -1;
        hitSent = false;
        lastPearlPos = null;
        stage = Stage.IDLE;
        info = null;
        seen.clear();
        level = mc.level;
        lastPos = mc.player == null ? null : mc.player.position();
        snapshotPearls();
    }

    @Override
    protected void onDisable() {
        // put the camera and (if the hit never went out) the slot back, unless someone else has the hands by now. The
        // early weapon comes back too: a pearl still in the air has no hit to keep it for.
        if (!InputLock.heldByOther(this)) {
            if (stage == Stage.ENGAGE && MouseSim.active() && !MouseSim.returning()) MouseSim.stop();
            if (!hitSent) {
                if (stage == Stage.FLYING || stage == Stage.SMASHED) undoPreSwap();
                else restoreSlot();
            }
        }
        InputLock.release(this);
        resetIdle();
        borrowed = false;
    }

    @Override
    public void onPreTick() {
        run();
        if (borrowed && stage == Stage.IDLE) setEnabled(false, false);
    }

    private void run() {
        if (mc.player == null || mc.level == null) {
            InputLock.release(this);
            resetIdle();
            return;
        }
        if (level != mc.level) { // a new world: an armed pearl id means nothing here
            // entity ids are reused from world to world: forget the old ones first, so the snapshot abort() takes of
            // the pearls already in this world (thrown before you got here) is kept, and none of them arms it
            seen.clear();
            level = mc.level;
            abort();
            snapshotPearls(); // pearls already in this world are not new triggers
            lastPos = mc.player.position();
            return;
        }
        if (stage == Stage.ENGAGE && InputLock.lost(this)) {
            // someone the player triggered took the hands: drop it without turning the camera under them
            resetIdle();
            return;
        }
        ticks++;
        Vec3 pos = mc.player.position();
        if (lastPos == null) lastPos = pos;
        Vec3 before = lastPos;
        lastPos = pos;
        if (mc.player.isDeadOrDying()) {
            abort();
            return;
        }
        if (stage == Stage.ENGAGE && (mc.gui.screen() != null || Freecam.active() != null)) {
            fail("the hands are no longer free");
            return;
        }
        switch (stage) {
            case IDLE -> watch();
            case FLYING -> {
                fly(before, pos);
                // the landing tick is the race: start the hit in it rather than spending the next one getting ready
                if (stage == Stage.ENGAGE) engage();
            }
            case SMASHED -> {
                smashed();
                if (stage == Stage.ENGAGE) engage();
            }
            case ENGAGE -> {
                if (smash != null) smash.tick();
                engage();
            }
        }
    }

    /** The hit went out: the hands go back, so Crystal Aura can take them on its next tick. */
    @Override
    public void onTick() {
        if (!hitSent) return;
        hitSent = false;
        if (MouseSim.active() && !MouseSim.returning() && !InputLock.heldByOther(this)) MouseSim.stop();
        InputLock.release(this);
        resetIdle(); // stay on, listening for the next pearl
        if (borrowed) setEnabled(false, false);
    }

    // =====================================================================================================
    // Watching the pearl
    // =====================================================================================================

    /** A new pearl of ours arms the module; everything already seen never does. */
    private void watch() {
        boolean auraHands = CrystalAura.holdsHands();
        for (ThrownEnderpearl e : ownPearls()) {
            if (seen.contains(e.getId())) continue;
            if (e.isRemoved()) {
                seen.add(e.getId());
                continue;
            }
            // Auto Pearl Catch owns its catch pearl; another module holding the hands threw a pearl of its own (an Auto
            // Pearl mace drop). Auto Pearl's chase is like a throw of yours: it gets you there, the rest is open.
            // Crystal Aura's chained hit holds the hands after our last hit, and the next pearl is still ours.
            boolean follow = AutoHitRules.followNewPearl(AutoPearlCatch.ownsPearl(e.getId()),
                    InputLock.heldByOther(this) && !AutoPearl.chasing(), auraHands);
            seen.add(e.getId());
            if (!follow) continue;
            stage = Stage.FLYING;
            stageTick = ticks;
            pearlId = e.getId();
            goneTick = -1;
            lastPearlPos = e.position();
            info = "pearl in flight";
            return;
        }
    }

    private void fly(Vec3 before, Vec3 pos) {
        var pearl = mc.level.getEntity(pearlId);
        boolean gone = pearl == null || pearl.isRemoved();
        if (pearl != null) lastPearlPos = pearl.position();
        // the pearl puts you where it was: a landing is a jump onto it, or simply standing on its spot (a short throw
        // jumps less than a block, so the jump alone can miss it). A pearl a crystal knocked out of the air away from
        // you, or a plugin teleport while it flies, is neither.
        double jump = before == null ? 0 : pos.distanceTo(before);
        double toPearl = lastPearlPos == null ? Double.MAX_VALUE : mc.player.position().distanceTo(lastPearlPos);
        boolean jumped = jump > Math.max(1.6, mc.player.getDeltaMovement().length() * 2 + 0.6);
        if (gone) {
            if (goneTick < 0) goneTick = ticks;
            // the teleport and the removal arrive together: the jump, or being at the pearl, is the landing now.
            // Waiting a tick for the removal to "settle" was a tick of the module doing nothing after it had landed.
            if (jumped || toPearl <= 2) {
                land();
                return;
            }
            // a tick in, the teleport's own position has landed: a short throw (or one whose jump was too small to tell
            // from walking) is a landing too, at the same 4 blocks the old wait accepted
            if (ticks - goneTick >= 1 && toPearl <= 4) {
                land();
                return;
            }
            if (ticks - goneTick > 4) { // gone without you: a crystal or a despawn, not a landing
                undoPreSwap();
                resetIdle();
                return;
            }
        } else {
            if (jumped && toPearl <= 4) {
                land(); // the teleport showed first; the removal packet can be a tick behind
                return;
            }
            preSwap();
        }
        if (ticks - stageTick > FLIGHT_TIMEOUT) {
            undoPreSwap();
            resetIdle();
            return;
        }
        info = "pearl in flight";
    }

    /**
     * Puts the weapon in hand while the pearl is still flying, so it is out and charged the tick you land. The pearl
     * has left your hand already; nothing in it is being used for the throw. Another module's hands, an open screen,
     * an item in use (eating, blocking) or the use key held (a second pearl) leave the slot alone.
     */
    private void preSwap() {
        // Crystal Aura's chained hit only blocks the early weapon while the aura actually holds the hands (below); with
        // its hands free the next pearl can still charge its weapon during the flight.
        if (!weaponEarly.get() && stage == Stage.FLYING || handBack || InputLock.heldByOther(this)) return;
        // a few ticks in, not at once: holding use keeps throwing, and a second tap on its own delay still goes out
        // (after a smash: once Auto Mace has put its mace away)
        if (ticks - stageTick < (stage == Stage.FLYING ? 4 : 3)) return;
        if (mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed() || mc.player.isUsingItem() || mc.player.isHandsBusy()) return;
        // a held use key is another pearl; a held attack key is mining or fighting, and neither is ours to take
        if (mc.options.keyUse.isDown() || mc.options.keyAttack.isDown()) return;
        if (TriggerBot.aimTarget() != null) return; // it would swing the sword mid-flight and spend the charge
        if (weaponOk(mc.player.getMainHandItem())) return;
        if (originalSlot >= 0 && ourSlot >= 0 && InputSim.selectedSlot() != ourSlot) {
            // the player picked another slot: their hand is theirs again, and what they had is no longer owed back
            handBack = true;
            originalSlot = -1;
            ourSlot = -1;
            return;
        }
        int slot = weaponSlot();
        if (slot < 0 || InputSim.selectedSlot() == slot) return;
        if (originalSlot < 0) originalSlot = InputSim.selectedSlot();
        InputSim.selectSlot(slot);
        ourSlot = slot;
    }

    /**
     * Takes the early weapon back out: our own swap, not a Swap back, so it goes back even with Swap back off. Another
     * module with the hands, or the player's own slot pick, leaves the slot alone.
     */
    private void undoPreSwap() {
        if (mc.player == null || InputLock.heldByOther(this)) return;
        if (originalSlot < 0 || ourSlot < 0) return;
        if (InputSim.selectedSlot() == ourSlot && ourSlot != originalSlot) InputSim.returnSlot(originalSlot);
    }

    private void land() {
        // Pearls from other modules are ignored when they appear. Crystal Aura holding the hands for the hit crystal
        // after the previous hit is our own chain: this pearl is the player's next hit and takes them back.
        boolean auraHands = CrystalAura.holdsHands();
        if (!AutoHitRules.canStart(InputLock.heldByOther(this), auraHands)) {
            undoPreSwap();
            resetIdle();
            return;
        }
        if (mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed() || mc.player.isSpectator() || Freecam.active() != null) {
            undoPreSwap();
            resetIdle();
            return;
        }
        target = pickTarget();
        if (target == null) {
            undoPreSwap(); // landed for nothing: the weapon that came out early goes back
            resetIdle(); // landed, but nobody close enough: nothing to do and nothing to say
            return;
        }
        if (!begin()) {
            undoPreSwap();
            resetIdle();
        }
    }

    /** Takes the hands for a hit on {@link #target}. False while another module needs them. */
    private boolean begin() {
        if (!InputLock.tryClaim(this)) {
            if (!CrystalAura.holdsHands()) return false;
            InputLock.take(this); // the next hit takes the hands back from Crystal Aura's chained hit
        }
        // a weapon put in hand during the flight already recorded the slot you had: keep that record
        if (originalSlot < 0) originalSlot = InputSim.selectedSlot();
        stage = Stage.ENGAGE;
        stageTick = ticks;
        landedTick = ticks;
        info = null;
        // engage() swaps it in (this tick when it can); a weapon that doesn't exist is worth saying now
        if (!weaponOk(mc.player.getMainHandItem()) && weaponSlot() < 0) {
            fail(weapon.is("Keep") ? "no weapon in hand" : "no " + weaponName() + " in your hotbar");
        }
        return true;
    }

    // =====================================================================================================
    // After a smash
    // =====================================================================================================

    /** Whether someone you smash is someone this would hit. */
    static boolean wouldHit(LivingEntity le) {
        return le instanceof Player p ? !TriggerBot.spared(p) : instance != null && instance.targetMobs.get();
    }

    /**
     * A dive's smash went out (CPvP Tweaks): hits them again once they can be hurt, unless the smash throws them high
     * enough for a crystal or something hurts them first. Works while this is off, for that one hit.
     */
    static void afterSmash(SmashWatch smash) {
        AutoHitCrystal m = instance;
        if (m == null || m.stage != Stage.IDLE) return;
        if (!m.isEnabled()) {
            m.setEnabled(true, false);
            if (!m.isEnabled()) return;
            m.borrowed = true;
        }
        m.smash = smash;
        m.target = smash.target();
        m.stage = Stage.SMASHED;
        m.stageTick = m.ticks;
    }

    private void smashed() {
        smash.tick();
        // gliding off, eating, in a menu or on another item: what comes next is the player's
        boolean theirs = mc.player.isFallFlying() || mc.player.isUsingItem() || handBack || mc.gui.screen() != null
                || !mc.mouseHandler.isMouseGrabbed() || Freecam.active() != null;
        SmashPlan.After next = theirs || !targetValid() ? SmashPlan.After.LEAVE : smash.next(CrystalAura.holdsHands());
        switch (next) {
            case LEAVE -> {
                if (!InputLock.heldByOther(this) && MouseSim.active() && !MouseSim.returning()) MouseSim.stop();
                undoPreSwap();
                resetIdle();
            }
            case WAIT -> {
                preSwap();
                // the turn takes longer than they are down for: start it now, unless Crystal Aura is aiming
                if (ticks - stageTick >= AIM_AFTER && !InputLock.heldByOther(this)) aimAtTarget();
            }
            case HIT -> {
                if (begin()) landedTick = ticks + Math.max(0, smash.hurtTicksLeft()); // the waits count from then
            }
        }
    }

    /** Sprints into the hit after a smash: a sprinting hit throws them up, a standing one hardly does. */
    private void sprintIn() {
        if (sprintFrom < 0 && !smash.liftable(SPRINT_EARLY) || BlockClutch.holdsMovementKeys()) return;
        InputSim.setKey(mc.options.keyUp, true);
        InputSim.setKey(mc.options.keySprint, true);
        if (sprintFrom < 0) sprintFrom = ticks;
    }

    private void letGoOfSprint() {
        if (sprintFrom < 0) return;
        sprintFrom = -1;
        if (mc.gui.screen() != null || BlockClutch.holdsMovementKeys()) return;
        InputSim.handBack(mc.options.keyUp);
        InputSim.handBack(mc.options.keySprint);
    }

    // =====================================================================================================
    // The hit
    // =====================================================================================================

    private void engage() {
        // an earlier click or slot pick is queued for this tick (Crystal Aura's last click before it pauses): let it go
        // out under the hand it was queued for, and start next tick instead of swapping the slot under it
        if (InputSim.clickOrSlotQueued()) return;
        if (!targetValid()) {
            fail("the opponent is gone");
            return;
        }
        if (!weaponOk(mc.player.getMainHandItem())) {
            int slot = weaponSlot();
            if (slot < 0) {
                fail(weapon.is("Keep") ? "no weapon in hand" : "no " + weaponName() + " in your hotbar");
                return;
            }
            if (InputSim.selectedSlot() != slot) {
                InputSim.selectSlot(slot);
                ourSlot = slot;
            }
            info = "switching weapon";
            return; // the game puts it in hand this tick
        }
        if (smash != null) sprintIn();
        double reach = reachTo(target);
        if (reach > mc.player.entityInteractionRange()) {
            info = "waiting for reach";
            MouseSim.aim(viewYaw(target), viewPitch(target), profile(), false);
            if (ticks - landedTick > reachWait.intValue()) fail(target.getName().getString() + " stayed out of reach");
            return;
        }
        aimAtTarget();
        if (ticks - landedTick > reachWait.intValue() + ENGAGE_SLACK) {
            fail("couldn't get a clean hit on " + target.getName().getString());
            return;
        }
        // after a smash it always waits: only a charged hit gets the sprint's extra knockback
        if ((waitCharge.get() || smash != null) && LegacyMode.charge(mc.player) <= CHARGED) {
            info = "charging";
            return;
        }
        if (smash != null) {
            if (!smash.liftable(0)) {
                info = smash.hurtTicksLeft() > 0 ? "waiting out their hurt time" : "waiting for them to land";
                return;
            }
            if (!mc.player.isSprinting() && sprintFrom >= 0 && ticks - sprintFrom < SPRINT_EARLY + SPRINT_WAIT) {
                info = "starting a sprint";
                return;
            }
        }
        if (!handsReady()) return;
        if (!Crosshair.hits(Crosshair.current(), target)) {
            info = "lining up";
            return;
        }
        if (mc.options.keyAttack.isUnbound()) {
            fail("the attack key has no bind"); // don't arm the aura for a hit that can't go out
            return;
        }
        // The chain may still be live from the previous hit: chain() retargets it for this hit and extends the window,
        // and the aura pauses its old spot while this module holds the hands.
        // before the click: it has to be listening when the attack goes out
        String why = smash != null ? CrystalAura.chainAfterSmash(target) : CrystalAura.chain(target);
        if (why != null) chat("hit without the crystal: " + why);
        if (!InputSim.click(mc.options.keyAttack)) {
            fail("the attack key has no bind");
            return;
        }
        hitSent = true;
        info = null;
    }

    private void aimAtTarget() {
        Crosshair.Aim aim = Crosshair.solve(target, Crosshair.AimPoint.NEAREST);
        if (aim != null) MouseSim.aim(aim.yaw(), aim.pitch(), profile(), true);
        else MouseSim.aim(viewYaw(target), viewPitch(target), profile(), false);
    }

    /** Ends the attempt before the hit: say why, put the hands back and wait for the next pearl. */
    private void fail(String why) {
        if (smash == null) chat(why); // after a smash it is a bonus: nobody asked for this one
        if (!InputLock.heldByOther(this)) {
            if (MouseSim.active() && !MouseSim.returning()) MouseSim.stop();
            restoreSlot();
        }
        InputLock.release(this);
        resetIdle();
    }

    /** Goes back to the player's slot, unless they picked another one or there was no swap of ours to undo. */
    private void restoreSlot() {
        if (!swapBack.get() || mc.player == null || originalSlot < 0 || ourSlot < 0) return;
        if (InputSim.selectedSlot() == ourSlot && InputSim.selectedSlot() != originalSlot) {
            InputSim.returnSlot(originalSlot);
        }
    }

    /** Drops everything without touching the slot: a death or a world change. */
    private void abort() {
        if (stage == Stage.ENGAGE && !InputLock.heldByOther(this) && MouseSim.active() && !MouseSim.returning()) {
            MouseSim.stop();
        }
        InputLock.release(this);
        resetIdle();
    }

    private void resetIdle() {
        stage = Stage.IDLE;
        pearlId = -1;
        goneTick = -1;
        lastPearlPos = null;
        target = null;
        smash = null;
        letGoOfSprint();
        hitSent = false;
        handBack = false;
        originalSlot = -1;
        ourSlot = -1;
        landedTick = -1;
        stageTick = ticks;
        info = null;
        // The pearl just handled is already in seen. A later pearl still in the air stays unseen so the next watch()
        // follows it; pearls that predate enable or a world change are snapshotted there.
    }

    // =====================================================================================================
    // Helpers
    // =====================================================================================================

    private void snapshotPearls() {
        for (ThrownEnderpearl e : ownPearls()) seen.add(e.getId());
    }

    private List<ThrownEnderpearl> ownPearls() {
        if (mc.player == null || mc.level == null) return List.of();
        return mc.level.getEntitiesOfClass(ThrownEnderpearl.class, mc.player.getBoundingBox().inflate(64),
                e -> e.getOwner() == mc.player && !e.isRemoved());
    }

    /** The best opponent close to where the pearl put you: the one you're looking at, then the nearest. */
    private LivingEntity pickTarget() {
        Targets.Found found = Targets.find(range.get(), targetMobs.get(), false, false, "");
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity le : found.list()) {
            if (le instanceof Player p && TriggerBot.spared(p)) continue;
            if (le.isPassenger()) continue;
            double score = Targets.angleTo(le) * 0.5 + mc.player.distanceTo(le) * 2;
            if (score < bestScore) {
                bestScore = score;
                best = le;
            }
        }
        return best;
    }

    private boolean targetValid() {
        return target != null && target.isAlive() && !target.isDeadOrDying() && !target.isRemoved()
                && target.level() == mc.level && mc.player.distanceTo(target) <= range.get() + 16;
    }

    private int weaponSlot() {
        if (weapon.is("Keep")) return -1;
        int any = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (weapon.is("Sword") && s.is(ItemTags.SWORDS)) return i;
            if (weapon.is("Axe") && s.is(ItemTags.AXES)) return i;
            if (any < 0 && Targets.weapon(s)) any = i;
        }
        return any;
    }

    private boolean weaponOk(ItemStack s) {
        if (weapon.is("Keep")) return Targets.weapon(s);
        if (weapon.is("Sword")) return s.is(ItemTags.SWORDS);
        if (weapon.is("Axe")) return s.is(ItemTags.AXES);
        return Targets.weapon(s);
    }

    private String weaponName() {
        return switch (weapon.get()) {
            case "Axe" -> "axe";
            case "Any", "Keep" -> "weapon";
            default -> "sword";
        };
    }

    private boolean handsReady() {
        if (mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed()) return false;
        if (mc.player.isUsingItem() || mc.player.isHandsBusy()) return false;
        // another module's click or slot pick queued for this tick would share the click or change the hand under it
        if (InputSim.clickOrSlotQueued()) return false;
        // the game drops an attack click right after a swing at nothing
        return ((dev.erebus.client.mixin.MinecraftAccess) mc).erebus$missTime() <= 0;
    }

    /** From your eyes to the nearest point of their hitbox: how the game measures attack reach. */
    private static double reachTo(LivingEntity le) {
        return Math.sqrt(le.getBoundingBox().distanceToSqr(mc.player.getEyePosition()));
    }

    private static float viewYaw(LivingEntity le) {
        Vec3 to = le.getBoundingBox().getCenter().subtract(mc.player.getEyePosition());
        return (float) Math.toDegrees(Math.atan2(-to.x, to.z));
    }

    private static float viewPitch(LivingEntity le) {
        Vec3 to = le.getBoundingBox().getCenter().subtract(mc.player.getEyePosition());
        return (float) Math.toDegrees(-Math.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)));
    }

    private MouseSim.Profile profile() {
        return new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), 16f, 0.06f, 0f, 0f, 1e9f);
    }

    @Override
    public String suffix() {
        if (info != null) return info;
        return switch (stage) {
            case FLYING -> "pearl in flight";
            case SMASHED -> "smash";
            case ENGAGE -> target == null ? "hit" : target.getName().getString();
            case IDLE -> null;
        };
    }
}
