package dev.erebus.client.input;

import java.util.HashSet;
import java.util.Set;
import java.util.function.IntPredicate;

/**
 * "Only while holding" keys as switches: with Tap to hold on, one tap counts as holding the key and the next tap as
 * letting go, so a thumb on a touchscreen is free again.
 */
final class TapHold {
    private final Set<Integer> held = new HashSet<>();

    /** Whether {@code key} is tapped on. */
    boolean held(int key) {
        return held.contains(key);
    }

    /** One tap of a hold key. Returns whether it is held from now on. */
    boolean tap(int key) {
        if (held.remove(key)) return false;
        held.add(key);
        return true;
    }

    /** Lets go of the keys nothing uses anymore: the module was turned off or its key changed. */
    void keep(IntPredicate used) {
        held.removeIf(k -> !used.test(k));
    }

    /** Lets go of every key. */
    void clear() {
        held.clear();
    }
}
