package dev.erebus.client.module.combat;

import dev.erebus.client.input.CursorLock;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.SlotGuard;
import dev.erebus.client.mixin.ContainerScreenAccess;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.util.ExplosionDamage;
import dev.erebus.client.util.Hovered;
import dev.erebus.client.util.Pops;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Keeps a totem in your offhand, the way you would by hand, with a random, ping-adjusted reaction time (ported from
 * Nyx's Smarter AutoTotem).
 *
 * <p>Everything is real input. With a totem in the hotbar: its number key, then your swap-hands key, then back to the
 * slot you had. Otherwise: your inventory key, the cursor moved over a totem, your swap-hands key on it, and the
 * inventory key again to close it, each step after its own short random pause. Nothing is clicked in a container the
 * game hasn't shown. While it works in the inventory the cursor is held where the module put it (until the swap and,
 * for an inventory it opened itself, until it closes it), so a twitch of your own mouse can't drag the hover onto
 * another slot and have the swap land on the wrong item; if it was your own inventory that was already open, the
 * cursor goes back where you had it. Your own number keys, swap-hands, drop and clicks are kept off that inventory
 * meanwhile ({@link SlotGuard}): pressing 3 for your sword would otherwise swap the sword into the hovered slot. A
 * number key pressed then is picked once the inventory closes. The slot is checked again before the press, and if
 * anything is on the cursor by then it backs out and closes what it opened instead of swapping the wrong item.
 *
 * <p>Smart mode only swaps a totem in when it's needed, and "needed" is more than low health: an end crystal, a charged
 * respawn anchor or a bed (where it explodes) close enough to take most of your health, a fall that would, or someone
 * nearby coming down at you with a mace. When it's urgent it skips the delay and takes the fastest way. It can also
 * keep a spare totem in a hotbar slot, so the fast way is there when it matters. The spare goes in while the inventory
 * is open for the offhand anyway, and otherwise only when that doesn't cut an attack short ({@link SpareTotem}).
 */
public final class AutoTotem extends Module {
    private final ModeSetting mode;
    private final NumberSetting smartHealth;
    private final BoolSetting dangerChecks;
    private final NumberSetting dangerMargin;
    private final ModeSetting source;
    private final BoolSetting swapBack;
    private final NumberSetting keepSlot;
    private final RangeSetting delay;
    private final RangeSetting afterPop;
    private final NumberSetting pingComp;
    private final NumberSetting instantHealth;
    private final RangeSetting openPause;
    private final NumberSetting cursorTime;
    private final RangeSetting closePause;
    private final NumberSetting opacity;
    private final BoolSetting notify;

    private enum Phase { IDLE, HOTBAR_SWAP, HOTBAR_BACK, OPENING, MOVING, PRESS, NEXT, CLOSING, SETTLE }

    private Phase phase = Phase.IDLE;
    /** Ticks after a visit for the spare alone before the next one, so one that fails isn't repeated every tick. */
    private static final int SPARE_COOLDOWN = 20;
    /** Where the totem goes: a hotbar slot (0-8) or {@link SpareTotem#OFFHAND}, and a bit for each one tried so far. */
    private int goal, tried;
    private int sparePause;
    private int wait;
    private int invIndex;
    private boolean openedByUs;
    private int originalSlot = -1;
    private int hotbarUsed = -1;
    private double[] from, to;
    /** Where the player's cursor was before it was moved, when it was their own open inventory: null means don't restore. */
    private double[] cursorBack;
    private int steps, step, pressTries, openTicks;
    private boolean pending, popped;
    private long lastPopSeen;
    private int lastDelayMs = -1, lastRollMs;
    private float lastDanger;
    private int dangerTicks;
    private String why;

    /** The one Auto Totem, for the screen it opened to ask how visible it should be. */
    private static AutoTotem instance;

