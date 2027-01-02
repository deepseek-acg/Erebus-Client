package dev.erebus.client.input;

import net.minecraft.client.KeyMapping;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Puts a key binding down or up for a module and gives it back the way the player had it. That is not the same thing
 * for every player: with one of the game's toggle options on (Toggle Sneak, Use Item on Toggle), the binding ignores
 * {@code setDown(false)} and every {@code setDown(true)} flips it, so a module that only calls {@code setDown} leaves
 * the player sneaking after its last throw. And no finger rests on a toggled key, so "is it held" says nothing about
 * whether the player wants it on. This sets the state asked for in either mode, and remembers what a toggle was.
 */
final class KeyHold {
    /** For each toggled key a module changed, whether the player had it on. */
    private final Map<KeyMapping, Boolean> before = new IdentityHashMap<>();

    private final BiConsumer<KeyMapping, Boolean> asked;

    /** @param asked told of every key somebody sets, before it happens and also when it changes nothing */
    KeyHold(BiConsumer<KeyMapping, Boolean> asked) {
        this.asked = asked;
    }

    /** Puts {@code key} down or up; {@code toggles} = the game's toggle option is on for it. */
    void set(KeyMapping key, boolean toggles, boolean down) {
        asked.accept(key, down);
        if (toggles) before.putIfAbsent(key, key.isDown());
        else before.remove(key);
        put(key, down);
        if (toggles && before.get(key) == down) before.remove(key); // back where it was: nothing left to give back
    }

    /** Gives {@code key} back: to the finger that may be {@code held} on it, or to what the toggle was. */
    void handBack(KeyMapping key, boolean toggles, boolean held) {
        boolean down = wanted(key, toggles, held);
        before.remove(key);
        put(key, down);
    }

    /** Whether the player has {@code key} on, whatever a module is doing with it. */
    boolean wanted(KeyMapping key, boolean toggles, boolean held) {
        return toggles ? before.getOrDefault(key, key.isDown()) : held;
    }

    private static void put(KeyMapping key, boolean down) {
        if (key.isDown() == down) return;
        key.setDown(down);
        if (key.isDown() != down) key.setDown(!down); // a toggle lets go only by being pressed again
    }
}
