package dev.erebus.arena.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;

/** Does nothing at all: whoever can't beat this one is broken. */
final class StandStill implements Fighter {
    @Override
    public void begin(FighterRunner runner) {
    }

    @Override
    public void tick(LocalPlayer me, Player foe) {
    }
}
