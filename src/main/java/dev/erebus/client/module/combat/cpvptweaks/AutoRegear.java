package dev.erebus.client.module.combat.cpvptweaks;

import dev.erebus.client.input.CursorLock;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.input.SlotGuard;
import dev.erebus.client.mixin.ContainerScreenAccess;
import dev.erebus.client.module.combat.pot.PotMath;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;
import dev.erebus.client.util.Swings;

/**
 * Auto Regear: when supplies run low in a fight while you stand on fire, looks down, opens your inventory, drops a
 * regear shulker on the fire, and puts your view back.
 */
final class AutoRegear extends CPvPSubmodule {
    private enum Phase { IDLE, TURNING, OPENING, MOVING, PRESS, CLOSING }

    private final BoolSetting toggle;
    private final BoolSetting namedOnly;
    private final NumberSetting lowTotems;
    private final NumberSetting lowHealing;
    private final RangeSetting reaction;

    private final Supply totems = new Supply(), healing = new Supply();
    private boolean outOfTotems, outOfHealing;

    private Phase phase = Phase.IDLE;
    private int wait, openTicks, steps, step, pressTries, targetIndex = -1;
    private boolean openedByUs, pending, turned;
    private double[] from, to;
    private long actAt, cooldownUntil, turnStartedAt;
    private float startYaw, startPitch, aimYaw, aimPitch;
    private MouseSim.Profile turnProfile = MouseSim.Profile.DEFAULT;
    private MouseSim.Profile backProfile = MouseSim.Profile.DEFAULT;
    private String why;

    /** The tick you last hit a player, and the tick a player last hit you. */
    private int lastHitTick = -1000;
    private int lastAttackedTick = -1000;
    private Player watchedPlayer;

    AutoRegear(CPvPTweaks parent) {
        super(parent);
        toggle = parent.addSub(new BoolSetting("Auto Regear", "Drop a regear shulker when you're low on supplies in a "
                + "fight and standing in fire.", true));
        namedOnly = parent.addSub(new BoolSetting("Named only", "Only drop a shulker whose custom name contains "
                + "\"regear\" or \"gear\".", false).visibleWhen(toggle::get));
        lowTotems = parent.addSub(new NumberSetting("Low totems", "Regear when you're down to fewer totems than this. "
                + "Only counts once you've had this many. 0 turns this check off.", 2, 0, 10, 1)
                .visibleWhen(toggle::get));
        lowHealing = parent.addSub(new NumberSetting("Low healing", "Regear when you're down to fewer splash healing "
                + "potions than this. Only counts once you've had this many. 0 turns this check off.", 2, 0, 36, 1)
                .visibleWhen(toggle::get));
        reaction = parent.addSub(new RangeSetting("Regear reaction", "Reaction time before starting to regear, in "
                + "milliseconds.", 30, 90, 0, 500, 5).unit(" ms").visibleWhen(toggle::get));
    }

    boolean isOn() {
        return toggle.get();
    }

    String status() {
        return isOn() ? why : null;
    }

    void onEnable() {
        clearState();
        forgetSupplies();
        InputLock.release(this);
    }

    void disable() {
        if (openedByUs && mc.gui.screen() instanceof InventoryScreen) {
            InputSim.closeScreen();
            KeyMapping.setAll();
        }
        CursorLock.release(this);
        int pick = SlotGuard.release(this);
        if (pick >= 0 && mc.player != null && mc.gui.screen() == null) InputSim.selectSlot(pick);
        InputLock.release(this);
        if (turned && mc.player != null) {
            if (backProfile != null) MouseSim.returnTo(startYaw, startPitch, backProfile, 0, this);
            else stopOurTurn();
        }
        clearState();
    }

    /** Drops everything without touching the camera; for a new world, a respawn or an error. */
    void reset() {
        if (openedByUs && mc.gui.screen() instanceof InventoryScreen) {
            InputSim.closeScreen();
            KeyMapping.setAll();
        }
        CursorLock.release(this);
        int pick = SlotGuard.release(this);
        if (pick >= 0 && mc.player != null && mc.gui.screen() == null) InputSim.selectSlot(pick);
        if (turned) stopOurTurn();
        InputLock.release(this);
        clearState();
        forgetSupplies();
        cooldownUntil = 0;
    }

