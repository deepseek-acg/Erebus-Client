package dev.erebus.arena.client;

import dev.erebus.client.input.HeldViewKeys;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;

/**
 * The line every version of the bot has to beat: sword hits by Silent Aura, crystals by Crystal Aura, totems, and feet
 * that only ever walk straight at the opponent. The sword is needed: on flat ground a crystal does next to nothing to a
 * full set of netherite until a hit has them in the air.
 */
final class WalkAtThem implements Fighter {
    private final SwordBack swordBack = new SwordBack();

    @Override
    public void begin(FighterRunner runner) {
        // every switch in Erebus starts off, so these are the ones the guide says to turn on
        runner.on("Silent Aura", "Players", "Ignore bots", "Ignore behind walls", "Limit to items");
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
        // while Silent Aura holds the view, the game reads the keys by that view and not by where the player faces
        float yaw = HeldViewKeys.active(me) ? HeldViewKeys.yaw() : me.getYRot();
        int[] keys = foe == null ? new int[2] : WalkKeys.towards(foe.getX() - me.getX(), foe.getZ() - me.getZ(), yaw);
        Options o = Minecraft.getInstance().options;
        InputSim.setKey(o.keyUp, keys[0] > 0);
        InputSim.setKey(o.keyDown, keys[0] < 0);
        InputSim.setKey(o.keyLeft, keys[1] > 0);
        InputSim.setKey(o.keyRight, keys[1] < 0);
        InputSim.setKey(o.keySprint, keys[0] > 0);
        InputSim.setKey(o.keyJump, me.horizontalCollision && me.onGround());
        boolean free = InputLock.holder() == null && !me.isUsingItem();
        // the key itself, as a player's own press: the modules must not take it for one of theirs
        if (swordBack.tick(free, me.getMainHandItem().is(ItemTags.SWORDS))) InputSim.click(o.keyHotbarSlots[0]);
    }
}
