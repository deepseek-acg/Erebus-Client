package dev.erebus.client.module.combat.trap;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.HeldView;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.combat.AutoPot;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The hands of one module that turns, picks an item and right-clicks with it, the way Auto Drain does: real input only.
 * The camera turns to the spot, the number key picks the item and the use key is clicked once the view as it is lands
 * where it should. Afterwards the slot and the view go back, unless you have taken the view over yourself.
 */
public final class Hands {
    private static final Minecraft mc = Minecraft.getInstance();
    /** Degrees of your own mouse movement after the click that mean you took the view over: no look back then. */
    private static final double TAKEN_OVER_DEG = 8;

    /** What a step of a go did: clicked, is still turning, or found no view that places there. */
    public enum Step { CLICKED, TURNING, NO_VIEW }

    /**
     * A view handed on from one go to the next (Auto Web to Auto Lava on the same opponent): the view to look back to
     * at the end, who handed it on, and until when the next go may pick it up. Past that, it is looked back to.
     */
    private static float[] handed;
    /** The handed-on go kept your view held ({@link HeldView}): it is held on until the next go takes it over. */
    private static boolean handedHeld;
    private static Object handedBy;
    private static MouseSim.Profile handedProfile;
    private static long handedUntil;

    private final Object owner;
    /** The point the go turns to, kept while it still places in its cell, so the camera has one target to turn to. */
    private Vec3 aimPoint;
    private BlockPos aimCell;
    private Placing.Kind aimKind;
    private int slot = -1, originalSlot = -1;
    private boolean slotOurs, clicksHeld, turned, claimed;
    /** Whether this go keeps your screen where you look ({@link HeldView}), and whether it holds the view now. */
    private boolean keepView, viewHeld;
    private float startYaw, startPitch;

    public Hands(Object owner) {
        this.owner = owner;
    }

    /** Takes the hands for a go, noting the slot and view to come back to. False when another module has them. */
    public boolean claim(LocalPlayer p) {
        if (!InputLock.tryClaim(owner)) return false;
        claimed = true;
        originalSlot = InputSim.playerSlot();
        boolean handedOn = (handed != null || handedHeld) && System.currentTimeMillis() < handedUntil;
        if (handedOn && handedHeld) {
            // the last go kept your view held for this one, which takes the hold over on its first turn
            handedHeld = false;
            handed = null;
            startYaw = p.getYRot();
            startPitch = p.getXRot();
        } else if (handedOn) {
            // the last go left the view where it was for this one: yours is the one it started from
            startYaw = handed[0];
            startPitch = handed[1];
            handed = null;
        } else if (MouseSim.returning() && !MouseSim.returningFor(owner)) {
            // another module's look back is under way: your own view is where it is going, not where it has got to
            float[] goal = MouseSim.goal();
            startYaw = goal[0];
            startPitch = goal[1];
        } else if (!MouseSim.returningFor(owner)) { // else your own view is still the one before the last turn
            startYaw = p.getYRot();
            startPitch = p.getXRot();
        }
        aimPoint = null;
        return true;
    }

    /** Whether the hands were taken from it since it claimed them (or it never did). */
    public boolean lost() {
        return !claimed || InputLock.lost(owner);
    }

    public boolean claimed() {
        return claimed;
    }

    /**
     * One tick of a go at a cell: clicks once the view as it is places in the cell and the game takes clicks, else
     * turns to the kept aim point, picking a new one only when it has stopped placing there (you or they moved). A
     * point picked afresh every tick hops along the face as the camera moves, and every hop restarts the turn.
     */
    public Step aimAndClick(LocalPlayer p, BlockPos cell, Placing.Kind kind, int slot, MouseSim.Profile profile) {
        return aimAndClick(p, cell, kind, slot, profile, null);
    }