    public AutoTotem() {
        super("Auto Totem", "Keeps a totem in your offhand. Smart mode only swaps one in when your offhand is empty "
                + "or you're in danger.", Category.COMBAT);
        group("When");
        mode = add(new ModeSetting("Mode", "Strict: always keep a totem in your offhand. Smart: only when your "
                + "offhand is empty, you're low or something could take most of your health.",
                "Strict", "Strict", "Smart"));
        smartHealth = add(new NumberSetting("Smart health", "Smart: take out a totem at or below this health, in half "
                + "hearts. Absorption counts.",
                14, 1, 36, 1).visibleWhen(() -> mode.is("Smart")));
        dangerChecks = add(new BoolSetting("Danger checks", "Smart: also take out a totem for nearby crystals, "
                + "anchors, beds, falls that would kill you and mace dives.",
                true).visibleWhen(() -> mode.is("Smart")));
        dangerMargin = add(new NumberSetting("Danger margin", "Health buffer for Smart mode danger checks, in half hearts.",
                4, 0, 20, 1).visibleWhen(() -> mode.is("Smart") && dangerChecks.get()));
        group("Where from");
        source = add(new ModeSetting("Take from", "Inventory first: saves the totems in your hotbar for emergencies. "
                + "Hotbar first: always uses those first.", "Inventory first", "Inventory first", "Hotbar first"));
        swapBack = add(new BoolSetting("Swap back", "After using a hotbar totem, go back to the slot you had.", true));
        keepSlot = add(new NumberSetting("Keep hotbar slot", "Keep a spare totem in this hotbar slot (1-9) when it is empty. "
                + "Refilled along with your offhand, or when you aren't attacking and have no good spot to crystal. "
                + "0 is off.", 0, 0, 9, 1));
        group("Timing");
        delay = add(new RangeSetting("Delay", "Reaction time in milliseconds before refilling, chosen from this range.",
                60, 160, 0, 1000, 5).unit(" ms").legacy("min_delay", "max_delay"));
        afterPop = add(new RangeSetting("After a pop", "Reaction time in milliseconds after a totem pops, chosen from this range.",
                30, 90, 0, 500, 5).unit(" ms").legacy("after_a_pop_min", "after_a_pop_max"));
        pingComp = add(new NumberSetting("Ping compensation", "How much of your ping to subtract from the delay, in percent.",
                50, 0, 100, 5).unit("%"));
        instantHealth = add(new NumberSetting("Instant below", "Skip the delay at or below this health in half hearts. 0 is never.",
                6, 0, 36, 1));
        group("Inventory");
        openPause = add(new RangeSetting("Open pause", "Delay after opening the inventory before moving the cursor, in milliseconds.",
                30, 90, 0, 500, 5).unit(" ms").legacy("open_pause_min", "open_pause_max"));
        cursorTime = add(new NumberSetting("Cursor time", "Time for the cursor to reach the totem, in milliseconds.",
                80, 0, 400, 10).unit(" ms"));
        closePause = add(new RangeSetting("Close pause", "Delay before closing the inventory after the swap, in milliseconds.",
                40, 110, 0, 500, 5).unit(" ms").legacy("close_pause_min", "close_pause_max"));
        opacity = add(new NumberSetting("Inventory opacity", "How visible the inventory is when Auto Totem opens it. "
                + "0% hides it. An inventory you opened yourself always looks normal.", 100, 0, 100, 5).unit("%"));
        notify = add(new BoolSetting("Pop alerts", "Show a notification when a totem pops, with the number left.", true));
        advanced("Danger margin", "After a pop", "Ping compensation", "Instant below",
                "Open pause", "Cursor time", "Close pause");
        instance = this;
    }

    /** How visible {@code screen} should be, 0 to 1: Inventory opacity for the inventory this opened, 1 for others. */
    public static float opacityOf(Screen screen) {
        AutoTotem t = instance;
        return t != null && t.openedByUs && screen instanceof InventoryScreen ? t.opacity.floatValue() / 100 : 1;
    }

