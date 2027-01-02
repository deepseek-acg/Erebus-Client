package dev.erebus.arena.client;

import dev.erebus.arena.client.ResetPlan.Act;
import dev.erebus.client.bot.PearlMoves;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Everything together: {@link WalkAtThem} with a pearl to get close, and when it is low a pearl away and a golden apple
 * ({@link ResetPlan}). While that pearl flies and while it eats it stands still: walking back at them would undo what
 * it left for.
 */
final class ResetFighter implements Fighter {
    private final Arms arms = new Arms();
    /** Only its feet; the arms have to go on when those stand still. */
    private final WalkAtThem walk = new WalkAtThem();
    private final Meals meals = new Meals();
    private final Pearls pearls;
    private Act act = Act.FIGHT;
    /** Why it isn't leaving although it wants to, null when it is or doesn't. Only for the log. */
    private @Nullable String stuck;

    ResetFighter(String name) {
        pearls = new Pearls(name, new PearlMoves.Weights(false, false, true), scene -> act == Act.LEAVE);
    }

    @Override
    public void begin(FighterRunner runner) {
        Arms.modules(runner);
        pearls.begin(runner);
    }

    @Override
    public void tick(LocalPlayer me, Player foe) {
        arms.tick(foe);
        double nearest = Meals.distance(me, foe);
        act = ResetPlan.next(me.getHealth(), me.getAbsorptionAmount(), nearest, meals.healing(me));
        // both borrow the hands, and each would bring the sword back into the other's work
        meals.tick(me, nearest, act == Act.EAT && !pearls.busy());
        pearls.tick(me, foe, !meals.busy());
        if (pearls.flying() || meals.busy()) walk.stand();
        else walk.walk(me, foe);
        if (FighterRunner.DEBUG) debug(me);
    }

    /** Writes when leaving begins to be wanted but not possible, and when that is over. */
    private void debug(LocalPlayer me) {
        String now = act == Act.LEAVE ? pearls.whyNotAway(me) : null;
        if (Objects.equals(now, stuck)) return;
        stuck = now;
        ArenaClient.LOG.info("arena: tick {}, can't leave: {}", me.tickCount, now);
    }

    @Override
    public void letGo() {
        meals.letGo();
        pearls.letGo();
        arms.letGo();
    }

    @Override
    public void end(int match) {
        pearls.end(match);
    }
}