    /**
     * Like {@link #aimAndClick(LocalPlayer, BlockPos, Placing.Kind, int, MouseSim.Profile)}, with a new point only
     * picked where {@code body} won't cover it over the next few ticks (see {@link Placing.Body}).
     */
    public Step aimAndClick(LocalPlayer p, BlockPos cell, Placing.Kind kind, int slot, MouseSim.Profile profile,
                            Placing.Body body) {
        holdClicks();
        if (keepView) {
            // renewed every tick of the turn: your screen stays on your view while your player turns
            HeldView.hold(owner, profile);
            viewHeld = HeldView.owner() == owner;
        }
        if (cell.equals(Placing.landing(p, p.getYRot(), p.getXRot(), kind)) && free(p)) {
            if (!click(slot)) return Step.TURNING; // queued clicks first: it goes on the next tick
            aimPoint = null;
            return Step.CLICKED;
        }
        boolean kept = aimPoint != null && cell.equals(aimCell) && kind == aimKind;
        if (kept) {
            float[] view = viewTo(p, aimPoint);
            kept = cell.equals(Placing.landing(p, view[0], view[1], kind));
        }
        if (!kept) {
            // only a point their body won't cover before the click: one it is about to cover would be chased a degree
            // further every tick
            aimPoint = Placing.solve(p, cell, kind, body);
            aimCell = cell;
            aimKind = kind;
            if (aimPoint == null) return Step.NO_VIEW;
        }
        float[] view = viewTo(p, aimPoint);
        turn(p, view[0], view[1], profile);
        return Step.TURNING;
    }

    /**
     * Turns back to where you were looking as soon as the click has gone out, instead of after the server's answer: the
     * click was made with the view it had, and waiting holds your mouse for the length of your ping. A go that has to
     * click again turns back to the spot. Nothing happens when you have taken the view over yourself.
     */
    public void lookBackNow(boolean lookBack, MouseSim.Profile profile) {
        if (!turned) return;
        turned = false;
        if (viewHeld) {
            // your player turns back onto the view your screen kept; the camera never moved
            viewHeld = false;
            HeldView.release(owner);
            return;
        }
        if (lookBack && mc.gui.screen() == null && !MouseSim.returning() && !MouseSim.userMoved(TAKEN_OVER_DEG, 400)) {
            MouseSim.returnWithHand(startYaw, startPitch, profile, owner);
        } else if (MouseSim.active() && !MouseSim.returning() && !HeldView.engaged()) {
            MouseSim.stop(); // a held view's catch-up is a turn too, and stopping it would make the screen jump
        }
    }

    /**
     * Leaves the view where it is for another go that follows straight on (lava over the web just placed), which then
     * looks back to where you were when this go began. When none has picked it up within {@code ms}, it is looked back
     * to anyway ({@link #tickShared}). The camera is let go meanwhile, so your mouse moves it.
     */
    public void handOff(boolean lookBack, MouseSim.Profile profile, long ms) {
        if (!turned) return;
        turned = false;
        if (viewHeld) {
            // the view stays held for the next go, so your player doesn't turn back up and down again
            viewHeld = false;
            handedHeld = true;
            handed = null;
            handedBy = owner;
            handedProfile = profile;
            handedUntil = System.currentTimeMillis() + ms;
            return;
        }
        if (MouseSim.active() && !MouseSim.returning() && !HeldView.engaged()) MouseSim.stop();
        if (!lookBack) return;
        handed = new float[]{startYaw, startPitch};
        handedBy = owner;
        handedProfile = profile;
        handedUntil = System.currentTimeMillis() + ms;
    }

    /** Looks back to a handed-on view nobody picked up in time. Called by the modules every tick. */
    public static void tickShared() {
        if (handedHeld) {
            if (System.currentTimeMillis() < handedUntil && InputLock.holder() == null) {
                if (HeldView.owner() == handedBy) HeldView.hold(handedBy, handedProfile);
                else handedHeld = false; // something else has the view now
                return;
            }
            if (InputLock.holder() != null) return;
            HeldView.release(handedBy);
            handedHeld = false;
            return;
        }
        if (handed == null || System.currentTimeMillis() < handedUntil || InputLock.holder() != null) return;
        if (mc.player != null && mc.gui.screen() == null && !MouseSim.userMoved(TAKEN_OVER_DEG, 400)) {
            MouseSim.returnWithHand(handed[0], handed[1], handedProfile, handedBy);
        }
        handed = null;
    }

    /**
     * Aims the go at a chosen point (straight down at your feet, say) for as long as a click from it still places in
     * the cell, instead of the one {@link Placing#solve} would pick.
     */
    public void preferPoint(Vec3 point, BlockPos cell, Placing.Kind kind) {
        aimPoint = point;
        aimCell = cell;
        aimKind = kind;
    }

