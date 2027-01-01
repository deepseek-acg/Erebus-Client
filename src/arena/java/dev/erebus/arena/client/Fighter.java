package dev.erebus.arena.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;

/** One way to play a match. A new one is made for every match, so nothing is carried over. */
interface Fighter {
    /** The match starts: switch on and set up the modules it uses. Everything is off and at its defaults before. */
    void begin(FighterRunner runner);

    /** Every client tick of the fight, before the game moves the player. {@code foe} is null while out of sight. */
    void tick(LocalPlayer me, Player foe);

    /**
     * Every walking key is about to be given back, because the match is over or we are dead; while dead, on every tick.
     * Whoever watches the keys has to stop first.
     */
    default void letGo() {
    }

    /** The match is over, after {@link #letGo}. */
    default void end(int match) {
    }
}
