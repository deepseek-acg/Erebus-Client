package dev.erebus.client.input;

import java.util.HashMap;
import java.util.Map;
import java.util.function.IntPredicate;

/**
 * Which buttons or keys the player holds, for one device. The window system is asked first, as it always was. On a
 * phone there is no real keyboard or mouse behind it: a launcher makes the presses up from its on-screen buttons, and
 * whether it also answers "is this held" is up to the launcher. So the presses the game was sent are followed as well,
 * and they count once the window system has proven blind: a button was down for {@link #PATIENCE} ticks and it never
 * said so. One right answer from it and it is believed for good, so nothing changes on a computer.
 */
final class HeldKeys {
    /** Ticks a button has to be down unseen before the window system is no longer believed. */
    static final int PATIENCE = 3;

    enum Trust { UNKNOWN, SYSTEM, PRESSES }

    /** Buttons that went down and not up again, with the ticks each has been down. */
    private final Map<Integer, Integer> down = new HashMap<>();
    private Trust trust = Trust.UNKNOWN;

    /** The game was sent a press or a release by the player (not by a module). */
    void sent(int code, boolean press) {
        if (press) down.putIfAbsent(code, 0);
        else down.remove(code);
    }

    /** Once a tick: compares what was sent with what the window system says. */
    void tick(IntPredicate system) {
        if (trust == Trust.SYSTEM) return;
        for (Map.Entry<Integer, Integer> e : down.entrySet()) {
            if (system.test(e.getKey())) {
                trust = Trust.SYSTEM;
                return;
            }
            e.setValue(e.getValue() + 1);
            if (e.getValue() >= PATIENCE) trust = Trust.PRESSES;
        }
    }

    /** Whether the player holds {@code code}, given what the window system says about it. */
    boolean held(int code, boolean system) {
        return system || trust == Trust.PRESSES && down.containsKey(code);
    }

    /** Whether the game was sent a press of {@code code} and no release yet. */
    boolean pressed(int code) {
        return down.containsKey(code);
    }

    /** The window lost the focus: a release from now on may never be sent. */
    void clear() {
        down.clear();
    }

    Trust trust() {
        return trust;
    }
}
