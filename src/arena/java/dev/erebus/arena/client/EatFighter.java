package dev.erebus.arena.client;

import dev.erebus.client.bot.MealPlan;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;

/** {@link WalkAtThem} in everything, and a golden apple whenever it is hurt and the opponent is far enough away. */
final class EatFighter implements Fighter {
    private final WalkAtThem walk = new WalkAtThem();
    private final Meals meals = new Meals();

    @Override
    public void begin(FighterRunner runner) {
        walk.begin(runner);
    }

    @Override
    public void tick(LocalPlayer me, Player foe) {
        walk.tick(me, foe);
        double nearest = Meals.distance(me, foe);
        meals.tick(me, nearest, MealPlan.eat(me.getHealth(), MealPlan.HEALTH, nearest, MealPlan.ROOM,
                me.hasEffect(MobEffects.REGENERATION)));
    }

    @Override
    public void letGo() {
        meals.letGo();
        walk.letGo();
    }
}