    private void forgetSupplies() {
        totems.forget();
        healing.forget();
        outOfTotems = outOfHealing = false;
    }

    /** Counts what you carry, every tick and whatever is open, so a kit you put on between fights is known too. */
    private void watchSupplies() {
        // a server that respawns you at once never shows you dead: the new player is the only sign
        if (mc.player != watchedPlayer) {
            watchedPlayer = mc.player;
            lastAttackedTick = -1000; // its tick count starts over
            lastHitTick = -1000;
            forgetSupplies();
        }
        int t = countTotems(), h = countHealing();
        totems.see(t);
        healing.see(h);
        outOfTotems = totems.low(t, lowTotems.intValue());
        outOfHealing = healing.low(h, lowHealing.intValue());
    }

    private void clearState() {
        phase = Phase.IDLE;
        openedByUs = false;
        pending = false;
        turned = false;
        targetIndex = -1;
        wait = openTicks = steps = step = pressTries = 0;
        from = to = null;
        why = null;
    }

    private void stopOurTurn() {
        MouseSim.stopReturn(this);
        if (MouseSim.active() && (MouseSim.aimingAt(aimYaw, aimPitch) || MouseSim.turningTo(aimYaw, aimPitch))) {
            MouseSim.stop();
        }
    }

    /** Called by the attack mixin: your hit on a player starts or continues a fight. */
    void attacked(Player player, Entity target) {
        if (player == mc.player && target instanceof Player) lastHitTick = player.tickCount;
    }

    // =====================================================================================================
    // Each tick
    // =====================================================================================================

