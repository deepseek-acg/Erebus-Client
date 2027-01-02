package dev.erebus.client.module.player;

import com.mojang.blaze3d.platform.InputConstants;
import dev.erebus.client.input.CursorLock;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.SlotGuard;
import dev.erebus.client.mixin.ContainerScreenAccess;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.pot.PotMath;
import dev.erebus.client.module.player.layout.Layout;
import dev.erebus.client.module.player.layout.LayoutItems;
import dev.erebus.client.module.player.layout.LayoutPlan;
import dev.erebus.client.module.player.layout.LayoutPlan.Have;
import dev.erebus.client.module.player.layout.LayoutPlan.Press;
import dev.erebus.client.module.player.layout.SavedStack;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.setting.LayoutSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.setting.TextSetting;
import dev.erebus.client.util.Hovered;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.world.inventory.Slot;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Saves how your inventory is laid out, and puts it back that way when you press the layout's key: a mace set to open
 * the fight with, a crystal set to go on with, from the same items.
 *
 * <p>What goes where, and the fewest presses for it, is worked out by {@link LayoutPlan}. The moves themselves are
 * the ones a player makes: the inventory opens with its key, the cursor goes over a slot, and a hotbar key or the
 * swap-hands key swaps it. The hotbar and the offhand are done first, so closing the inventory early leaves the part
 * that matters. What you wear is part of a layout too, so a key can trade an elytra for the chestplate. Nothing is
 * thrown away.
 *
 * <p>Each press is checked against what the last ones should have left behind. When something else changed meanwhile (a
 * totem popped, something was picked up) the rest is worked out again from what is really there. Auto Totem may take
 * the inventory over at any moment; this waits, and goes on after it.
 */
public final class InventoryManager extends Module {
    /** How many layouts can be saved. The next one shows once the one before it has something in it. */
    private static final int LAYOUTS = 6;
    /** Ticks to wait for hands another module has before giving up. */
    private static final int HANDS_WAIT = 40;
    /** How often one key press may have the rest worked out again. */
    private static final int REPLANS = 8;

    private enum Phase { IDLE, HANDS, OPENING, MOVING, PRESS, CLOSING }

    private static InventoryManager instance;

    private final List<TextSetting> names = new ArrayList<>();
    private final List<KeybindSetting> keys = new ArrayList<>();
    private final List<LayoutSetting> layouts = new ArrayList<>();
    private final ModeSetting arrange;
    private final RangeSetting openPause;
    private final RangeSetting moveTime;
    private final RangeSetting closePause;

    private Phase phase = Phase.IDLE;
    /** The layout being put in place. */
    private int chosen = -1;
    private boolean openedByUs;
    /** Auto Totem needed the offhand on the way: what it put there stays, or the two would undo each other forever. */
    private boolean offhandTaken;
    private int wait, waited, pressTries, replans, presses;
    private final ArrayDeque<Press> plan = new ArrayDeque<>();
    /** What the presses so far should have left in each place. */
    private Map<Integer, Have> expected = Map.of();
    /** The saved items there was nothing for. */
    private final Set<String> missing = new LinkedHashSet<>();
    private double[] from, to, cursorBack;
    private int step, steps;
    private String why;

    public InventoryManager() {
        super("Inventory Manager", "Saves layouts of your inventory and arranges it like one when you press its key.",
                Category.PLAYER);
        instance = this;
        for (int i = 0; i < LAYOUTS; i++) {
            int n = i + 1, at = i;
            group("Layout " + n);
            names.add(add(new TextSetting("Name " + n, "What you call this layout.", "Layout " + n, 20)));
            keys.add(add(new KeybindSetting("Key " + n, "Arranges your inventory like this layout. Press it again to "
                    + "stop.", KeybindSetting.NONE)));
            layouts.add(add(new LayoutSetting("Layout " + n, "The saved items and where they go. Only the item and "
                    + "its place matter: amounts and wear don't, and a similar item fills in for a missing one.",
                    InventoryManager::current)));
            names.get(i).visibleWhen(() -> shown(at));
            keys.get(i).visibleWhen(() -> shown(at));
            layouts.get(i).visibleWhen(() -> shown(at));
        }
        group("Arranging");
        arrange = add(new ModeSetting("Arrange", "Everything also puts the rest of your inventory in order. Hotbar "
                + "and offhand is faster. Your armor is arranged either way.",
                "Everything", "Everything", "Hotbar and offhand"));
        openPause = add(new RangeSetting("Open pause", "How long the inventory is open before the first move.",
                50, 110, 0, 500, 10).unit(" ms"));
        // NoCheatPlus counts inventory clicks: at 50 to 100 ms it flagged a long rearrangement every so often
        moveTime = add(new RangeSetting("Move time", "How long the cursor takes to each slot. Lower is faster, and "
                + "easier for an anticheat to notice.", 70, 120, 30, 400, 10).unit(" ms"));
        closePause = add(new RangeSetting("Close pause", "How long the inventory stays open after the last move.",
                40, 110, 0, 500, 10).unit(" ms"));
        advanced("Open pause", "Close pause");
    }