    /** Whether the go keeps your screen where you look while your player turns ({@link HeldView}). */
    public void keepView(boolean on) {
        keepView = on;
    }

    /** Turns towards a view. */
    public void turn(LocalPlayer p, float yaw, float pitch, MouseSim.Profile profile) {
        MouseSim.aim(p.getYRot() + Mth.wrapDegrees(yaw - p.getYRot()), pitch, profile, true);
        turned = true;
    }

    /** Your use and attack keys stay up until the click: held, one would click early and the other blocks clicks. */
    public void holdClicks() {
        clicksHeld = true;
        for (KeyMapping k : new KeyMapping[]{mc.options.keyUse, mc.options.keyAttack}) {
            k.setDown(false);
            while (k.consumeClick()) ;
        }
    }

    /**
     * Picks the slot and clicks use. The game reads the number key before the use key, so both go out on one tick.
     * False when the click couldn't be queued.
     */
    public boolean click(int slot) {
        if (InputSim.selectedSlot() != slot) {
            InputSim.selectSlot(slot);
            slotOurs = true;
        }
        this.slot = slot;
        return InputSim.use();
    }

    /** Gives keys, slot, view and hands back; without {@code smoothly} only what can go back at once. */
    public void release(boolean smoothly, boolean swapBack, boolean lookBack, MouseSim.Profile profile) {
        if (clicksHeld) {
            clicksHeld = false;
            for (KeyMapping k : new KeyMapping[]{mc.options.keyUse, mc.options.keyAttack}) {
                k.setDown(mc.gui.screen() == null && InputSim.heldPhysically(k));
            }
        }
        boolean ours = claimed && !InputLock.lost(owner);
        if (viewHeld || HeldView.owner() == owner && !handedHeld) {
            // your player turns back onto your view by itself; no look back, which would fight that turn
            viewHeld = false;
            turned = false;
            HeldView.release(owner);
        }
        if (ours && mc.player != null) {
            if (swapBack && slotOurs && originalSlot >= 0 && InputSim.selectedSlot() == slot) {
                InputSim.returnSlot(originalSlot);
            }
            // the turn has usually ended by now, as the view isn't held while the answer is waited for: the look back
            // is started afresh, unless you have turned the view yourself since
            boolean back = turned && smoothly && lookBack && mc.gui.screen() == null && !MouseSim.returning()
                    && !MouseSim.userMoved(TAKEN_OVER_DEG, 400);
            if (back) MouseSim.returnWithHand(startYaw, startPitch, profile, owner);
            else if (MouseSim.active() && !MouseSim.returning() && !HeldView.engaged()) MouseSim.stop();
        }
        slotOurs = false;
        turned = false;
        claimed = false;
        slot = -1;
        aimPoint = null;
        InputLock.release(owner);
    }

    /** Whether the game takes a use click this tick: it drops them while you use an item or break a block. */
    public static boolean free(LocalPlayer p) {
        return !p.isUsingItem() && !mc.gameMode.isDestroying() && !clickableUnderCrosshair();
    }

    /** Whether the crosshair is on a block that takes right-clicks itself (a door, a chest), which would open it. */
    public static boolean clickableUnderCrosshair() {
        return Crosshair.current() instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && AutoPot.clickable(mc.level.getBlockState(b.getBlockPos()));
    }

    /** The first hotbar slot holding this item, or -1. */
    public static int slotOf(LocalPlayer p, Item item) {
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            if (p.getInventory().getItem(i).is(item)) return i;
        }
        return -1;
    }

    /** The view from your eyes to a point. */
    public static float[] viewTo(LocalPlayer p, Vec3 point) {
        Vec3 to = point.subtract(p.getEyePosition());
        double flat = Math.hypot(to.x, to.z);
        float yaw = flat < 1e-4 ? p.getYRot() : (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        float pitch = (float) Math.toDegrees(-Math.atan2(to.y, flat));
        return new float[]{yaw, pitch};
    }

    /** Degrees between the view you have and another one. */
    public static double turnTo(LocalPlayer p, float yaw, float pitch) {
        return Math.hypot(Mth.wrapDegrees(yaw - p.getYRot()), pitch - p.getXRot());
    }
}
