package dev.erebus.client;

import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import net.minecraft.client.gui.screens.Screen;

/**
 * The Blatant section's rules, kept away from the client and its screens so they can be tested on their own: whether
 * the section is confirmed, which connection that confirmation belongs to, and which module is waiting for the
 * warning. {@link BlatantMode} drives it from the game.
 */
public final class BlatantState {
    private boolean confirmed;
    private Object server;
    private boolean seen;
    private Module waiting;
    private Screen returnTo;

    /** Whether the player confirmed the section on the current server. */
    public boolean confirmed() {
        return confirmed;
    }

    /** The player said yes in the warning. */
    public void confirm() {
        confirmed = true;
    }

    /**
     * A connection other than the last one: clears the confirmation and any pending warning, and turns every enabled
     * Blatant module off without a toast (the player did not switch it off; the server changed). Returns whether the
     * connection changed. The connection is only compared by identity, so any key object works in a test.
     */
    public boolean enter(Object now, Iterable<Module> modules) {
        if (seen && now == server) return false;
        seen = true;
        server = now;
        confirmed = false;
        waiting = null;
        returnTo = null;
        for (Module m : modules) {
            if (m.category == Category.BLATANT && m.isEnabled()) m.setEnabled(false, false);
        }
        return true;
    }

    /** A person tried to turn a module on: remember it and the screen to return to. */
    public void ask(Module module, Screen back) {
        waiting = module;
        returnTo = back;
    }

    /** The module waiting for the warning, or null. */
    public Module waiting() {
        return waiting;
    }

    /** The screen a pending warning returns to, or null. */
    public Screen returnTo() {
        return returnTo;
    }

    /** The warning was opened (or dropped): there is nothing pending any more. */
    public void clearWaiting() {
        waiting = null;
        returnTo = null;
    }
}