    private boolean shown(int i) {
        return i == 0 || !layouts.get(i).chosen().isEmpty() || !layouts.get(i - 1).chosen().isEmpty();
    }

    /** Your inventory as a layout, or null while there is none. */
    private static Layout current() {
        if (mc.player == null) return null;
        Map<Integer, SavedStack> stacks = new HashMap<>();
        LayoutItems.have(mc.player.getInventory()).forEach((place, have) -> stacks.put(place, have.stack()));
        return new Layout(stacks);
    }

    // =====================================================================================================
    // Keys
    // =====================================================================================================

    /** The player pressed a key, while playing or with the inventory open. True when it is a layout's. */
    public static boolean onKey(int key) {
        InventoryManager m = instance;
        if (m == null || !m.isEnabled() || mc.player == null || !KeybindSetting.isBindable(key)) return false;
        // with the recipe book out the key may be meant for its search
        if (mc.gui.screen() != null && (!inInventory() || recipesOpen())) return false;
        for (int i = 0; i < LAYOUTS; i++) {
            if (m.keys.get(i).get() == key && m.shown(i)) {
                m.pressed(i);
                return true;
            }
        }
        return false;
    }

    private static boolean inInventory() {
        return mc.gui.screen() instanceof InventoryScreen;
    }

    private static boolean recipesOpen() {
        return mc.gui.screen().children().stream()
                .anyMatch(c -> c instanceof RecipeBookComponent<?> book && book.isVisible());
    }

    private void pressed(int i) {
        if (phase != Phase.IDLE) {
            boolean same = chosen == i;
            finish(false);
            if (same) return;
        }
        if (layouts.get(i).get().isEmpty()) {
            chat(names.get(i).get() + " is empty. Save your inventory to it in the menu first.");
            return;
        }
        chosen = i;
        waited = replans = presses = 0;
        offhandTaken = false;
        missing.clear();
        phase = Phase.HANDS;
    }

    // =====================================================================================================
    // Each tick
    // =====================================================================================================

    @Override
    protected void onDisable() {
        if (phase != Phase.IDLE) finish(false);
    }

    @Override
    public void onPreTick() {
        if (phase == Phase.IDLE) return;
        try {
            if (!canAct()) finish(false);
            else tick();
        } catch (Throwable t) { // one bad tick must not leave the hands or the cursor locked
            finish(false);
            throw t;
        }
    }

    private static boolean canAct() {
        return mc.player != null && mc.level != null && mc.gameMode != null && !mc.player.isDeadOrDying()
                && !mc.player.isSpectator() && !mc.player.isCreative();
    }

    private void tick() {
        if (phase != Phase.HANDS && InputLock.lost(this)) { // Auto Totem: it goes first, and leaves the inventory open
            letGo();
            waited = 0;
            offhandTaken = true;
            phase = Phase.HANDS;
        }
        switch (phase) {
            case HANDS -> hands();
            case OPENING -> opening();
            case MOVING -> moving();
            case PRESS -> press();
            case CLOSING -> closing();
            default -> {
            }
        }
    }

