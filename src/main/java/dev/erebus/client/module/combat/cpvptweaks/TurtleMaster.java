package dev.erebus.client.module.combat.cpvptweaks;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.CursorLock;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.input.PlayerActs;
import dev.erebus.client.input.SlotGuard;
import dev.erebus.client.mixin.ContainerScreenAccess;
import dev.erebus.client.module.combat.AutoPot;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Turtle Master: when the totem count falls below the threshold, borrows the least used hotbar slot for a Turtle
 * Master splash potion, uses it, and puts the original hotbar item back afterwards. All real input.
 */
final class TurtleMaster extends CPvPSubmodule {
    private enum Phase { IDLE, OPENING, MOVING, PRESS, CLOSING, AIMING, HOLDING, WAIT_REVERT }

    private enum InvAction { NONE, PUT_IN, RESTORE }

    private final BoolSetting toggle;
    private final NumberSetting totemsBelow;
    private final RangeSetting triggerDelay;

    private Phase phase = Phase.IDLE;
    private InvAction invAction = InvAction.NONE;
    private int wait, openTicks, steps, step, pressTries;
    private int targetSlot = -1, sourceIndex = -1, originalSlot = -1;
    private ItemStack savedOriginal = ItemStack.EMPTY;
    private boolean swapped, openedByUs, pending, turned, used;
    private double[] from, to;
    private float startYaw, startPitch, aimYaw, aimPitch;
    private MouseSim.Profile turnProfile = MouseSim.Profile.DEFAULT;
    private MouseSim.Profile backProfile = MouseSim.Profile.DEFAULT;
    private long actAt, cooldownUntil, aimStartedAt;
    private boolean sneaking, useHeldBack;
    private int sneakTicks;
    private String why;

    TurtleMaster(CPvPTweaks parent) {
        super(parent);
        toggle = parent.addSub(new BoolSetting("Turtle Master", "Throw a Turtle Master potion when you're low on "
                + "totems. Takes one from your inventory if it has to, and puts your hotbar back afterwards.", true));
        totemsBelow = parent.addSub(new NumberSetting("Totems below", "Use a Turtle Master potion when you have fewer "
                + "totems than this. 0 turns it off.", 1, 0, 10, 1).visibleWhen(toggle::get));
        triggerDelay = parent.addSub(new RangeSetting("Trigger delay", "Reaction time before using Turtle Master, in "
                + "milliseconds.", 40, 120, 0, 500, 5).unit(" ms").visibleWhen(toggle::get));
    }

    boolean isOn() {
        return toggle.get();
    }

    String status() {
        return isOn() ? why : null;
    }

    void onEnable() {
        if (swapped) {
            // a revert paused when the module was switched off: finish it now
            phase = Phase.WAIT_REVERT;
            wait = 0;
            why = "reverting";
            pending = false;
            openedByUs = false;
            invAction = InvAction.NONE;
            sneaking = false;
            useHeldBack = false;
            sneakTicks = 0;
        } else {
            clearAll();
        }
        InputLock.release(this);
    }

    void disable() {
        boolean pendingRevert = swapped && mc.player != null && mc.level != null
                && !mc.player.isDeadOrDying() && !mc.player.isSpectator();
        if (openedByUs && mc.gui.screen() instanceof InventoryScreen) {
            InputSim.closeScreen();
            KeyMapping.setAll();
        }
        CursorLock.release(this);
        int pick = SlotGuard.release(this);
        if (mc.player != null && mc.gui.screen() == null) {
            if (pick >= 0) InputSim.selectSlot(pick);
            else restoreSelection();
        } else if (pick >= 0) {
            originalSlot = pick;
        }
        if (turned && mc.player != null) {
            if (backProfile != null) MouseSim.returnTo(startYaw, startPitch, backProfile, 0, this);
            else stopOurTurn();
        }
        restoreSneak();
        restoreUse();
        InputLock.release(this);
        if (pendingRevert) {
            // keep the borrowed-slot state; the revert resumes when the module is on again
            phase = Phase.WAIT_REVERT;
            wait = 10;
            why = "reverting";
            pending = false;
            openedByUs = false;
            invAction = InvAction.NONE;
            turned = false; // the view return is already running
        } else {
            clearAll();
        }
    }

