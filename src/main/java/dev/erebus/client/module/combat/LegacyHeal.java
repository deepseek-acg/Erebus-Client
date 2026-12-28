package dev.erebus.client.module.combat;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.input.PlayerActs;
import dev.erebus.client.module.combat.legacy.HealPlan;
import dev.erebus.client.module.combat.legacy.HealPlan.Way;
import dev.erebus.client.module.combat.pot.PotMath;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.util.Ping;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * Heals in a 1.8 fight: golden heads, splash healing, golden apples and drinkable potions, the quickest one there is.
 * Below its Health setting it waits for a gap, an opponent far enough away for the time the item takes
 * ({@link HealPlan}); below Emergency it no longer waits.
 *
 * <p>Everything goes through the hotbar and the use key, and for a splash potion a look at your feet and back. It never
 * opens the inventory: Auto Pot's refill keeps the hotbar stocked on this side too, and leaves the healing to this
 * module while it is on.
 *
 * <p>You come first: an attack press or a slot pick stops it at once, and it stays off for a moment. An attack press made
 * while eating is given back a tick later, as the game drops clicks made while an item is in use. It never interrupts
 * something you are eating, drinking or drawing yourself.
 */
public final class LegacyHeal extends LegacyModule {
    private static LegacyHeal instance;

    /** The look down for a splash potion, from which pitch it can be thrown, and the turn itself. */
    private static final float DOWN = 88f, THROW_FROM = 78f;
    private static final MouseSim.Profile TURN = new MouseSim.Profile(850, 30, 28, 0.1f, 0f, 0f, 1e9f);
    /** How long it stays away after you reached for something yourself (ms), and after a heal of its own. */
    private static final long YOURS = 1500, AFTER = 350;
    /** The longest a turn or a meal may take before it gives up (ticks): eating takes 32. */
    private static final int TURN_LIMIT = 30, EAT_LIMIT = 50;

    private final NumberSetting health;
    private final NumberSetting emergency;
    private final NumberSetting throwRoom;
    private final NumberSetting eatRoom;
    private final BoolSetting heads;
    private final BoolSetting splash;
    private final BoolSetting apples;
    private final BoolSetting enchanted;
    private final BoolSetting drinks;

    private enum Phase { IDLE, AIMING, SETTLING, EATING }

    private final PlayerActs.Watch hands = new PlayerActs.Watch();
    private final SlotLoan slot = new SlotLoan();
    private Phase phase = Phase.IDLE;
    private int wait, age;
    private long nextAt;
    /** The view before the look down, and where it goes meanwhile. */
    private float startYaw, startPitch, aimYaw, aimPitch;
    private boolean turned, using, started;
    /** Whether it holds the hands only for Auto Block to lower the sword. */
    private boolean lowering;
    /** Your attack press that the meal swallowed: sent on the next tick. */
    private boolean owed;
    private String why;

    public LegacyHeal() {
        super("Auto Heal", "Heals you with golden heads, golden apples and potions when there's a gap in the fight. "
                + "Attacking or switching slots cancels it.");
        instance = this;
        health = add(new NumberSetting("Health", "Heal at or below this health in half hearts (20 is full).", 12, 1, 39, 1));
        emergency = add(new NumberSetting("Emergency", "At or below this health in half hearts, heal without waiting for a "
                + "gap. 0 always waits.", 6, 0, 39, 1));
        throwRoom = add(new NumberSetting("Room to throw", "How far the nearest opponent must be before throwing a splash "
                + "potion.", 3.5, 0, 16, 0.5).unit(" blocks"));
        eatRoom = add(new NumberSetting("Room to eat", "How far away opponents have to be before you eat or drink, "
                + "since it takes 1.6 seconds and slows you down.", 6, 0, 32, 0.5).unit(" blocks"));
        group("Items");
        heads = add(new BoolSetting("Golden heads", "Use player heads named Golden Head. They work with one click, so they "
                + "don't need a gap.", true));
        splash = add(new BoolSetting("Splash potions", "Throw splash potions of healing at your feet.", true));
        apples = add(new BoolSetting("Golden apples", "Eat golden apples. Outside an emergency, not while you still have "
                + "regeneration.", true));
        enchanted = add(new BoolSetting("Enchanted apples", "Also eat enchanted golden apples.", false)
                .visibleWhen(apples::get));
        drinks = add(new BoolSetting("Drinkable potions", "Drink potions of healing or regeneration.", true));
        advanced("Room to throw", "Room to eat");
    }

