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
    private final Arms arms = new Arms();

    @Override
    public void begin(FighterRunner runner) {
        Arms.modules(runner);
    }

    @Override
    public void tick(LocalPlayer me, Player foe) {
        arms.tick(foe);
        walk(me, foe);
    }

    @Override
    public void letGo() {
        arms.letGo();
    }

    /** Only the feet. */
    void walk(LocalPlayer me, Player foe) {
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
