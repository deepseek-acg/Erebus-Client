package dev.erebus.arena.client;

import dev.erebus.client.bot.Meal;
import dev.erebus.client.input.InputLock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** A fighter's golden apples. When to eat one is for the fighter to say. */
final class Meals {
    /** Ticks an apple's regeneration lasts. */
    private static final int HEALS = 100;

    private final Meal meal = new Meal();
    /** When the meal under way began, and how many apples there were. */
    private int beganAt, apples;
    /** When the last apple was eaten. */
    private int eatenAt = Integer.MIN_VALUE / 2;

    /** Blocks to the opponent, and as far as can be while they are out of sight. */
    static double distance(LocalPlayer me, @Nullable Player foe) {
        return foe == null ? Double.MAX_VALUE : foe.distanceTo(me);
    }

    /**
     * Every client tick of the fight.
     *
     * @param nearest blocks to the opponent
     * @param hungry  whether to begin a meal
     */
    void tick(LocalPlayer me, double nearest, boolean hungry) {
        if (meal.busy()) {
            meal.tick(nearest);
            if (!meal.busy()) over(me, nearest);
        } else if (hungry && meal.start()) {
            beganAt = me.tickCount;
            apples = apples(me);
            debug(me, "begins", nearest);
        }
    }

    /** Whether a meal is under way, or something is still to be given back after it. */
    boolean busy() {
        return meal.busy();
    }

    /** Whether the last apple still heals us. The effect alone doesn't tell: a totem gives the same for 45 seconds. */
    boolean healing(LocalPlayer me) {
        return me.tickCount - eatenAt < HEALS;
    }

    /** The match is over or we are dead. */
    void letGo() {
        if (!meal.busy()) return;
        meal.drop();
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null) over(me, Double.NaN);
    }

    private void over(LocalPlayer me, double nearest) {
        boolean eaten = apples(me) < apples;
        if (eaten) eatenAt = me.tickCount;
        debug(me, String.format("over after %d ticks, %s, hands with %s, screen %s", me.tickCount - beganAt,
                eaten ? "eaten" : "broken off", InputLock.holderName(), Minecraft.getInstance().gui.screen()), nearest);
    }

    private static int apples(LocalPlayer me) {
        return me.getInventory().countItem(Items.GOLDEN_APPLE);
    }

    private static void debug(LocalPlayer me, String what, double nearest) {
        if (!FighterRunner.DEBUG) return;
        ArenaClient.LOG.info("arena: meal {}: health {}, absorption {}, they are {} away", what, me.getHealth(),
                me.getAbsorptionAmount(), nearest);
    }
}
