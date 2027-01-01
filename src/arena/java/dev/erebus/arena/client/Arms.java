package dev.erebus.arena.client;

import dev.erebus.client.bot.Look;
import net.minecraft.world.entity.player.Player;

/**
 * Everything {@link WalkAtThem} and {@link OwnFeet} have in common, which is all but the feet: the modules that aim,
 * hit and keep it alive, and the {@link Look} that turns round when nothing else does.
 */
final class Arms {
    private final Look look = new Look();

    /** Switches the modules on. */
    static void modules(FighterRunner runner) {
        // every switch in Erebus starts off, so these are the ones the guide says to turn on
        runner.on("Aim Assist", "Weapons only", "Sticky target", "Pause while eating", "Ignore bots");
        runner.set("Aim Assist", "FOV", 180.0); // as far to the side as it goes
        runner.on("Trigger Bot", "Weapon only", "Ignore bots");
        runner.on("Crystal Aura", "Anti suicide", "Require weapon", "Wait for your hit", "Anti weakness",
                "Crystal optimizer", "Wait out hurt time", "Swap back");
        runner.on("Auto Totem", "Swap back");
        runner.on("Anti D-Tap", "Keep it stocked", "Only when they aim at it", "Take over");
        runner.set("Crystal Aura", "Activation", "Always");
        runner.set("Crystal Aura", "Place obsidian", "When needed");
    }

    /** Every tick of the fight, also with a screen open: that is when the camera has to be let go of. */
    void tick(Player foe) {
        look.tick(foe);
    }

    /** The match is over or we are dead. */
    void letGo() {
        look.release();
    }
}