    /** Drops everything without touching the camera; keeps a borrowed slot for the next tick after an error. */
    void reset() {
        if (openedByUs && mc.gui.screen() instanceof InventoryScreen) {
            InputSim.closeScreen();
            KeyMapping.setAll();
        }
        CursorLock.release(this);
        int pick = SlotGuard.release(this);
        if (pick >= 0 && mc.player != null && mc.gui.screen() == null) InputSim.selectSlot(pick);
        if (turned) stopOurTurn();
        restoreSneak();
        restoreUse();
        InputLock.release(this);
        boolean keepRevert = swapped && mc.player != null && mc.level != null && mc.gameMode != null
                && !mc.player.isDeadOrDying() && !mc.player.isSpectator();
        if (keepRevert) {
            phase = Phase.WAIT_REVERT;
            wait = 10;
            why = "reverting";
            pending = false;
            openedByUs = false;
            invAction = InvAction.NONE;
        } else {
            clearAll();
            cooldownUntil = 0;
        }
    }

    private void restoreSelection() {
        if (mc.player == null || mc.gui.screen() != null) return;
        if (originalSlot >= 0 && targetSlot >= 0 && originalSlot != targetSlot
                && InputSim.selectedSlot() == targetSlot) {
            InputSim.selectSlot(originalSlot);
        }
    }

    private void stopOurTurn() {
        MouseSim.stopReturn(this);
        if (MouseSim.active() && (MouseSim.aimingAt(aimYaw, aimPitch) || MouseSim.turningTo(aimYaw, aimPitch))) {
            MouseSim.stop();
        }
    }

    private void clearSequence() {
        invAction = InvAction.NONE;
        openedByUs = false;
        pending = false;
        turned = false;
        used = false;
        swapped = false;
        targetSlot = sourceIndex = originalSlot = -1;
        savedOriginal = ItemStack.EMPTY;
        wait = openTicks = steps = step = pressTries = 0;
        from = to = null;
    }

    private void clearAll() {
        phase = Phase.IDLE;
        clearSequence();
        sneaking = false;
        useHeldBack = false;
        sneakTicks = 0;
        why = null;
    }

    // =====================================================================================================
    // Each tick
    // =====================================================================================================

