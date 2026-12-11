package dev.erebus.client.module.combat;

import com.mojang.blaze3d.platform.InputConstants;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.mixin.KeyMappingAccess;
import dev.erebus.client.mixin.MinecraftAccess;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.crystal.WeaponMath;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

import java.util.Locale;

/**
 * Turns the attack click you make while its key is held into a spear jab, for movement: the spear is picked by its
 * number key before the game handles the attack click in the same input step, so the click is a stab (and Lunge dashes
 * you forward), and your slot goes back a moment later.
 *
 * <p>There is no target. {@code Minecraft.startAttack} checks the main-hand item for {@code piercing_weapon} before it
 * looks at what the crosshair is on, so a spear stabs at nothing just the same, and the Lunge on that stab is the
 * movement. Holding the key does nothing by itself; only an attack click swaps.
 *
 * <p>The game drops a click below the item's minimum attack charge, and a spear's is a full bar. The module waits for
 * the bar built with the item you were holding to be full: the hotbar key and the attack are handled in the same input
 * step, and the item's attack speed only changes on the next player tick, so that is the bar the jab goes out with. A
 * click below it is silently dropped, which is why the wait matters.
 *
 * <p>Real hotbar presses: the spear is picked by its number key, and the attack click is your own. It never aims, and
 * puts the slot back with another number key.
 *
 * <p>With Spear Swap on, a click that would hit someone with your weapon, at its own reach or a spear's, is left to that
 * hit ({@link SpearSwap#takesClick}); only a click that reaches nobody becomes the jab.
 */
public final class AttributeSwap extends Module {
    /** BACK waits out the swap-back delay; the hands stay ours until the slot is back. */
    private enum Stage { IDLE, BACK }

    private final KeybindSetting holdKey;
    private final NumberSetting backAfter;

    private Stage stage = Stage.IDLE;
    /** The slot the player had when the module swapped; -1 when there was nothing to give back. */
    private int originalSlot = -1;
    /** The slot the module picked. */
    private int spearSlot = -1;
    /** Ticks left before the slot goes back. */
    private int wait;
    private int swaps;
    /** Why it isn't lunging right now (shown in the module list) or null. */
    private String why;

    public AttributeSwap() {
        super("Attribute Swap", "While you hold its key, your own attack click becomes a Lunge spear jab: the spear is "
                + "picked by its number key for that one click, so Lunge dashes you forward, then your slot goes back. It "
                + "needs no target; the held key does nothing until you click.", Category.COMBAT);
        group("Swap");
        holdKey = add(new KeybindSetting("Only while holding", "If set, it only swaps while this key is held. Holding it "
                + "does nothing on its own: only an attack click jabs. The module's own keybind still turns it on and "
                + "off.", KeybindSetting.NONE));
        backAfter = add(new NumberSetting("Swap back after", "Ticks after the jab before your slot goes back.", 1, 1, 10, 1)
                .unit(" ticks"));
    }

    @Override
    public String modernOnly() {
        return "The spear and its Lunge are 1.21 items: a 1.8 server has no spear to jab with.";
    }

    @Override
    public String warning() {
        return "Attribute swapping is a game bug: it only works on the tick you attack, and some servers patch it or treat it as cheating.";
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        giveSlotBack(true);
        reset();
    }

    private void reset() {
        resetHands();
        swaps = 0;
        why = null;
    }

    /** Drops the swap state and the hands, leaving the counters and the status alone. */
    private void resetHands() {
        stage = Stage.IDLE;
        originalSlot = -1;
        spearSlot = -1;
        wait = 0;
        InputLock.release(this);
    }