    void tick() {
        if (!toggle.get()) {
            if (phase != Phase.IDLE) disable();
            else {
                pending = false;
                why = null;
            }
            return;
        }
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            reset();
            return;
        }
        watchSupplies();
        if (phase != Phase.IDLE && InputLock.lost(this)) {
            cancel(false);
            why = null;
            return;
        }
        switch (phase) {
            case TURNING -> turning();
            case OPENING -> opening();
            case MOVING -> moving();
            case PRESS -> press();
            case CLOSING -> closing();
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
        if (!outOfTotems && !outOfHealing) {
            pending = false;
            return;
        }
        boolean fight = inFight();
        boolean fire = standingOnFire();
        if (!fire) {
            pending = false;
            why = "need fire";
            return;
        }
        if (!fight) {
            pending = false;
            return;
        }
        if (droppedShulkerNearby()) {
            pending = false;
            why = "waiting for shulker";
            return;
        }
        int shulker = findShulker();
        if (shulker < 0) {
            pending = false;
            why = outOfTotems && outOfHealing ? "no shulker with either" : outOfTotems ? "no shulker with totems"
                    : "no shulker with healing";
            return;
        }
        why = "low supplies";
        if (!pending) {
            pending = true;
            actAt = now + Math.round(gaussMs(reaction));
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
        targetIndex = shulker;
        startTurn();
    }

    private void startTurn() {
        pending = false;
        Player p = mc.player;
        turned = true;
        startYaw = p.getYRot();
        startPitch = p.getXRot();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        aimYaw = startYaw + (float) (r.nextGaussian() * 0.4);
        // at least 84 degrees down: the dropped shulker has to land in the fire block at your feet
        aimPitch = (float) Math.min(90, Math.max(84, parent.lookDown().get() + r.nextGaussian() * 0.5));
        turnProfile = parent.buildTurnProfile();
        backProfile = parent.buildTurnProfile();
        turnStartedAt = System.currentTimeMillis();
        openedByUs = false;
        openTicks = pressTries = steps = step = 0;
        from = to = null;
        phase = Phase.TURNING;
        why = "regearing";
    }

    private void turning() {
        if (mc.gui.screen() != null) {
            cancel(true);
            return;
        }
        Player p = mc.player;
        // the chance to regear can pass while the camera turns: fire gone out, supplies picked up, or the fight over
        if (!canAct() || targetIndex < 0 || !refills(p.getInventory().getItem(targetIndex))
                || !standingOnFire() || !inFight()) {
            cancel(true);
            return;
        }
        MouseSim.aim(aimYaw, aimPitch, turnProfile, true);
        if (System.currentTimeMillis() - turnStartedAt > 2000) {
            why = "couldn't look down";
            cancel(true);
            return;
        }
        if (!MouseSim.settled() || !MouseSim.aimingAt(aimYaw, aimPitch) || p.getXRot() < 82f) return;
        if (MouseSim.active() && MouseSim.aimingAt(aimYaw, aimPitch)) MouseSim.stop();
        SlotGuard.take(this); // the player's keys and clicks stay off the inventory while it is ours
        if (!InputSim.click(mc.options.keyInventory)) {
            why = "inventory key unbound";
            cancel(true);
            return;
        }
        openedByUs = true;
        openTicks = 0;
        wait = ticks(parent.openPause());
        phase = Phase.OPENING;
    }

    private void opening() {
        if (mc.gui.screen() instanceof InventoryScreen) {
            if (--wait > 0) return;
            startMove();
        } else if (mc.gui.screen() != null || ++openTicks > 10) { // never opened, or something else opened instead
            cancel(true);
        }
    }

    private void startMove() {
        double[] at = slotCenter(targetIndex);
        if (at == null) {
            finishAfterClose(false);
            return;
        }
        CursorLock.take(this); // the cursor is ours until the drop is pressed
        from = InputSim.cursorGui();
        to = new double[]{at[0] + clamp(gauss() * 2.5, 5), at[1] + clamp(gauss() * 2.5, 5)};
        steps = ticksMs(parent.cursorTime().get());
        step = 0;
        pressTries = 0;
        phase = Phase.MOVING;
    }

    private void moving() {
        if (!(mc.gui.screen() instanceof InventoryScreen)) {
            finishAfterClose(false); // closed by the player
            return;
        }
        if (!carriedEmpty()) { // something is on the cursor: don't drop with a press that might pick it up
            finishAfterClose(false);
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
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            finishAfterClose(false);
            return;
        }
        if (!carriedEmpty()) {
            finishAfterClose(false);
            return;
        }
        Slot hovered = ((ContainerScreenAccess) screen).erebus$hoveredSlot();
        // still the slot picked, and still a regear shulker: items can move while the inventory is open
        if (hovered == null || hovered.container != mc.player.getInventory()
                || hovered.getContainerSlot() != targetIndex || !isRegearShulker(hovered.getItem())) {
            if (++pressTries > 3) { // can't get onto it: give up for now
                finishAfterClose(false);
                return;
            }
            double[] at = slotCenter(targetIndex);
            if (at != null) InputSim.moveCursorGui(at[0], at[1]);
            return;
        }
        if (!InputSim.pressInScreen(mc.options.keyDrop)) {
            why = "drop key unbound";
            finishAfterClose(false);
            return;
        }
        CursorLock.release(this); // lets go once the drop press has gone out
        phase = Phase.CLOSING;
        wait = ticks(parent.closePause());
    }

    private void closing() {
        if (!(mc.gui.screen() instanceof InventoryScreen)) { // closed by the player
            finishAfterClose(true);
            return;
        }
        if (--wait > 0) return;
        finishAfterClose(true);
    }

    /** Closes the inventory if this module opened it, releases every lock and gives the view back. */
    private void finishAfterClose(boolean dropped) {
        if (openedByUs && mc.gui.screen() instanceof InventoryScreen) {
            InputSim.closeScreen();
            KeyMapping.setAll(); // pick up the keys you're still holding
        }
        openedByUs = false;
        CursorLock.release(this);
        int pick = SlotGuard.release(this);
        if (pick >= 0 && mc.player != null && mc.gui.screen() == null) InputSim.selectSlot(pick);
        InputLock.release(this);
        if (turned && mc.player != null && backProfile != null) {
            MouseSim.returnTo(startYaw, startPitch, backProfile, 0, this);
        }
        phase = Phase.IDLE;
        pending = false;
        turned = false;
        targetIndex = -1;
        wait = openTicks = steps = step = pressTries = 0;
        from = to = null;
        cooldownUntil = System.currentTimeMillis() + (dropped ? 5000 : 250);
        if (dropped) why = null;
    }

    /** Stops before dropping: closes an inventory we opened and gives the camera back. */
    private void cancel(boolean giveView) {
        if (openedByUs && mc.gui.screen() instanceof InventoryScreen) {
            InputSim.closeScreen();
            KeyMapping.setAll();
        }
        openedByUs = false;
        CursorLock.release(this);
        int pick = SlotGuard.release(this);
        if (pick >= 0 && mc.player != null && mc.gui.screen() == null) InputSim.selectSlot(pick);
        InputLock.release(this);
        if (turned && mc.player != null) {
            if (giveView && backProfile != null) MouseSim.returnTo(startYaw, startPitch, backProfile, 0, this);
            else stopOurTurn();
        }
        phase = Phase.IDLE;
        pending = false;
        turned = false;
        targetIndex = -1;
        wait = openTicks = steps = step = pressTries = 0;
        from = to = null;
        cooldownUntil = System.currentTimeMillis() + 250;
    }

    // =====================================================================================================
    // Conditions
    // =====================================================================================================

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

    private int countHealing() {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (heals(s)) n += s.getCount();
        }
        return n;
    }

