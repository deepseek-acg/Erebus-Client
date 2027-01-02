package dev.erebus.arena.client;

import dev.erebus.client.bot.Meal;
import dev.erebus.client.bot.MealPlan;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;

/** {@link WalkAtThem} in everything, and a golden apple whenever it is hurt and the opponent is far enough away. */
final class EatFighter implements Fighter {
    private final WalkAtThem walk = new WalkAtThem();
    private final Meal meal = new Meal();

    @Override
    public void begin(FighterRunner runner) {
        walk.begin(runner);
    }

    @Override
    public void tick(LocalPlayer me, Player foe) {
        walk.tick(me, foe);
        double nearest = foe == null ? Double.MAX_VALUE : foe.distanceTo(me);
        if (meal.busy()) {
            meal.tick(nearest);
            if (!meal.busy()) debug(me, "over", nearest);
        } else if (MealPlan.eat(me.getHealth(), MealPlan.HEALTH, nearest, MealPlan.ROOM,
                me.hasEffect(MobEffects.REGENERATION)) && meal.start()) {
            debug(me, "begins", nearest);
        }
    }

    private static void debug(LocalPlayer me, String what, double nearest) {
        if (!FighterRunner.DEBUG) return;
        ArenaClient.LOG.info("arena: meal {}: health {}, absorption {}, they are {} away", what, me.getHealth(),
                me.getAbsorptionAmount(), nearest);
    }

    @Override
    public void letGo() {
        meal.drop();
        walk.letGo();
    }
}
