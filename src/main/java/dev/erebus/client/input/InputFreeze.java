package dev.erebus.client.input;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;

/**
 * Keeps the player's own input out of a short run of clicks that it would spoil: a step moves the block out of reach, a
 * turn of the mouse takes the crosshair off it, and the wheel changes what is placed. While a module holds the freeze,
 * the movement, use and attack keys are up, sneak stays the way it was, slot, drop, inventory and chat keys do nothing,
 * and the mouse and its wheel don't move anything.
 *
 * <p>Escape and the modules' own keys still work, so there is always a way out. The module calls {@link #hold} at the
 * start of every tick before its own clicks, and it ends by itself shortly after the last call. On release every key
 * goes back to the way the player is really holding it.
 */
public final class InputFreeze {
    /** A module that stopped calling (an error) can't keep the input for longer than this. */
    static final long LEASE_NANOS = 500_000_000L;

    private static Object owner;
    private static long heldAt;
    private static boolean sneaking;

    private InputFreeze() {
    }

    /** Freezes the player's input for {@code who} for this tick. */
    public static void hold(Object who) {
        Options o = Minecraft.getInstance().options;
        if (owner != who) sneaking = InputSim.sneakKeyDown();
        owner = who;
        heldAt = System.nanoTime();
        for (KeyMapping k : held(o)) InputSim.setKey(k, false);
        InputSim.setKey(o.keyShift, sneaking);
        // presses since the last tick, which the game would act on in this one
        for (KeyMapping k : held(o)) drop(k);
        for (KeyMapping k : o.keyHotbarSlots) drop(k);
        for (KeyMapping k : new KeyMapping[]{o.keyDrop, o.keySwapOffhand, o.keyPickItem, o.keyInventory, o.keyChat,
                o.keyCommand, o.keyFriends, o.keyOtherPlayers, o.keyAdvancements, o.keyQuickActions}) {
            drop(k);
        }
        MouseSim.handShare(who, 0);
    }

    /** Gives every key and the mouse back, as far as {@code who} was the one holding them. */
    public static void release(Object who) {
        if (owner != who) return;
        owner = null;
        MouseSim.handShareOff(who);
        Options o = Minecraft.getInstance().options;
        for (KeyMapping k : held(o)) InputSim.handBack(k);
        InputSim.handBack(o.keyShift);
    }

    /** Whether the player's input is held back right now. */
    public static boolean active() {
        return active(System.nanoTime());
    }

    static boolean active(long now) {
        return owner != null && now - heldAt <= LEASE_NANOS;
    }

    private static KeyMapping[] held(Options o) {
        return new KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyUse, o.keyAttack};
    }

    private static void drop(KeyMapping key) {
        while (key.consumeClick()) {
            // nothing to do with it: taking it off the queue is the point
        }
    }
}