    private static boolean heals(ItemStack s) {
        if (!s.is(Items.SPLASH_POTION)) return false;
        PotionContents c = s.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        for (MobEffectInstance fx : c.getAllEffects()) {
            if (fx.is(MobEffects.INSTANT_HEALTH)) return true;
        }
        return false;
    }

    /** Standing on top of fire with both feet on the ground. */
    private boolean standingOnFire() {
        Player p = mc.player;
        if (!p.onGround() || p.isPassenger()) return false;
        return mc.level.getBlockState(p.blockPosition()).getBlock() instanceof BaseFireBlock;
    }

    /**
     * Whether a player is attacking you or you hit one recently: a player's hit in the last five seconds, one swinging
     * at you in reach, one drawing a bow, crossbow or trident at you, or one near you with a crystal in hand facing
     * you. The same fight test Auto Pot uses.
     */
    private boolean inFight() {
        int now = mc.player.tickCount;
        if (mc.player.hurtTime > 0 && hurtByPlayer()) lastAttackedTick = now;
        if (PotMath.recentlyAttacked(now, lastAttackedTick) || PotMath.recentlyAttacked(now, lastHitTick)) return true;
        for (Player p : mc.level.players()) {
            if (p == mc.player || !p.isAlive() || p.isSpectator()) continue;
            double distance = p.distanceTo(mc.player);
            if (distance > PotMath.AIM_RANGE) continue;
            Vec3 toMe = mc.player.getEyePosition().subtract(p.getEyePosition());
            double facing = toMe.lengthSqr() < 1e-9 ? 1 : p.getViewVector(1f).dot(toMe.normalize());
            if (PotMath.swingingAtYou(distance, Swings.ticks(p), facing)) return true;
            if (p.isUsingItem() && aimed(p.getUseItem()) && PotMath.drawingAtYou(distance, facing)) return true;
            boolean crystal = p.getMainHandItem().is(Items.END_CRYSTAL) || p.getOffhandItem().is(Items.END_CRYSTAL);
            if (crystal && PotMath.crystalAtYou(distance, facing)) return true;
        }
        return false;
    }

    private static boolean aimed(ItemStack s) {
        return s.getItem() instanceof BowItem || s.getItem() instanceof CrossbowItem || s.is(Items.TRIDENT);
    }

    private static boolean hurtByPlayer() {
        DamageSource src = mc.player.getLastDamageSource();
        if (src == null) return false;
        return src.getEntity() instanceof Player p && p != mc.player || src.getDirectEntity() instanceof Player;
    }

