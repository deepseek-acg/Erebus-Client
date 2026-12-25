package dev.erebus.client.module.combat.trap;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.combat.AutoPot;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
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

    private final Object owner;
    private int slot = -1, originalSlot = -1;
    private boolean slotOurs, clicksHeld, turned, claimed;
    private float startYaw, startPitch;

    public Hands(Object owner) {
        this.owner = owner;
    }

    /** Takes the hands for a go, noting the slot and view to come back to. False when another module has them. */
    public boolean claim(LocalPlayer p) {
        if (!InputLock.tryClaim(owner)) return false;
        claimed = true;
        originalSlot = InputSim.playerSlot();
        if (!MouseSim.returningFor(owner)) { // else your own view is still the one before the last turn
            startYaw = p.getYRot();
            startPitch = p.getXRot();
        }
        return true;
    }

    /** Whether the hands were taken from it since it claimed them (or it never did). */
    public boolean lost() {
        return !claimed || InputLock.lost(owner);
    }

    public boolean claimed() {
        return claimed;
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
                k.setDown(mc.screen == null && InputSim.heldPhysically(k));
            }
        }
        boolean ours = claimed && !InputLock.lost(owner);
        if (ours && mc.player != null) {
            if (swapBack && slotOurs && originalSlot >= 0 && InputSim.selectedSlot() == slot) {
                InputSim.returnSlot(originalSlot);
            }
            // the turn has usually ended by now, as the view isn't held while the answer is waited for: the look back
            // is started afresh, unless you have turned the view yourself since
            boolean back = turned && smoothly && lookBack && mc.screen == null && !MouseSim.returning()
                    && !MouseSim.userMoved(TAKEN_OVER_DEG, 400);
            if (back) MouseSim.returnWithHand(startYaw, startPitch, profile, owner);
            else if (MouseSim.active() && !MouseSim.returning()) MouseSim.stop();
        }
        slotOurs = false;
        turned = false;
        claimed = false;
        slot = -1;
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