    /** Waits until the hands are free, then opens the inventory, or goes on in the one that's open. */
    private void hands() {
        why = "waiting";
        boolean open = mc.gui.screen() != null;
        if (open && !inInventory() || !open && openedByUs || ++waited > HANDS_WAIT) {
            finish(false);
            return;
        }
        // a click still queued belongs to what is in hand now
        if (!open && InputSim.clickOrSlotQueued() || !InputLock.tryClaim(this)) return;
        why = names.get(chosen).get();
        SlotGuard.take(this);
        if (open) {
            if (!openedByUs) cursorBack = InputSim.cursorGui();
            replan();
            return;
        }
        if (!InputSim.click(mc.options.keyInventory)) {
            chat("Bind a key to open your inventory first.");
            finish(false);
            return;
        }
        openedByUs = true;
        waited = 0;
        wait = ticks(openPause);
        phase = Phase.OPENING;
    }

    private void opening() {
        if (inInventory()) {
            if (--wait <= 0) replan();
        } else if (mc.gui.screen() != null || ++waited > 10) { // never opened, or something else did
            finish(false);
        }
    }

    /** Works out the presses from what is there now, and starts on them. */
    private void replan() {
        plan.clear();
        missing.clear();
        if (!carriedEmpty()) { // the player has something on the cursor: a swap would put it nowhere good
            finish(false);
            return;
        }
        Layout layout = wanted();
        expected = reachable();
        plan.addAll(LayoutPlan.plan(layout.stacks(), expected, bound()));
        Map<Integer, Integer> sources = LayoutPlan.sources(layout.stacks(), expected);
        for (Map.Entry<Integer, SavedStack> e : layout.hands().stacks().entrySet()) {
            if (!sources.containsKey(e.getKey())) missing.add(LayoutItems.name(e.getValue()));
        }
        next();
    }

    private void next() {
        if (plan.isEmpty()) {
            phase = Phase.CLOSING;
            wait = ticks(closePause);
            return;
        }
        double[] at = slotCenter(plan.peek().over());
        if (at == null) {
            finish(false);
            return;
        }
        SlotGuard.take(this);
        CursorLock.take(this);
        from = InputSim.cursorGui();
        to = new double[]{at[0] + near(), at[1] + near()};
        step = 0;
        steps = ticks(moveTime);
        pressTries = 0;
        phase = Phase.MOVING;
        moving(); // the press before this is already on its way: the hand is free to go on
    }

    private void moving() {
        if (interrupted()) return;
        step++;
        double t = Math.min(1, (double) step / steps);
        double e = t * t * (3 - 2 * t); // eased, like a hand
        double wobble = t < 1 ? 1.5 : 0;
        InputSim.moveCursorGui(from[0] + (to[0] - from[0]) * e + gauss() * wobble,
                from[1] + (to[1] - from[1]) * e + gauss() * wobble);
        if (step >= steps) phase = Phase.PRESS; // the screen picks up the slot under the cursor on its next frame
    }

    private void press() {
        if (interrupted()) return;
        Press p = plan.peek();
        Map<Integer, Have> now = LayoutItems.have(mc.player.getInventory());
        if (differs(now, p.over()) || differs(now, p.key())) {
            retry();
            return;
        }
        Slot hovered = Hovered.slot((AbstractContainerScreen<?>) mc.gui.screen());
        if (hovered == null || hovered.container != mc.player.getInventory()
                || hovered.getContainerSlot() != p.over()) {
            if (++pressTries > 3) {
                finish(false);
                return;
            }
            double[] at = slotCenter(p.over());
            if (at != null) InputSim.moveCursorGui(at[0], at[1]);
            return;
        }
        InputSim.pressInScreen(key(p.key()));
        presses++;
        plan.poll();
        expected = LayoutPlan.after(now, p);
        next();
    }

    private boolean differs(Map<Integer, Have> now, int place) {
        Have is = now.get(place), should = expected.get(place);
        return is == null || should == null ? is != should : !is.stack().equals(should.stack());
    }

    /** The chosen layout, or the part of it that is to be arranged. */
    private Layout wanted() {
        Layout layout = layouts.get(chosen).get();
        if (offhandTaken) layout = layout.without(LayoutPlan.OFFHAND);
        for (int place : layout.stacks().keySet()) {
            if (LayoutItems.stuck(mc.player.getInventory(), place)) layout = layout.without(place);
        }
        return arrange.is("Hotbar and offhand") ? layout.hands() : layout;
    }