    /**
     * Inventory index of the shulker to drop, or -1: of those holding what you ran out of, a named regear shulker
     * first, otherwise the fullest one.
     */
    private int findShulker() {
        int[] contents = new int[36];
        boolean[] named = new boolean[36];
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (!refills(s)) continue;
            ItemContainerContents c = s.get(DataComponents.CONTAINER);
            int count = 0;
            if (c != null) count = (int) c.nonEmptyItemCopyStream().count();
            contents[i] = Math.max(1, count);
            named[i] = isRegearName(s);
        }
        return CPvPMath.chooseShulker(contents, named);
    }

    /** Whether this is a regear shulker holding something you are out of. */
    private boolean refills(ItemStack s) {
        if (!isRegearShulker(s)) return false;
        boolean hasTotems = false, hasHealing = false;
        for (ItemStack in : s.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItemCopyStream().toList()) {
            hasTotems |= in.is(Items.TOTEM_OF_UNDYING);
            hasHealing |= heals(in);
        }
        return CPvPMath.refills(outOfTotems, outOfHealing, hasTotems, hasHealing);
    }

    /**
     * Whether a shulker box item is one to drop: non-empty, named regear/gear, or (unless Named only) holding gear such
     * as armour, weapons, potions, totems, pearls, crystals or food. A shulker of building blocks is left alone.
     */
    private boolean isRegearShulker(ItemStack s) {
        if (s.isEmpty() || !(s.getItem() instanceof BlockItem bi) || !(bi.getBlock() instanceof ShulkerBoxBlock)) {
            return false;
        }
        ItemContainerContents c = s.get(DataComponents.CONTAINER);
        if (c == null || c.nonEmptyItemCopyStream().findAny().isEmpty()) return false;
        boolean named = isRegearName(s);
        if (namedOnly.get()) return named;
        return CPvPMath.regearShulker(named, hasGearContents(c));
    }

    private static boolean hasGearContents(ItemContainerContents c) {
        for (ItemStack s : c.nonEmptyItemCopyStream().toList()) {
            if (s.isEmpty()) continue;
            if (s.is(Items.TOTEM_OF_UNDYING) || s.is(Items.ENDER_PEARL) || s.is(Items.ENDER_EYE)
                    || s.is(Items.OBSIDIAN) || s.is(Items.END_CRYSTAL) || s.is(Items.RESPAWN_ANCHOR)
                    || s.is(Items.GLOWSTONE) || s.is(Items.ARROW) || s.is(Items.SPECTRAL_ARROW)
                    || s.is(Items.WIND_CHARGE) || s.is(Items.MACE) || s.is(Items.TRIDENT)
                    || s.is(Items.BOW) || s.is(Items.CROSSBOW) || s.is(Items.SHIELD) || s.is(Items.ELYTRA)
                    || s.is(Items.POTION) || s.is(Items.SPLASH_POTION) || s.is(Items.LINGERING_POTION)
                    || s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES) || s.is(ItemTags.PICKAXES)
                    || s.is(ItemTags.SHOVELS) || s.is(ItemTags.HEAD_ARMOR) || s.is(ItemTags.CHEST_ARMOR)
                    || s.is(ItemTags.LEG_ARMOR) || s.is(ItemTags.FOOT_ARMOR)
                    || s.get(DataComponents.FOOD) != null || s.get(DataComponents.EQUIPPABLE) != null) {
                return true;
            }
        }
        return false;
    }

    /** Whether a regear shulker we dropped is still lying near the player, burning or spilling. */
    private boolean droppedShulkerNearby() {
        if (mc.level == null || mc.player == null) return false;
        return !mc.level.getEntitiesOfClass(ItemEntity.class, mc.player.getBoundingBox().inflate(3.0),
                e -> e.isAlive() && isRegearShulker(e.getItem())).isEmpty();
    }

    private static boolean isRegearName(ItemStack s) {
        Component name = s.get(DataComponents.CUSTOM_NAME);
        return name != null && CPvPMath.regearName(name.getString());
    }
}