    @Override
    public String[] formerNames() {
        return new String[]{"Heal"};
    }

    /** Whether healing is this module's job right now, so Auto Pot leaves it alone. */
    static boolean handles() {
        return instance != null && instance.isEnabled() && LegacyMode.active();
    }

    @Override
    protected void onEnable() {
        hands.reset();
        nextAt = 0;
        why = null;
        owed = false;
    }

    @Override
    protected void onDisable() {
        finish(true, 0);
        owed = false;
    }

    @Override
    public String suffix() {
        return switch (phase) {
            case AIMING, SETTLING -> "potion";
            case EATING -> "eating";
            default -> why;
        };
    }

    @Override
    public void onPreTick() {
        hands.poll();
        if (mc.player == null || mc.level == null || mc.player.isDeadOrDying()) {
            finish(false, 0);
            owed = false;
            return;
        }
        if (phase == Phase.IDLE) {
            if (owed) {
                owed = false;
                if (playing()) InputSim.click(mc.options.keyAttack);
                return;
            }
            idle();
            return;
        }
        if (InputLock.lost(this)) { // another module took the hands: the slot and the view are its own now
            slot.drop();
            turned = false;
            finish(false, AFTER);
            return;
        }
        if (mc.gui.screen() != null) {
            finish(true, AFTER);
            return;
        }
        if (hands.picked()) {
            finish(false, YOURS); // your pick stands
            return;
        }
        if (hands.attacked()) {
            owed = mc.player.isUsingItem();
            finish(true, YOURS);
            return;
        }
        age++;
        switch (phase) {
            case AIMING -> aiming();
            case SETTLING -> {
                MouseSim.aim(aimYaw, aimPitch, TURN, true);
                if (--wait <= 0) finish(true, AFTER + (long) Math.max(0, Ping.ms()));
            }
            case EATING -> eating();
            default -> {
            }
        }
    }

    private void idle() {
        why = null;
        if (lowering) { // everything below is asked again: a tick is long enough for the gap to be gone
            lowering = false;
            InputLock.release(this);
        }
        if (!playing() || System.currentTimeMillis() < nextAt) return;
        double hp = mc.player.getHealth();
        if (hp > health.get()) return;
        if (handsTaken() != null || PlayerActs.work() != null || hands.picked() || hands.attacked()
                || InputSim.clickOrSlotQueued()) return;
        boolean blocking = SwordBlock.raised(); // its block makes way; what you use yourself doesn't
        if (mc.player.isUsingItem() && !blocking) return;
        if (potionOnTheWay()) return;
        int head = heads.get() ? find(LegacyHeal::goldenHead) : -1;
        int pot = splash.get() ? find(s -> s.is(Items.SPLASH_POTION) && gives(s, MobEffects.INSTANT_HEALTH)) : -1;
        boolean now = hp <= emergency.get();
        boolean regen = mc.player.hasEffect(MobEffects.REGENERATION);
        int apple = apples.get() && (now || !regen) ? apple() : -1;
        int drink = drinks.get() ? find(s -> s.is(Items.POTION) && (gives(s, MobEffects.INSTANT_HEALTH)
                || !regen && gives(s, MobEffects.REGENERATION))) : -1;
        if (head < 0 && pot < 0 && apple < 0 && drink < 0) {
            why = apples.get() && apple() >= 0 ? "still regenerating" : "nothing to heal with";
            return;
        }
        Way way = HealPlan.choose(hp, health.get(), emergency.get(), nearest(), throwRoom.get(), eatRoom.get(),
                head >= 0 && !usesBlock(), pot >= 0, apple >= 0, drink >= 0);
        if (way == Way.NONE) {
            why = "waiting for a gap";
            return;
        }
        if (way != Way.SPLASH && usesBlock()) {
            why = "looking at a usable block";
            return;
        }
        if (!InputLock.tryClaim(this)) return;
        if (blocking) { // Auto Block lowers it once the hands are taken, and lets go of the use key: start after that
            lowering = true;
            return;
        }
        age = 0;
        switch (way) {
            case HEAD -> {
                slot.take(head);
                InputSim.click(mc.options.keyUse);
                turned = false;
                wait = Math.max(1, Jitter.ticks(1));
                phase = Phase.EATING;
                started = true; // nothing to wait for: the click is all of it
            }
            case SPLASH -> {
                slot.take(pot);
                startYaw = mc.player.getYRot();
                startPitch = mc.player.getXRot();
                ThreadLocalRandom r = ThreadLocalRandom.current();
                aimYaw = startYaw + (float) (r.nextGaussian() * 1.2);
                aimPitch = (float) Math.min(90, DOWN + r.nextGaussian() * 0.8);
                turned = true;
                phase = Phase.AIMING;
                MouseSim.aim(aimYaw, aimPitch, TURN, true);
            }
            default -> {
                slot.take(way == Way.APPLE ? apple : drink);
                InputSim.setKey(mc.options.keyUse, true);
                InputSim.click(mc.options.keyUse); // a held key alone waits out the game's four ticks between uses
                using = true;
                started = false;
                wait = 1;
                phase = Phase.EATING;
            }
        }
    }