    /** What there is to arrange: not the offhand, once Auto Totem is at it. */
    private Map<Integer, Have> reachable() {
        Map<Integer, Have> have = LayoutItems.have(mc.player.getInventory());
        if (offhandTaken) have.remove(LayoutPlan.OFFHAND);
        return have;
    }

    /** Something changed on the way: the rest from what is there now. */
    private void retry() {
        if (++replans > REPLANS) finish(false);
        else replan();
    }

    private void closing() {
        if (interrupted()) return;
        if (--wait > 0) return;
        // the last press has long gone out: whatever the server or a popped totem changed since is put right as well
        Layout layout = wanted();
        boolean done = LayoutPlan.plan(layout.stacks(), reachable(), bound()).isEmpty();
        if (!done && ++replans <= REPLANS) replan();
        else finish(true);
    }

    /** Ends it when the inventory was closed, or the player picked something up in it. */
    private boolean interrupted() {
        if (inInventory() && carriedEmpty()) return false;
        finish(false);
        return true;
    }

    // =====================================================================================================
    // Ending
    // =====================================================================================================

    private void finish(boolean done) {
        boolean close = openedByUs && inInventory();
        if (!close && cursorBack != null && inInventory()) {
            InputSim.moveCursorGui(cursorBack[0], cursorBack[1]);
        }
        if (close && !InputLock.heldByOther(this)) {
            InputSim.closeScreen();
            KeyMapping.setAll(); // pick up the keys you're still holding
        }
        letGo();
        InputLock.release(this);
        if (done && !missing.isEmpty()) chat(names.get(chosen).get() + " is set, without " + list(missing) + ".");
        phase = Phase.IDLE;
        openedByUs = false;
        cursorBack = null;
        plan.clear();
        expected = Map.of();
        why = null;
        chosen = -1;
    }

    /** The cursor and the slot keys are the player's again, and a slot they asked for meanwhile is picked. */
    private void letGo() {
        CursorLock.release(this);
        int pick = SlotGuard.release(this);
        if (pick >= 0 && mc.player != null && mc.gui.screen() == null && !InputLock.heldByOther(this)) {
            InputSim.selectSlot(pick);
        }
    }

    private static String list(Set<String> names) {
        List<String> all = List.copyOf(names);
        return all.size() <= 3 ? String.join(", ", all)
                : String.join(", ", all.subList(0, 3)) + " and " + (all.size() - 3) + " more";
    }

    @Override
    public String suffix() {
        return why;
    }

    // =====================================================================================================
    // Helpers
    // =====================================================================================================

    private static KeyMapping key(int place) {
        return place == LayoutPlan.OFFHAND ? mc.options.keySwapOffhand : mc.options.keyHotbarSlots[place];
    }

    /** The hotbar slots, and the offhand, whose key is bound. */
    private Set<Integer> bound() {
        Set<Integer> out = new HashSet<>();
        for (int i = 0; i < 9; i++) if (hasKey(i)) out.add(i);
        if (!offhandTaken && hasKey(LayoutPlan.OFFHAND)) out.add(LayoutPlan.OFFHAND);
        return out;
    }

    private static boolean hasKey(int place) {
        return !InputConstants.UNKNOWN.equals(KeyMappingHelper.getBoundKeyOf(key(place)));
    }

    private static boolean carriedEmpty() {
        return mc.player.containerMenu.getCarried().isEmpty();
    }

    private static double[] slotCenter(int place) {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) return null;
        var acc = (ContainerScreenAccess) screen;
        for (Slot s : screen.getMenu().slots) {
            if (s.container == mc.player.getInventory() && s.getContainerSlot() == place) {
                return new double[]{acc.erebus$leftPos() + s.x + 8, acc.erebus$topPos() + s.y + 8};
            }
        }
        return null;
    }

    private static double gauss() {
        return ThreadLocalRandom.current().nextGaussian();
    }

    /** Somewhere on the slot, not always its exact center. */
    private static double near() {
        return Math.clamp(gauss() * 2.5, -5, 5);
    }

    private static int ticks(RangeSetting r) {
        double ms = Jitter.ms(PotMath.gaussianIn(r.low(), r.high(), gauss()));
        return Math.max(1, PotMath.ticks(ms, ThreadLocalRandom.current().nextDouble()));
    }
}
