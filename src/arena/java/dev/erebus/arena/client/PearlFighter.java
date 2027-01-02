package dev.erebus.arena.client;

import dev.erebus.client.bot.PearlMoves;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.function.Predicate;

/** {@link WalkAtThem} in everything, and {@link Pearls}. So the matches show what the pearls alone are worth. */
final class PearlFighter implements Fighter {
    private final WalkAtThem walk = new WalkAtThem();
    private final Pearls pearls;

    PearlFighter(String name, PearlMoves.Weights weights) {
        this(name, weights, scene -> false);
    }

    /** @param leave when to get away; that goes before every other reason */
    PearlFighter(String name, PearlMoves.Weights weights, Predicate<PearlMoves.Scene> leave) {
        pearls = new Pearls(name, weights, leave);
    }

    @Override
    public void begin(FighterRunner runner) {
        walk.begin(runner);
        pearls.begin(runner);
    }

    @Override
    public void tick(LocalPlayer me, Player foe) {
        walk.tick(me, foe);
        pearls.tick(me, foe, true);
    }

    @Override
    public void letGo() {
        pearls.letGo();
        walk.letGo();
    }

    @Override
    public void end(int match) {
        pearls.end(match);
    }
}