    private void aiming() {
        MouseSim.aim(aimYaw, aimPitch, TURN, true);
        if (age > TURN_LIMIT) {
            finish(true, AFTER);
            return;
        }
        if (mc.player.isUsingItem() || !PotMath.lowEnough(mc.player.getXRot(), THROW_FROM)) return;
        HitResult below = Crosshair.current();
        if (below != null && below.getType() == HitResult.Type.ENTITY || usesBlock()) { // the click would be for that
            finish(true, YOURS);
            why = "can't throw here";
            return;
        }
        if (!mc.player.getMainHandItem().is(Items.SPLASH_POTION)) return;
        InputSim.use();
        phase = Phase.SETTLING;
        wait = Math.max(1, Jitter.ticks(1));
    }

    private void eating() {
        if (mc.player.isUsingItem()) {
            started = true;
            if (age > EAT_LIMIT) finish(true, YOURS);
            return;
        }
        // before the first use tick it hasn't begun; after it, it is eaten
        if (started && --wait > 0) return;
        if (started || age > 5) finish(true, AFTER + (long) Math.max(0, Ping.ms()));
    }

    /** Ends what it was doing: use key and view back, and with {@code giveBack} the slot. */
    private void finish(boolean giveBack, long pause) {
        if (lowering) {
            lowering = false;
            InputLock.release(this);
        }
        if (phase == Phase.IDLE) return;
        phase = Phase.IDLE;
        if (using) {
            using = false;
            InputSim.setKey(mc.options.keyUse, false);
            InputSim.handBack(mc.options.keyUse);
        }
        if (turned) {
            turned = false;
            MouseSim.returnTo(startYaw, startPitch, TURN, 0, this);
        }
        if (giveBack) slot.giveBack();
        else slot.drop();
        InputLock.release(this);
        nextAt = System.currentTimeMillis() + Jitter.ms(pause);
    }

    /** Blocks to the nearest player who may be a danger: not a teammate or friend, in sight or not. */
    private static double nearest() {
        double best = Double.MAX_VALUE;
        for (Player p : mc.level.players()) {
            if (p == mc.player || !p.isAlive() || p.isSpectator() || p.isCreative() || TriggerBot.spared(p)) continue;
            best = Math.min(best, p.distanceTo(mc.player));
        }
        return best;
    }

    private static boolean potionOnTheWay() {
        return !mc.level.getEntitiesOfClass(ThrownSplashPotion.class, mc.player.getBoundingBox().inflate(8),
                p -> p.getOwner() == mc.player).isEmpty();
    }

    private int apple() {
        int normal = find(s -> s.is(Items.GOLDEN_APPLE));
        return normal >= 0 || !enchanted.get() ? normal : find(s -> s.is(Items.ENCHANTED_GOLDEN_APPLE));
    }

    private static int find(Predicate<ItemStack> item) {
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (!s.isEmpty() && item.test(s) && !mc.player.getCooldowns().isOnCooldown(s)) return i;
        }
        return -1;
    }

    private static boolean goldenHead(ItemStack s) {
        return s.is(Items.PLAYER_HEAD) && s.getHoverName().getString().toLowerCase(Locale.ROOT).contains("golden head");
    }

    private static boolean gives(ItemStack s, Holder<MobEffect> effect) {
        for (MobEffectInstance fx : s.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getAllEffects()) {
            if (fx.is(effect)) return true;
        }
        return false;
    }

    /** Whether a right click where you look would use a block. */
    private static boolean usesBlock() {
        return Crosshair.current() instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && AutoPot.clickable(mc.level.getBlockState(b.getBlockPos()));
    }
}