    @Override
    public String suffix() {
        if (why != null) return why;
        return swaps == 0 ? null : swaps + (swaps == 1 ? " swap" : " swaps");
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            reset();
            return;
        }
        // a swap already in flight is finished even if the key was let go: the spear must not be left in hand
        if (stage == Stage.BACK) {
            back();
            return;
        }
        if (!holdKeyOk()) {
            why = "waiting for key";
            return;
        }
        if (!free()) return;
        if (isLungeSpear(mc.player.getInventory().getSelectedItem())) {
            // already holding a Lunge spear: the click is a normal jab, so there is nothing to swap
            why = null;
            return;
        }
        int slot = findSpear();
        if (slot < 0) {
            why = "no Lunge spear";
            return;
        }
        // the game's own minimum-charge check sees the integer ticker, with no partial tick, so ask with 0
        double bar = mc.player.getAttackStrengthScale(0f);
        if (!SwapRules.fullBar(bar)) {
            why = String.format(Locale.ROOT, "charge %.0f%%", Math.min(100, bar * 100));
            return;
        }
        Player p = mc.player;
        if (!SwapRules.lungeReady(p.isPassenger(), p.isFallFlying(), p.isInWater())) {
            why = SwapRules.lungeBlock(p.isPassenger(), p.isFallFlying(), p.isInWater());
            return;
        }
        int queued = ((KeyMappingAccess) mc.options.keyAttack).erebus$clickCount();
        if (!SwapRules.playerClicked(queued, InputSim.simulatedAttacks())) {
            // armed: a held key does nothing, and nothing happens until the next attack click
            why = null;
            return;
        }
        // With Spear Swap on, a click that reaches someone with your weapon (by its own reach or the spear's) is that
        // hit: a jab would spend it on the spear's damage instead. This module runs first, so it has to step aside here;
        // a click that reaches nobody is the lunge.
        if (SpearSwap.takesClick()) {
            why = null;
            return;
        }
        if (!InputLock.tryClaim(this)) {
            why = hands();
            return;
        }
        originalSlot = InputSim.selectedSlot();
        spearSlot = slot;
        InputSim.selectSlot(slot); // the game handles the pick before the attack click in this same input step
        swaps++;
        why = null;
        wait = Math.max(1, Jitter.ticks(backAfter.intValue()));
        stage = Stage.BACK;
    }

    /** Waits out the swap-back delay and then returns the slot. */
    private void back() {
        if (mc.player == null || mc.level == null) {
            resetHands();
            return;
        }
        if (InputLock.lost(this)) {
            giveSlotBack(false); // another module has the hands now: don't fight it over the hotbar keys
            resetHands();
            why = null;
            return;
        }
        if (--wait > 0) return;
        giveSlotBack(true);
        resetHands();
        why = null;
    }

    /** Puts the player's slot back, by key when the input is free and directly when a screen or another module has it. */
    private void giveSlotBack(boolean byKey) {
        if (mc.player == null || spearSlot < 0 || originalSlot < 0) return;
        if (InputSim.selectedSlot() != spearSlot) return; // the player moved on: leave their slot alone
        if (byKey && mc.screen == null) InputSim.selectSlot(originalSlot);
        else mc.player.getInventory().setSelectedSlot(originalSlot);
    }

    /** Whether the hold key allows a swap: no key set, or the key is down right now. */
    private boolean holdKeyOk() {
        int key = holdKey.get();
        return key < 0 || InputConstants.isKeyDown(mc.getWindow(), key);
    }

    /** Whether the hands, the screen and the view are free to swap right now. */
    private boolean free() {
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed()) return blocked("menu open");
        if (mc.player.isSpectator() || mc.player.isDeadOrDying() || mc.player.isHandsBusy()) return blocked(null);
        if (Freecam.active() != null) return blocked("freecam");
        if (mc.player.isUsingItem()) return blocked("using an item");
        if (((MinecraftAccess) mc).erebus$missTime() > 0) return blocked(null);
        if (MouseSim.active() && !MouseSim.settled()) return blocked("camera busy");
        if (InputLock.heldByOther(this)) return blocked(hands());
        return true;
    }

    /** The first spear with Lunge in the hotbar, or -1: without Lunge the jab does not dash, so it is no movement. */
    private int findSpear() {
        for (int i = 0; i < 9; i++) {
            if (isLungeSpear(mc.player.getInventory().getItem(i))) return i;
        }
        return -1;
    }

    /** Whether the stack is a spear with Lunge: the jab that dashes. */
    private static boolean isLungeSpear(ItemStack stack) {
        return WeaponMath.spear(stack) && lungeLevel(stack) > 0;
    }

    /** The level of Lunge on a stack, 0 when the registry has no such enchantment. */
    private static int lungeLevel(ItemStack stack) {
        if (stack.isEmpty() || mc.level == null) return 0;
        try {
            Holder<Enchantment> h = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LUNGE);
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
}
