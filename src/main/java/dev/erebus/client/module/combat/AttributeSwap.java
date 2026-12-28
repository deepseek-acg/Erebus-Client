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
import dev.erebus.client.module.combat.SwapRules.Fail;
import dev.erebus.client.module.combat.crystal.WeaponMath;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.EntityHitResult;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Makes the attack click you make while its key is held with another item of your hotbar: that item is picked by its
 * number key before the game handles the attack click in the same input step, and your slot goes back a moment later.
 * Attributes only change on the next player tick, on the server too, so the hit keeps the attack damage and the charge
 * of the weapon you were holding and gets the enchantments and the special attack of the item swapped to.
 *
 * <p><b>Swap to</b> picks that item: a spear with Lunge, a mace with Breach, or whatever is in one slot.
 *
 * <p>A spear needs no target. {@code Minecraft.startAttack} checks the main-hand item for {@code piercing_weapon}
 * before it looks at what the crosshair is on, so a spear stabs at nothing just the same, and the Lunge on that stab is
 * movement. Anything else only swaps for a click that hits someone: a click on a block would mine with the wrong item.
 *
 * <p>The game drops a click below the item's minimum attack charge, and a spear's is a full bar. The module waits for
 * the bar built with the item you were holding to be full enough: the hotbar key and the attack are handled in the same
 * input step, so that is the bar the hit goes out with. A click below it is silently dropped, which is why the wait
 * matters. Other items have no minimum and swap at any charge.
 *
 * <p>Real hotbar presses: the item is picked by its number key, and the attack click is your own. It never aims, and
 * puts the slot back with another number key.
 *
 * <p>With a Fail chance, a swap now and then goes wrong the way one does by hand ({@link Fail}): the slot key early,
 * late, on the wrong slot or not at all, or the way back slow.
 *
 * <p>With Spear Swap on, a click that would hit someone with your weapon, at its own reach or a spear's, is left to that
 * hit rather than spent on a jab ({@link SpearSwap#takesClick}); only a click that reaches nobody becomes the jab.
 */
public final class AttributeSwap extends Module {
    /**
     * BACK waits out the swap-back delay; the hands stay ours until the slot is back. LATE and EARLY are failed swaps
     * a tick after their first half: the slot key still to come, or the click held back for it.
     */
    private enum Stage { IDLE, LATE, EARLY, BACK }

    private static final String LUNGE = "Lunge spear", BREACH = "Breach mace", SLOT = "Slot";

    private final ModeSetting swapTo;
    private final NumberSetting slotSetting;
    private final KeybindSetting holdKey;
    private final NumberSetting backAfter;
    private final NumberSetting failChance;
    /** Whether each {@link Fail} may happen, in its order. */
    private final Map<Fail, BoolSetting> fails = new EnumMap<>(Fail.class);

    private Stage stage = Stage.IDLE;
    /** The slot the player had when the module swapped; -1 when there was nothing to give back. */
    private int originalSlot = -1;
    /** The slot the module picked. */
    private int pickedSlot = -1;
    /** Ticks left before the slot goes back. */
    private int wait;
    private int swaps;
    private int failed;
    /** The clicks an early swap holds back for a tick. */
    private int heldClicks;
    /** Why it isn't swapping right now (shown in the module list) or null. */
    private String why;

    public AttributeSwap() {
        super("Attribute Swap", "While you hold the key, your next hit uses another item from your hotbar and then "
                + "swaps back. Dash with a Lunge spear, get through armor with a Breach mace, or pick any slot.",
                Category.COMBAT);
        group("Swap");
        swapTo = add(new ModeSetting("Swap to", "What to hit with. Lunge spear: dashes you forward, even if you hit "
                + "nothing. Breach mace: your weapon's damage, but armor protects them less. Slot: whatever is in the "
                + "slot you pick.", LUNGE, LUNGE, BREACH, SLOT));
        slotSetting = add(new NumberSetting("Slot", "The hotbar slot to swap to.", 1, 1, 9, 1)
                .visibleWhen(() -> swapTo.is(SLOT)));
        holdKey = add(new KeybindSetting("Only while holding", "Only swap while this key is held. The module's own keybind "
                + "still toggles it.", KeybindSetting.NONE));
        backAfter = add(new NumberSetting("Swap back after", "Ticks after the hit before returning to your previous "
                + "slot.", 1, 1, 10, 1).unit(" ticks"));

        group("Fail");
        failChance = add(new NumberSetting("Fail chance", "How often a swap goes wrong on purpose, down to 0.0001%. "
                + "Drag it, or type the exact number.", 0, 0, 100, 0.0001).unit("%").fine());
        fail(Fail.NO_SWAP, "No swap", "Fail by not swapping: you hit with the item you're holding. With no way to fail "
                + "turned on, all five can happen.");
        fail(Fail.LATE, "Late swap", "Fail by swapping a tick after the hit, so the hit is your own item's.");
        fail(Fail.EARLY, "Early swap", "Fail by swapping a tick before the hit, so the hit loses your weapon's damage "
                + "and charge.");
        fail(Fail.WRONG_SLOT, "Wrong slot", "Fail by swapping to the slot next to the right one.");
        fail(Fail.SLOW_BACK, "Slow swap back", "Fail by staying on the swapped item 4 to 10 ticks longer.");
    }

    private void fail(Fail way, String name, String description) {
        fails.put(way, add(new BoolSetting(name, description, false)));
    }

    @Override
    public String[] formerNames() {
        return new String[]{"Lunge Swap"};
    }

    @Override
    public String modernOnly() {
        return "Spears, maces and the swap itself need a newer version than 1.8.";
    }

    @Override
    public String warning() {
        return "Attribute swapping is a game bug. Some servers patch it or treat it as cheating.";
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
        failed = 0;
        why = null;
    }

    /** Drops the swap state and the hands, leaving the counters and the status alone. */
    private void resetHands() {
        stage = Stage.IDLE;
        originalSlot = -1;
        pickedSlot = -1;
        wait = 0;
        heldClicks = 0;
        InputLock.release(this);
    }

    @Override
    public String suffix() {
        if (why != null) return why;
        if (swaps + failed == 0) return null;
        return swaps + (swaps == 1 ? " swap" : " swaps") + (failed == 0 ? "" : ", " + failed + " failed");
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            reset();
            return;
        }
        // a swap already in flight is finished even if the key was let go: the item must not be left in hand
        if (stage != Stage.IDLE) {
            finish();
            return;
        }
        if (!holdKeyOk()) {
            why = "waiting for key";
            return;
        }
        if (!free()) return;
        int slot = findSlot();
        if (slot < 0) return;
        Player p = mc.player;
        ItemStack item = p.getInventory().getItem(slot);
        // the game's own minimum-charge check sees the integer ticker, with no partial tick, so ask with 0
        double bar = p.getAttackStrengthScale(0f);
        if (!SwapRules.charged(bar, item.getOrDefault(DataComponents.MINIMUM_ATTACK_CHARGE, 0f))) {
            why = String.format(Locale.ROOT, "charge %.0f%%", Math.min(100, bar * 100));
            return;
        }
        boolean jab = item.has(DataComponents.PIERCING_WEAPON);
        if (jab && level(item, Enchantments.LUNGE) > 0
                && !SwapRules.lungeReady(p.isPassenger(), p.isFallFlying(), p.isInWater())) {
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
        // Anything but a spear is only for a hit.
        if (jab ? SpearSwap.takesClick() : !hitsSomeone()) {
            why = null;
            return;
        }
        if (!InputLock.tryClaim(this)) {
            why = hands();
            return;
        }
        originalSlot = InputSim.selectedSlot();
        pickedSlot = slot;
        why = null;
        Fail fail = rollFail();
        if (fail == Fail.WRONG_SLOT) {
            pickedSlot = SwapRules.wrongSlot(slot, originalSlot, Math.random());
            if (pickedSlot < 0) fail = Fail.NO_SWAP;
        }
        if (fail == null) swaps++;
        else failed++;
        switch (fail) {
            case NO_SWAP -> resetHands(); // the click goes on with what is in hand
            case LATE -> stage = Stage.LATE;
            case EARLY -> {
                heldClicks = queued;
                ((KeyMappingAccess) mc.options.keyAttack).erebus$setClickCount(0);
                InputSim.selectSlot(pickedSlot);
                stage = Stage.EARLY;
            }
            case SLOW_BACK -> swap(4 + (int) (Math.random() * 7));
            case WRONG_SLOT -> swap(0);
            case null -> swap(0);
        }
    }

    /** Picks the item for the click queued this tick; the slot goes back {@code longer} ticks later than set. */
    private void swap(int longer) {
        InputSim.selectSlot(pickedSlot); // the game handles the pick before the attack click in this same input step
        wait = Math.max(1, Jitter.ticks(backAfter.intValue())) + longer;
        stage = Stage.BACK;
    }

    /** The way this swap goes wrong, or null when it doesn't. */
    private Fail rollFail() {
        if (!SwapRules.fails(failChance.get(), Math.random())) return null;
        List<Fail> picked = new ArrayList<>();
        fails.forEach((way, on) -> {
            if (on.get()) picked.add(way);
        });
        return SwapRules.way(picked, Math.random());
    }

    /** The second half of a failed swap, or the wait before the slot goes back. */
    private void finish() {
        if (stage == Stage.EARLY && mc.gui.screen() == null) {
            // the held click, whoever has the hands now: it is the player's
            KeyMappingAccess attack = (KeyMappingAccess) mc.options.keyAttack;
            attack.erebus$setClickCount(attack.erebus$clickCount() + heldClicks);
        }
        if (InputLock.lost(this)) {
            giveSlotBack(false); // another module has the hands now: don't fight it over the hotbar keys
            resetHands();
            why = null;
            return;
        }
        if (stage == Stage.EARLY || stage == Stage.LATE && mc.gui.screen() == null) {
            swap(0); // late: the key after the click. Early: in hand already, and the click goes out with it
            return;
        }
        if (--wait > 0) return;
        giveSlotBack(true);
        resetHands();
        why = null;
    }

    /** Puts the player's slot back, by key when the input is free and directly when a screen or another module has it. */
    private void giveSlotBack(boolean byKey) {
        if (mc.player == null || pickedSlot < 0 || originalSlot < 0) return;
        if (InputSim.selectedSlot() != pickedSlot) return; // the player moved on: leave their slot alone
        if (byKey && mc.gui.screen() == null) InputSim.selectSlot(originalSlot);
        else mc.player.getInventory().setSelectedSlot(originalSlot);
    }

    /** Whether the hold key allows a swap: no key set, or the key is down right now. */
    private boolean holdKeyOk() {
        int key = holdKey.get();
        return key < 0 || InputConstants.isKeyDown(key);
    }

    /** Whether the hands, the screen and the view are free to swap right now. */
    private boolean free() {
        if (mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed()) return blocked("menu open");
        if (mc.player.isSpectator() || mc.player.isDeadOrDying() || mc.player.isHandsBusy()) return blocked(null);
        if (Freecam.active() != null) return blocked("freecam");
        if (mc.player.isUsingItem()) return blocked("using an item");
        if (((MinecraftAccess) mc).erebus$missTime() > 0) return blocked(null);
        if (MouseSim.active() && !MouseSim.settled()) return blocked("camera busy");
        if (InputLock.heldByOther(this)) return blocked(hands());
        return true;
    }

    /**
     * The slot to swap to, or -1 when there is none, with the reason in {@link #why}, or when the item is in hand
     * already: the click is a normal one then.
     */
    private int findSlot() {
        why = null;
        int held = InputSim.selectedSlot();
        if (swapTo.is(SLOT)) {
            int slot = slotSetting.intValue() - 1;
            if (slot == held) return -1;
            if (!mc.player.getInventory().getItem(slot).isEmpty()) return slot;
            why = "slot " + (slot + 1) + " is empty";
            return -1;
        }
        boolean lunge = swapTo.is(LUNGE);
        if (wanted(mc.player.getInventory().getItem(held), lunge) > 0) return -1;
        int[] levels = new int[9];
        for (int i = 0; i < 9; i++) levels[i] = wanted(mc.player.getInventory().getItem(i), lunge);
        int slot = SwapRules.best(levels);
        if (slot < 0) why = lunge ? "no Lunge spear" : "no Breach mace";
        return slot;
    }

    /** The level of the enchantment this swap is for, 0 for the wrong kind of item (a jab without it doesn't dash). */
    private static int wanted(ItemStack stack, boolean lunge) {
        if (lunge) return WeaponMath.spear(stack) ? level(stack, Enchantments.LUNGE) : 0;
        return stack.is(Items.MACE) ? level(stack, Enchantments.BREACH) : 0;
    }

    /** Whether the click would hit someone: what the game's own pick finds this tick, with the item in hand. */
    private static boolean hitsSomeone() {
        Entity camera = mc.getCameraEntity() != null ? mc.getCameraEntity() : mc.player;
        return mc.player.raycastHitResult(1f, camera) instanceof EntityHitResult hit
                && hit.getEntity() instanceof LivingEntity target && target.isAlive();
    }

    /** The level of an enchantment on a stack, 0 when the registry has no such enchantment. */
    private static int level(ItemStack stack, ResourceKey<Enchantment> enchantment) {
        if (stack.isEmpty() || mc.level == null) return 0;
        try {
            Holder<Enchantment> h = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(enchantment);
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