    @Override
    public String modernOnly() {
        return "A 1.8 server has no totems of undying.";
    }

    @Override
    protected void onEnable() {
        reset();
        lastPopSeen = Pops.selfPopAt();
    }

    @Override
    protected void onDisable() {
        if (openedByUs && mc.gui.screen() instanceof InventoryScreen) close();
        reset();
        InputLock.release(this);
    }

    private void reset() {
        handBack();
        phase = Phase.IDLE;
        openedByUs = false;
        pending = false;
        popped = false;
        originalSlot = -1;
    }

    @Override
    public String suffix() {
        if (mc.player == null) return null;
        int n = count();
        String s = String.valueOf(n);
        if (why != null) return s + " · " + why;
        return lastDelayMs >= 0 ? s + " (" + lastDelayMs + "ms)" : s;
    }

    private int count() {
        int n = 0;
        for (int i = 0; i < 36; i++) if (mc.player.getInventory().getItem(i).is(Items.TOTEM_OF_UNDYING)) n++;
        if (mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) n++;
        return n;
    }

    // =====================================================================================================
    // Each tick
    // =====================================================================================================

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            reset();
            InputLock.release(this);
            return;
        }
        long pop = Pops.selfPopAt();
        if (pop != lastPopSeen) {
            lastPopSeen = pop;
            popped = true;
            pending = false; // re-roll with the after-a-pop delay
            if (notify.get()) {
                // the server's inventory update comes after the pop: the used totem may still show in the offhand
                int left = count() - (mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING) ? 1 : 0);
                Notifications.push(name, "Totem popped. " + (left == 0 ? "No totems left." : left + " left."),
                        left <= 1 ? Notifications.Kind.WARNING : Notifications.Kind.INFO);
            }
        }
        switch (phase) {
            case HOTBAR_SWAP -> {
                if (mc.gui.screen() != null) { // opened in between: a swap queued now would fire on whatever is held at close
                    finish();
                    return;
                }
                // the slot change reaches the server at the end of the tick it was made: swap one tick later, or the server
                // would swap whatever was held before
                if (InputSim.selectedSlot() != hotbarUsed || !mc.player.getInventory().getItem(hotbarUsed).is(Items.TOTEM_OF_UNDYING)) {
                    finish();
                    return;
                }
                if (!InputSim.click(mc.options.keySwapOffhand)) {
                    why = "swap hands key unbound";
                    finish();
                    return;
                }
                phase = Phase.HOTBAR_BACK;
                wait = 2;
            }
            case HOTBAR_BACK -> {
                if (--wait > 0) return;
                if (mc.gui.screen() != null) { // the slot key can't go in now; leave the totem slot selected
                    settle();
                    return;
                }
                if (swapBack.get() && originalSlot >= 0 && InputSim.selectedSlot() == hotbarUsed) InputSim.selectSlot(originalSlot);
                settle();
            }
            case SETTLE -> { // wait for the server to confirm the swap before deciding anything again
                if (mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING) || --wait <= 0) finish();
            }
            case OPENING -> {
                if (mc.gui.screen() instanceof InventoryScreen) {
                    if (--wait > 0) return;
                    startMove();
                } else if (++openTicks > 10) { // it never opened
                    finish();
                }
            }
            case MOVING -> {
                if (!(mc.gui.screen() instanceof AbstractContainerScreen<?>)) {
                    finish();
                    return;
                }
                if (!carriedEmpty()) { // something is on the cursor (the player clicked a slot): stop before pressing
                    abort();
                    return;
                }
                step++;
                double t = Math.min(1, (double) step / steps);
                double e = t * t * (3 - 2 * t); // eased, like a hand
                double wob = t < 1 ? 1.5 : 0;
                InputSim.moveCursorGui(from[0] + (to[0] - from[0]) * e + gauss() * wob, from[1] + (to[1] - from[1]) * e + gauss() * wob);
                if (step >= steps) phase = Phase.PRESS; // the screen picks up the hovered slot on its next frame
            }
            case PRESS -> {
                if (!carriedEmpty()) {
                    abort();
                    return;
                }
                press();
            }
            case NEXT -> next();
            case CLOSING -> {
                if (!(mc.gui.screen() instanceof InventoryScreen)) { // closed by the player
                    finish();
                    return;
                }
                if (--wait > 0) return;
                if (openedByUs) close();
                settle();
            }
            default -> idle();
        }
    }

    private void idle() {
        // the hands taken last tick only to stop another module's next click: let go now, so a way out below (the
        // totem arrived anyway, a screen opened) can't leave them held; the action below takes them again
        if (deferred) {
            deferred = false;
            InputLock.release(this);
        } else {
            handsTaken = false;
        }
        why = null;
        if (sparePause > 0) sparePause--;
        if (mc.player.isCreative() || mc.player.isSpectator()) {
            why = "creative";
            return;
        }
        boolean invOpen = mc.gui.screen() instanceof InventoryScreen;
        if (mc.gui.screen() != null && !invOpen) return; // chat, a chest, the pause menu...
        if (!mc.player.containerMenu.getCarried().isEmpty()) return;
        float hp = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        if (++dangerTicks >= 2) { // the block scan is light, but there's no need for it every tick
            dangerTicks = 0;
            lastDanger = mode.is("Smart") && dangerChecks.get() ? danger() : 0;
        }
        boolean danger = lastDanger > 0 && lastDanger + dangerMargin.floatValue() >= hp;
        ItemStack off = mc.player.getOffhandItem();
        boolean wanted = offhandMissing()
                || !off.is(Items.TOTEM_OF_UNDYING) && (hp <= smartHealth.floatValue() || danger);
        if (!wanted) {
            pending = false;
            popped = false;
            refillHotbar(hp);
            return;
        }
        int hot = findTotem(0, 9), inv = findTotem(9, 36);
        if (hot < 0 && inv < 0) {
            why = "no totems left";
            pending = false;
            return;
        }
        boolean urgent = danger || (instantHealth.get() > 0 && hp <= instantHealth.floatValue());
        if (!pending) {
            pending = true;
            wait = popped ? roll(afterPop.lowInt(), afterPop.highInt(), pingComp.intValue()) : roll(delay.lowInt(), delay.highInt(), pingComp.intValue());
            lastDelayMs = lastRollMs;
        }
        if (urgent) wait = 0;
        if (wait-- > 0) return;
        // the module that had the hands runs its tick before this one and may already have queued a use, attack or slot
        // press: a slot or hand change now is handled first and would change what that press uses. Take the hands now,
        // so the module sees them lost on its next tick, and act one tick later.
        handsTaken |= InputLock.heldByOther(this);
        if (clickQueued()) {
            InputLock.take(this);
            deferred = true;
            wait = 0;
            return;
        }
        pending = false;
        popped = false;
        InputLock.take(this); // the hands are ours for a moment: staying alive comes first
        boolean fast = hot >= 0 && !invOpen && (urgent || inv < 0 || source.is("Hotbar first"));
        if (fast) {
            originalSlot = InputSim.slotToGiveBack(handsTaken);
            hotbarUsed = hot;
            if (InputSim.selectedSlot() == hot) { // already holding it: swap straight away
                if (!InputSim.click(mc.options.keySwapOffhand)) {
                    why = "swap hands key unbound";
                    finish();
                    return;
                }
                phase = Phase.HOTBAR_BACK;
                wait = 2;
                return;
            }
            InputSim.selectSlot(hot);
            phase = Phase.HOTBAR_SWAP;
            return;
        }
        startInventory(inv >= 0 ? inv : hot, SpareTotem.OFFHAND, urgent);
    }

    /** The hands were taken a tick ahead of acting (see {@link #clickQueued()}). */
    private boolean deferred;
    /** The hands were taken from another module, this tick or the one before: the slot in them was that module's. */
    private boolean handsTaken;

    /** Whether a use, attack or hotbar-slot press is queued for this tick and not handled yet. */
    private static boolean clickQueued() {
        return InputSim.clickOrSlotQueued();
    }

    /** Whether the offhand is missing a totem whatever your health: gone, or never there in Strict. */
    private boolean offhandMissing() {
        ItemStack off = mc.player.getOffhandItem();
        return !off.is(Items.TOTEM_OF_UNDYING) && (mode.is("Strict") || off.isEmpty() || popped);
    }

    /** Whether Auto Totem is about to fetch your offhand a totem from the inventory, or is at it: others keep out. */
    static boolean needsInventory() {
        AutoTotem t = instance;
        return t != null && t.isEnabled() && mc.player != null
                && (t.phase != Phase.IDLE || t.pending || t.offhandMissing() && t.findTotem(0, 36) >= 0);
    }

    /** Keep hotbar slot (0-8) while it needs a totem, or {@link SpareTotem#NONE}. */
    private int emptyKeepSlot() {
        int slot = keepSlot.intValue() - 1;
        // only an empty slot: a hotbar key over the totem would swap whatever is there (a sword, say) into the
        // totem's inventory slot. Never move the player's own item out of the hotbar to make room.
        return slot >= 0 && mc.player.getInventory().getItem(slot).isEmpty() ? slot : SpareTotem.NONE;
    }

    /** Opens the inventory for the spare totem alone, when that interrupts nothing. */
    private void refillHotbar(float hp) {
        int slot = emptyKeepSlot();
        if (slot < 0 || sparePause > 0) return;
        int inv = findTotem(9, 36);
        if (inv < 0 || !SpareTotem.mayRefill()) return;
        // something about to go off next to you, or a fall: keep your hands
        float d = danger();
        if (d > 0 && d + dangerMargin.floatValue() >= hp) return;
        // a refill can wait: it never takes the hands from a sequence that's running (only the offhand swap does)
        if (!InputLock.tryClaim(this)) return;
        sparePause = SPARE_COOLDOWN;
        startInventory(inv, slot, false);
    }

    private void startInventory(int index, int to, boolean urgent) {
        invIndex = index;
        goal = to;
        tried = 0;
        SlotGuard.take(this); // from the moment it opens, the hovered slot is one you didn't pick
        if (mc.gui.screen() instanceof InventoryScreen) { // already open (the player's): just move it, and leave it open
            openedByUs = false;
            cursorBack = InputSim.cursorGui(); // their inventory, their cursor: put it back where they had it
            startMove();
            return;
        }
        if (!InputSim.click(mc.options.keyInventory)) {
            why = "inventory key unbound";
            finish();
            return;
        }
        openedByUs = true;
        openTicks = 0;
        phase = Phase.OPENING;
        wait = urgent ? 1 : Math.max(1, roll(openPause.lowInt(), openPause.highInt(), 0));
    }

    private void startMove() {
        double[] at = slotCenter(invIndex);
        if (at == null) {
            abort();
            return;
        }
        CursorLock.take(this); // from here to the swap, the cursor is ours: the player's mouse can't drag it off
        from = InputSim.cursorGui();
        // somewhere on the slot, not always its exact centre
        to = new double[]{at[0] + clamp(gauss() * 2.5, 5), at[1] + clamp(gauss() * 2.5, 5)};
        pressTries = 0;
        steps = Math.max(1, (int) Math.round(Jitter.ms(cursorTime.get()) / 50.0));
        step = 0;
        phase = Phase.MOVING;
    }

    private void press() {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            finish();
            return;
        }
        Slot hovered = Hovered.slot(screen);
        // the slot has to still be the one picked, and still hold a totem: shift-clicks and the server can move items,
        // and pressing on whatever is there now would put the wrong item in the offhand (or the keep slot)
        if (hovered == null || hovered.container != mc.player.getInventory() || hovered.getContainerSlot() != invIndex
                || !hovered.getItem().is(Items.TOTEM_OF_UNDYING)) {
            if (++pressTries > 3) { // can't get onto it (moved by hand?): give up for now
                abort();
                return;
            }
            double[] at = slotCenter(invIndex);
            if (at != null) InputSim.moveCursorGui(at[0], at[1]);
            return;
        }
        if (goal != SpareTotem.OFFHAND) {
            // popped on the way to the spare: the cursor is on a totem already, so it goes to the offhand instead
            if (offhandMissing()) {
                goal = SpareTotem.OFFHAND;
            } else if (goal != emptyKeepSlot() && goal != AntiDTap.slotToStock()) {
                // the slot was filled while the inventory was open: pressing now would put that item into the totem's
                // slot. Re-check the target, not just the source.
                abort();
                return;
            }
        }
        tried |= 1 << goal;
        boolean offhand = goal == SpareTotem.OFFHAND;
        KeyMapping key = offhand ? mc.options.keySwapOffhand : mc.options.keyHotbarSlots[goal];
        if (!InputSim.pressInScreen(key)) why = offhand ? "swap hands key unbound" : "hotbar keys unbound";
        phase = Phase.NEXT; // the press goes in before the next tick: look at the slots again then
    }

    /** One totem is in: fetch the next one while the inventory is open anyway, or close it. */
    private void next() {
        if (!(mc.gui.screen() instanceof InventoryScreen)) { // closed by the player
            finish();
            return;
        }
        if (!carriedEmpty()) {
            abort();
            return;
        }
        int to = SpareTotem.next(offhandMissing(), emptyKeepSlot(), AntiDTap.slotToStock(), tried);
        int inv = findTotem(9, 36);
        if (to != SpareTotem.NONE && inv >= 0) {
            goal = to;
            invIndex = inv;
            startMove();
            return;
        }
        phase = Phase.CLOSING;
        float hp = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        boolean urgent = instantHealth.get() > 0 && hp <= instantHealth.floatValue();
        // the tick spent here is part of the pause
        wait = urgent ? 1 : Math.max(1, roll(closePause.lowInt(), closePause.highInt(), 0) - 1);
    }

    private void close() {
        InputSim.closeScreen();
        KeyMapping.setAll(); // pick up the keys you're still holding (a screen lets go of them all)
        releaseCursor();
    }

    /** The lock and the remembered spot are done with, whatever the next phase is. */
    private void releaseCursor() {
        cursorBack = null;
        CursorLock.release(this);
        int pick = SlotGuard.release(this);
        // a number key pressed while the inventory was held: the slot the player wanted, now that it's closed (in
        // their own inventory, still open, it would have swapped the hovered item, so it's dropped)
        if (pick >= 0 && mc.player != null && mc.gui.screen() == null) InputSim.selectSlot(pick);
    }

    /**
     * Gives the cursor back. If it was the player's own inventory that was worked in, the cursor goes back where they
     * had it; either way the lock is released, so their mouse is theirs again.
     */
    private void handBack() {
        if (cursorBack != null && mc.player != null && mc.gui.screen() instanceof AbstractContainerScreen<?>) {
            InputSim.moveCursorGui(cursorBack[0], cursorBack[1]);
        }
        releaseCursor();
    }

    /** Whether nothing is on the cursor: a press on a slot while holding a stack would put it somewhere wrong. */
    private boolean carriedEmpty() {
        return mc.player.containerMenu.getCarried().isEmpty();
    }

    /** Stops mid-sequence without pressing: close what we opened, then carry on from idle. */
    private void abort() {
        phase = Phase.CLOSING;
        wait = 1;
    }

    /** Done acting: wait (a few ticks at most) until the offhand shows the totem, then decide again. */
    private void settle() {
        handBack();
        phase = Phase.SETTLE;
        wait = 8;
        openedByUs = false;
        originalSlot = -1;
        InputLock.release(this);
    }

    private void finish() {
        handBack();
        phase = Phase.IDLE;
        openedByUs = false;
        originalSlot = -1;
        InputLock.release(this);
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

    /** Inventory index of a totem in [from, to), or -1. */
    private int findTotem(int from, int to) {
        for (int i = from; i < to; i++) if (mc.player.getInventory().getItem(i).is(Items.TOTEM_OF_UNDYING)) return i;
        return -1;
    }

    // =====================================================================================================
    // Danger
    // =====================================================================================================

    /** The most damage something nearby could do to you right now (half hearts), roughly; 0 if nothing. */
    private float danger() {
        Player me = mc.player;
        float worst = 0;
        // end crystals
        for (Entity e : mc.level.getEntities(me, me.getBoundingBox().inflate(12), e -> e instanceof EndCrystal && e.isAlive())) {
            worst = Math.max(worst, ExplosionDamage.damage(me, e.position(), ExplosionDamage.CRYSTAL_POWER, null, null));
        }
        // respawn anchors outside the Nether, beds outside the Overworld: both explode when used there
        boolean nether = mc.level.dimension() == Level.NETHER, overworld = mc.level.dimension() == Level.OVERWORLD;
        BlockPos c = me.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-6, -4, -6), c.offset(6, 4, 6))) {
            BlockState s = mc.level.getBlockState(p);
            if (!nether && s.is(Blocks.RESPAWN_ANCHOR) && s.getValue(RespawnAnchorBlock.CHARGE) > 0) {
                worst = Math.max(worst, ExplosionDamage.damage(me, Vec3.atCenterOf(p), ExplosionDamage.ANCHOR_POWER, null, p.immutable()));
            } else if (!overworld && s.getBlock() instanceof BedBlock) {
                worst = Math.max(worst, ExplosionDamage.damage(me, Vec3.atCenterOf(p), 5f, null, p.immutable()));
            }
        }
        // a fall (feather falling and armor aside, which only makes this cautious)
        if (!me.isFallFlying() && !me.isInWater() && me.fallDistance > 3) worst = Math.max(worst, (float) me.fallDistance - 3);
        // someone coming down at you with a mace: a smash can take everything
        for (Player p : mc.level.players()) {
            if (p == me || p.distanceTo(me) > 5 || !p.getMainHandItem().is(Items.MACE)) continue;
            if (p.fallDistance > 1.5 && p.getDeltaMovement().y < 0) worst = Math.max(worst, 6 + 4 * (float) Math.min(3, p.fallDistance) + 2 * (float) Math.max(0, p.fallDistance - 3));
        }
        return worst;
    }

    // =====================================================================================================
    // Randomness
    // =====================================================================================================

    /** Random time between a and b ms (minus pingPercent of your ping), as ticks rounded randomly. */
    private int roll(int a, int b, int pingPercent) {
        int lo = Math.min(a, b), hi = Math.max(a, b);
        double ms = lo + ThreadLocalRandom.current().nextDouble() * (hi - lo);
        if (pingPercent > 0 && mc.getConnection() != null && mc.player != null) {
            var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
            if (info != null) ms = Math.max(0, ms - info.getLatency() * pingPercent / 100.0);
        }
        ms = Jitter.ms(ms); // the client-wide sub-tick jitter on the drawn time
        lastRollMs = (int) Math.round(ms);
        double t = ms / 50.0;
        int ticks = (int) Math.floor(t);
        if (ThreadLocalRandom.current().nextDouble() < t - ticks) ticks++; // 75 ms is 1 or 2 ticks, 1.5 on average
        return ticks;
    }

    private static double gauss() {
        return ThreadLocalRandom.current().nextGaussian();
    }

    private static double clamp(double v, double m) {
        return Math.max(-m, Math.min(m, v));
    }
}
