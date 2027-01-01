package dev.erebus.arena.client;

import dev.erebus.client.input.InputSim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * The line every version of the bot has to beat: sword hits by Aim Assist and Trigger Bot, crystals by Crystal Aura,
 * totems, and feet that only ever walk straight at the opponent. The sword is needed: on flat ground a crystal does
 * next to nothing to a full set of netherite until a hit has them in the air.
 */
final class WalkAtThem implements Fighter {
    @Override
    public void begin(FighterRunner runner) {
        modules(runner);
    }

    /** Everything but the feet: what aims, hits and keeps it alive. */
    static void modules(FighterRunner runner) {
        // every switch in Erebus starts off, so these are the ones the guide says to turn on
        runner.on("Aim Assist", "Weapons only", "Sticky target", "Pause while eating", "Ignore bots");
        runner.set("Aim Assist", "FOV", 180.0); // nobody else turns this fighter round when they end up behind it
        runner.on("Trigger Bot", "Weapon only", "Ignore bots");
        runner.on("Crystal Aura", "Anti suicide", "Require weapon", "Wait for your hit", "Anti weakness",
                "Crystal optimizer", "Wait out hurt time", "Swap back");
        runner.on("Auto Totem", "Swap back");
        runner.on("Anti D-Tap", "Keep it stocked", "Only when they aim at it", "Take over");
        runner.set("Crystal Aura", "Activation", "Always");
        runner.set("Crystal Aura", "Place obsidian", "When needed");
    }

    @Override
    public void tick(LocalPlayer me, Player foe) {
        // a hand in the inventory is off the movement keys
        if (Minecraft.getInstance().gui.screen() != null) return;
        if (foe == null) {
            stand();
            return;
        }
        hold(WalkKeys.towards(foe.getX() - me.getX(), foe.getZ() - me.getZ(), me.getYRot()),
                me.horizontalCollision && me.onGround());
    }

    /** Lets go of the keys that walk. */
    void stand() {
        hold(new int[2], false);
    }

    private static void hold(int[] keys, boolean jump) {
        Options o = Minecraft.getInstance().options;
        InputSim.setKey(o.keyUp, keys[0] > 0);
        InputSim.setKey(o.keyDown, keys[0] < 0);
        InputSim.setKey(o.keyLeft, keys[1] > 0);
        InputSim.setKey(o.keyRight, keys[1] < 0);
        InputSim.setKey(o.keySprint, keys[0] > 0);
        InputSim.setKey(o.keyJump, jump);
    }
}