    void tick() {
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            reset();
            return;
        }
        if (phase == Phase.WAIT_REVERT) {
            waitRevert();
            return;
        }
        if (phase != Phase.IDLE && InputLock.lost(this)) {
            if (swapped) deferRevert();
            else abandon();
            return;
        }
        if (!toggle.get()) {
            if (swapped) {
                // switched off mid-swap: finish putting the slot back, but do not start a throw
                switch (phase) {
                    case AIMING, HOLDING -> startRestore();
                    case IDLE -> {
                        phase = Phase.WAIT_REVERT;
                        wait = 0;
                    }
                    case OPENING -> opening();
                    case MOVING -> moving();
                    case PRESS -> press();
                    case CLOSING -> closing();
                    default -> {
                    }
                }
                return;
            }
            if (phase != Phase.IDLE) disable();
            else {
                pending = false;
                why = null;
            }
            return;
        }
        switch (phase) {
            case OPENING -> opening();
            case MOVING -> moving();
            case PRESS -> press();
            case CLOSING -> closing();
            case AIMING -> aiming();
            case HOLDING -> holding();
            default -> idle();
        }
    }

    private void idle() {
        why = null;
        if (!canAct()) {
            pending = false;
            return;
        }
        if (mc.gui.screen() != null) {
            pending = false;
            return;
        }
        long now = System.currentTimeMillis();
        if (now < cooldownUntil) {
            pending = false;
            return;
        }
        int below = totemsBelow.intValue();
        if (below <= 0) {
            pending = false;
            return;
        }
        int totems = countTotems();
        boolean effect = turtleActive(mc.player);
        if (totems >= below || effect) {
            pending = false;
            return;
        }
        int hot = bestTurtleSlot(0, 9);
        int inv = hot < 0 ? bestTurtleSlot(9, 36) : -1;
        if (!CPvPMath.turtleTriggered(hot >= 0 || inv >= 0, totems, below, effect)) {
            pending = false;
            why = "no turtle potion";
            return;
        }
        why = "low totems";
        if (mc.player.isUsingItem()) {
            pending = false;
            why = "using item";
            return;
        }
        if (!pending) {
            pending = true;
            actAt = now + Math.round(gaussMs(triggerDelay));
        }
        if (now < actAt) return;
        // a queued click belongs to what was held before: start one tick later
        if (InputSim.clickOrSlotQueued()) {
            why = "waiting";
            return;
        }
        if (!InputLock.tryClaim(this)) {
            why = "waiting: " + InputLock.holderName();
            return;
        }
        if (mc.gui.screen() != null || !canAct()) {
            InputLock.release(this);
            return;
        }
        startSequence(hot, inv);
    }

    private void startSequence(int hot, int inv) {
        pending = false;
        clearSequence();
        originalSlot = InputSim.selectedSlot();
        if (hot >= 0) { // already in the hotbar: use it in place
            targetSlot = hot;
            beginThrow();
            return;
        }
        if (inv < 0) {
            finish(false);
            return;
        }
        sourceIndex = inv;
        targetSlot = CPvPMath.leastUsedSlot(PlayerActs.slotUses());
        if (targetSlot < 0) {
            sourceIndex = -1;
            finish(false);
            return;
        }
        savedOriginal = mc.player.getInventory().getItem(targetSlot).copy();
        if (isTurtlePotion(savedOriginal)) { // a potion already in the hotbar is used in place
            int inHotbar = bestTurtleSlot(0, 9);
            sourceIndex = -1;
            savedOriginal = ItemStack.EMPTY;
            if (inHotbar < 0) {
                targetSlot = -1;
                finish(false);
                return;
            }
            targetSlot = inHotbar;
            beginThrow();
            return;
        }
        startInventory(InvAction.PUT_IN);
    }

    private void startInventory(InvAction action) {
        invAction = action;
        pressTries = 0;
        openTicks = 0;
        SlotGuard.take(this); // the player's number keys and clicks stay off the inventory while it's ours
        if (!InputSim.click(mc.options.keyInventory)) {
            why = "inventory key unbound";
            SlotGuard.release(this);
            invAction = InvAction.NONE;
            if (action == InvAction.PUT_IN) {
                finish(false);
            } else {
                phase = Phase.WAIT_REVERT; // keep the hands and try again later
                wait = 20;
            }
            return;
        }
        openedByUs = true;
        wait = ticks(parent.openPause());
        phase = Phase.OPENING;
        why = action == InvAction.PUT_IN ? "turtle master" : "reverting";
    }

    private void opening() {
        if (mc.gui.screen() instanceof InventoryScreen) {
            if (--wait > 0) return;
            startMove();
        } else if (mc.gui.screen() != null || ++openTicks > 10) { // never opened, or something else opened instead
            abortInventory();
        }
    }

    private void startMove() {
        double[] at = slotCenter(sourceIndex);
        if (at == null) {
            abortInventory();
            return;
        }
        CursorLock.take(this); // the cursor is ours until the key press
        from = InputSim.cursorGui();
        to = new double[]{at[0] + clamp(gauss() * 2.5, 5), at[1] + clamp(gauss() * 2.5, 5)};
        steps = ticksMs(parent.cursorTime().get());
        step = 0;
        pressTries = 0;
        phase = Phase.MOVING;
    }

    private void moving() {
        if (!(mc.gui.screen() instanceof InventoryScreen) || !carriedEmpty()) {
            abortInventory();
            return;
        }
        step++;
        double t = Math.min(1, (double) step / steps);
        double e = t * t * (3 - 2 * t); // eased, like a hand
        double wob = t < 1 ? 1.5 : 0;
        InputSim.moveCursorGui(from[0] + (to[0] - from[0]) * e + gauss() * wob,
                from[1] + (to[1] - from[1]) * e + gauss() * wob);
        if (step >= steps) phase = Phase.PRESS; // the screen picks up the hovered slot on its next frame
    }

    private void press() {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen) || !carriedEmpty()) {
            abortInventory();
            return;
        }
        if (targetSlot < 0 || targetSlot > 8) {
            abortInventory();
            return;
        }
        Slot hovered = ((ContainerScreenAccess) screen).erebus$hoveredSlot();
        boolean ok = hovered != null && hovered.container == mc.player.getInventory()
                && hovered.getContainerSlot() == sourceIndex;
        if (ok) {
            ItemStack there = hovered.getItem();
            if (invAction == InvAction.PUT_IN) {
                ok = isTurtlePotion(there) && sameStack(mc.player.getInventory().getItem(targetSlot), savedOriginal);
            } else if (invAction == InvAction.RESTORE) {
                ok = sameStack(there, savedOriginal) && targetRevertable();
            } else {
                ok = false;
            }
        }
        if (!ok) {
            if (++pressTries > 3) { // can't get onto it: give up for now
                abortInventory();
                return;
            }
            double[] at = slotCenter(sourceIndex);
            if (at != null) InputSim.moveCursorGui(at[0], at[1]);
            return;
        }
        if (!InputSim.pressInScreen(mc.options.keyHotbarSlots[targetSlot])) {
            why = "hotbar keys unbound";
            abortInventory();
            return;
        }
        // The swap goes out with this press: from here on it must be put back, even if the hands are lost.
        if (invAction == InvAction.PUT_IN) swapped = true;
        CursorLock.release(this); // lets go once the key press has gone out
        phase = Phase.CLOSING;
        wait = ticks(parent.closePause());
    }

    private void closing() {
        if (!(mc.gui.screen() instanceof InventoryScreen)) { // closed by the player
            inventoryStepFinished();
            return;
        }
        if (--wait > 0) return;
        inventoryStepFinished();
    }

    /** Finishes a put-in or restore press: closes what we opened, checks the swap, and carries on. */
    private void inventoryStepFinished() {
        InvAction action = invAction;
        invAction = InvAction.NONE;
        if (openedByUs && mc.gui.screen() instanceof InventoryScreen) {
            InputSim.closeScreen();
            KeyMapping.setAll(); // pick up the keys you're still holding
        }
        openedByUs = false;
        CursorLock.release(this);
        int pick = SlotGuard.release(this);
        if (pick >= 0 && mc.player != null && mc.gui.screen() == null) {
            InputSim.selectSlot(pick);
            originalSlot = pick; // the slot the player asked for while the inventory was ours
        }
        if (action == InvAction.PUT_IN) {
            if (mc.player == null || targetSlot < 0 || sourceIndex < 0
                    || !isTurtlePotion(mc.player.getInventory().getItem(targetSlot))
                    || !sameStack(mc.player.getInventory().getItem(sourceIndex), savedOriginal)) {
                why = "swap failed";
                if (swapped) {
                    phase = Phase.WAIT_REVERT; // restored() or canRestore() decides what is safe
                    wait = 5;
                } else {
                    finish(false);
                }
                return;
            }
            swapped = true;
            if (!toggle.get()) {
                startRestore();
                return;
            }
            beginThrow();
        } else if (action == InvAction.RESTORE) {
            if (restored()) {
                swapped = false;
                savedOriginal = ItemStack.EMPTY;
                sourceIndex = -1;
                finish(used);
            } else {
                why = "reverting";
                phase = Phase.WAIT_REVERT; // try again
                wait = 5;
            }
        } else {
            finish(false);
        }
    }

    private void beginThrow() {
        if (!toggle.get()) {
            startRestore();
            return;
        }
        if (mc.player == null || mc.gui.screen() != null || targetSlot < 0 || targetSlot > 8
                || !isTurtlePotion(mc.player.getInventory().getItem(targetSlot))) {
            why = mc.gui.screen() != null ? "menu open" : "swap failed";
            startRestore();
            return;
        }
        if (InputSim.selectedSlot() != targetSlot) InputSim.selectSlot(targetSlot);
        turned = true;
        startYaw = mc.player.getYRot();
        startPitch = mc.player.getXRot();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        aimYaw = startYaw + (float) (r.nextGaussian() * 0.4);
        aimPitch = (float) Math.min(90, Math.max(80, parent.lookDown().get() + r.nextGaussian() * 0.6));
        turnProfile = parent.buildTurnProfile();
        backProfile = parent.buildTurnProfile();
        aimStartedAt = System.currentTimeMillis();
        holdBackUse();
        phase = Phase.AIMING;
        why = "turtle master";
    }

    private void aiming() {
        if (mc.gui.screen() != null) {
            startRestore();
            return;
        }
        Player p = mc.player;
        if (p == null || targetSlot < 0 || InputSim.selectedSlot() != targetSlot
                || !isTurtlePotion(p.getInventory().getItem(targetSlot))
                || !isTurtlePotion(p.getMainHandItem())) {
            why = "slot changed";
            startRestore();
            return;
        }
        MouseSim.aim(aimYaw, aimPitch, turnProfile, true);
        if (System.currentTimeMillis() - aimStartedAt > 2500) {
            why = "couldn't look down";
            startRestore();
            return;
        }
        if (!MouseSim.settled() || !MouseSim.aimingAt(aimYaw, aimPitch) || p.getXRot() < 79f) return;
        HitResult hit = Crosshair.current();
        if (hit != null && hit.getType() == HitResult.Type.ENTITY) { // a click would use the entity: look past it
            aimYaw += (ThreadLocalRandom.current().nextBoolean() ? 1 : -1) * 35f;
            aimStartedAt = System.currentTimeMillis();
            return;
        }
        if (hit instanceof BlockHitResult bh && bh.getType() == HitResult.Type.BLOCK
                && AutoPot.clickable(mc.level.getBlockState(bh.getBlockPos()))) {
            boolean shifted = p.isShiftKeyDown();
            if (!sneaking && !shifted) {
                InputSim.sneak(true);
                sneaking = true;
                sneakTicks = 0;
                return;
            }
            // the client sees our sneak after this tick's movement, the server with the next tick's input: click after both
            if (sneaking && (!shifted || ++sneakTicks < 2)) return;
        }
        holdBackUse();
        if (!InputSim.use()) {
            why = "use key unbound";
            startRestore();
            return;
        }
        used = true;
        phase = Phase.HOLDING;
        wait = 3;
    }

    private void holding() {
        if (mc.gui.screen() != null) {
            startRestore();
            return;
        }
        if (mc.player == null) {
            startRestore();
            return;
        }
        if (turned) MouseSim.aim(aimYaw, aimPitch, turnProfile, true); // keep the camera down while the potion flies
        holdBackUse();
        if (--wait > 0) return;
        startRestore();
    }

    /** Puts the borrowed hotbar slot back, then restores the player's selection and view. */
    private void startRestore() {
        if (!swapped) {
            finish(used);
            return;
        }
        if (turned) stopOurTurn(); // camera stays down while the revert inventory is open
        restoreSneak();
        restoreUse();
        invAction = InvAction.NONE;
        openedByUs = false;
        CursorLock.release(this);
        phase = Phase.WAIT_REVERT;
        wait = 0;
        why = "reverting";
    }

    private void waitRevert() {
        why = "reverting";
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            reset();
            return;
        }
        if (InputLock.heldByOther(this)) {
            why = "waiting: " + InputLock.holderName();
            return;
        }
        if (!swapped) { // nothing left to put back
            finish(used);
            return;
        }
        if (restored()) { // already back in place (an empty slot, or the player moved it)
            swapped = false;
            savedOriginal = ItemStack.EMPTY;
            sourceIndex = -1;
            finish(used);
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        if (mc.gui.screen() != null) return;
        if (mc.player.isDeadOrDying() || mc.player.isSpectator()) {
            InputLock.release(this);
            clearAll();
            return;
        }
        if (!InputLock.tryClaim(this)) return;
        if (!canRestore()) {
            // the items changed under us: don't swap something wrong into the hotbar
            why = "could not revert";
            swapped = false;
            savedOriginal = ItemStack.EMPTY;
            sourceIndex = -1;
            finish(false);
            return;
        }
        startInventory(InvAction.RESTORE);
    }

    /** Stops mid-inventory: closes what we opened, then either retries the revert or finishes. */
    private void abortInventory() {
        if (openedByUs && mc.gui.screen() instanceof InventoryScreen) {
            InputSim.closeScreen();
            KeyMapping.setAll();
        }
        openedByUs = false;
        CursorLock.release(this);
        int pick = SlotGuard.release(this);
        if (pick >= 0 && mc.player != null && mc.gui.screen() == null) {
            InputSim.selectSlot(pick);
            originalSlot = pick;
        }
        invAction = InvAction.NONE;
        if (swapped) {
            if (turned) stopOurTurn();
            restoreSneak();
            restoreUse();
            phase = Phase.WAIT_REVERT;
            wait = 5;
            why = "reverting";
        } else {
            finish(false);
        }
    }

    /** Another module took the hands mid-sequence: keep the pending revert and wait for free hands. */
    private void deferRevert() {
        if (openedByUs && mc.gui.screen() instanceof InventoryScreen) {
            InputSim.closeScreen();
            KeyMapping.setAll();
        }
        openedByUs = false;
        invAction = InvAction.NONE;
        CursorLock.release(this);
        int pick = SlotGuard.release(this);
        if (pick >= 0 && mc.player != null && mc.gui.screen() == null) {
            InputSim.selectSlot(pick);
            originalSlot = pick;
        }
        if (turned) stopOurTurn();
        restoreSneak();
        restoreUse();
        phase = Phase.WAIT_REVERT;
        wait = 5;
        why = "reverting";
    }

    private void abandon() {
        if (openedByUs && mc.gui.screen() instanceof InventoryScreen) {
            InputSim.closeScreen();
            KeyMapping.setAll();
        }
        openedByUs = false;
        invAction = InvAction.NONE;
        CursorLock.release(this);
        int pick = SlotGuard.release(this);
        if (pick >= 0 && mc.player != null && mc.gui.screen() == null) {
            InputSim.selectSlot(pick);
            originalSlot = pick;
        }
        if (turned) stopOurTurn();
        restoreSneak();
        restoreUse();
        InputLock.release(this);
        clearAll();
        cooldownUntil = System.currentTimeMillis() + 250;
    }

    /** Done: selection and view back, keys handed back, locks released. */
    private void finish(boolean usedPotion) {
        if (openedByUs && mc.gui.screen() instanceof InventoryScreen) {
            InputSim.closeScreen();
            KeyMapping.setAll();
        }
        openedByUs = false;
        CursorLock.release(this);
        int pick = SlotGuard.release(this);
        boolean ownHands = !InputLock.heldByOther(this);
        if (mc.player != null && mc.gui.screen() == null) {
            if (pick >= 0) {
                if (ownHands) InputSim.selectSlot(pick);
            } else if (ownHands) {
                restoreSelection();
            }
        } else if (pick >= 0 && mc.player != null) {
            originalSlot = pick;
        }
        if (turned && mc.player != null) {
            if (ownHands && backProfile != null) MouseSim.returnTo(startYaw, startPitch, backProfile, 0, this);
            else if (!ownHands) stopOurTurn();
        }
        restoreSneak();
        restoreUse();
        InputLock.release(this);
        phase = Phase.IDLE;
        clearSequence();
        cooldownUntil = System.currentTimeMillis() + (usedPotion ? 1500 : 300);
        if (usedPotion) why = null;
    }

    // =====================================================================================================
    // Potions and inventory checks
    // =====================================================================================================

    /**
     * Whether this is a Turtle Master splash potion. Turtle Master is not an effect of its own in vanilla: the potion
     * carries Resistance and Slowness, and the potion item names one of the three Turtle Master potions.
     */
    private static boolean isTurtlePotion(ItemStack s) {
        if (s.isEmpty() || !s.is(Items.SPLASH_POTION)) return false;
        PotionContents c = s.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        return c.is(Potions.TURTLE_MASTER) || c.is(Potions.LONG_TURTLE_MASTER) || c.is(Potions.STRONG_TURTLE_MASTER);
    }

    /** Whether the player already has Turtle Master running: Resistance III+ and Slowness IV+, its effect pair. */
    private static boolean turtleActive(Player p) {
        MobEffectInstance res = p.getEffect(MobEffects.RESISTANCE);
        MobEffectInstance slow = p.getEffect(MobEffects.SLOWNESS);
        return res != null && slow != null && res.getAmplifier() >= 2 && slow.getAmplifier() >= 3;
    }

    private static long turtlePower(ItemStack s) {
        PotionContents c = s.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        long best = -1;
        for (MobEffectInstance fx : c.getAllEffects()) {
            best = Math.max(best, fx.getAmplifier() * 1_000_000L + Math.min(fx.getDuration(), 999_999));
        }
        return best;
    }

    /** Inventory index of the strongest Turtle Master splash potion in [from, to), or -1. */
    private int bestTurtleSlot(int from, int to) {
        int best = -1;
        long bestPower = -1;
        for (int i = from; i < to; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (!isTurtlePotion(s)) continue;
            long power = turtlePower(s);
            if (power > bestPower) {
                bestPower = power;
                best = i;
            }
        }
        return best;
    }

    private int countTotems() {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (s.is(Items.TOTEM_OF_UNDYING)) n += s.getCount();
        }
        ItemStack off = mc.player.getOffhandItem();
        if (off.is(Items.TOTEM_OF_UNDYING)) n += off.getCount();
        return n;
    }

    private static boolean sameStack(ItemStack a, ItemStack b) {
        if (a.isEmpty() || b.isEmpty()) return a.isEmpty() && b.isEmpty();
        return ItemStack.matches(a, b);
    }

    /** Whether the borrowed slot still holds a turtle potion (or is empty after the last one was thrown). */
    private boolean targetRevertable() {
        if (mc.player == null || targetSlot < 0 || targetSlot > 8) return false;
        ItemStack hot = mc.player.getInventory().getItem(targetSlot);
        return hot.isEmpty() || isTurtlePotion(hot);
    }

    /** Whether the inventory holds what the revert needs: the saved item in the source slot and the potion in the hotbar. */
    private boolean canRestore() {
        if (mc.player == null || targetSlot < 0 || sourceIndex < 0) return false;
        return sameStack(mc.player.getInventory().getItem(sourceIndex), savedOriginal) && targetRevertable();
    }

    /** Whether the revert has already happened: the saved item is back in the borrowed slot and the potion in the source. */
    private boolean restored() {
        if (mc.player == null || targetSlot < 0 || sourceIndex < 0) return true;
        ItemStack hot = mc.player.getInventory().getItem(targetSlot);
        ItemStack source = mc.player.getInventory().getItem(sourceIndex);
        return sameStack(hot, savedOriginal) && (source.isEmpty() || isTurtlePotion(source));
    }

    // =====================================================================================================
    // Keys
    // =====================================================================================================

    /** Keeps the use key up while this module throws, so holding right-click can't throw extra potions. */
    private void holdBackUse() {
        if (mc.player != null && mc.player.isUsingItem()) return;
        if (mc.options.keyUse.isDown()) {
            mc.options.keyUse.setDown(false);
            useHeldBack = true;
        }
    }

    private void restoreUse() {
        if (!useHeldBack) return;
        useHeldBack = false;
        if (mc.gui.screen() == null) mc.options.keyUse.setDown(InputSim.heldPhysically(mc.options.keyUse));
    }

    private void restoreSneak() {
        if (!sneaking) return;
        sneaking = false;
        InputSim.sneak(InputSim.sneakHeldPhysically());
    }
}
