package dev.erebus.client;

import dev.erebus.client.gui.BlatantConfirmScreen;
import dev.erebus.client.module.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * The safety catch around the Blatant section.
 *
 * <p>Blatant modules are open cheats: they make no attempt to look like a person playing. Turning one on first shows a
 * warning that names the module and asks the player to confirm, every time the section has not been confirmed yet.
 * The confirmation and every Blatant module belong to one server: when the connection changes (a new server, another
 * world, or leaving to the title screen), this turns every Blatant module off and the next one has to be confirmed
 * again. Nothing blatant is ever saved as on in the config, so a fresh start and a new server always begin with the
 * whole section off. The rules themselves live in {@link BlatantState}.
 */
public final class BlatantMode {
    private static final BlatantState STATE = new BlatantState();

    private BlatantMode() {
    }

    /** The section's rules, for the client and the tests. */
    static BlatantState state() {
        return STATE;
    }

    public static boolean confirmed() {
        return STATE.confirmed();
    }

    /** The short warning at the top of the Blatant panel in the dropdown menu. */
    public static String panelNote() {
        return "Open cheats: turn them on only on servers with no anticheat. Entering a new server turns every Blatant module off.";
    }

    /** The warning shown at the top of the Blatant page in the dashboard. */
    public static String warning() {
        String base = "Blatant modules are open cheats: they make it obvious that you are cheating, and a server with an "
                + "anticheat or rules against cheats will punish you. Use them only on servers that allow them and have "
                + "no anticheat.";
        if (confirmed()) {
            return base + " Confirmed for this server. Entering a new server turns every Blatant module off.";
        }
        return base + " Turning one on asks you to confirm first, and entering a new server turns every Blatant module off.";
    }

    /**
     * A person tried to turn a Blatant module on without the section confirmed: the warning opens at the start of the
     * next tick, over whatever screen they were on. Asking from a keybind or a dashboard click lands in the same place.
     */
    public static void requestConfirm(Module module) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || module == null) return;
        STATE.ask(module, mc.gui.screen());
    }

    /** The player confirmed in the warning: arm the section for this server, turn the module on and go back. */
    public static void confirm(Module module, Screen back) {
        STATE.confirm();
        // turn it on before the screen comes back, so the dashboard it returns to already shows it on
        if (module != null && !module.isEnabled()) module.setEnabled(true);
        show(back);
    }

    /** The player said no in the warning: the section stays off and the screen they came from returns. */
    public static void cancel(Screen back) {
        show(back);
    }

    /**
     * Runs at the start of every client tick, before macros and modules. A new connection clears the confirmation and
     * turns every enabled Blatant module off (see {@link BlatantState#enter}). A pending confirmation then opens its
     * warning if the player is still on the screen they asked from.
     */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        STATE.enter(mc.getConnection(), Erebus.modules().all());
        Module m = STATE.waiting();
        if (m == null) return;
        Screen back = STATE.returnTo();
        STATE.clearWaiting();
        // the player closed the screen before the tick: ask again when they next try to turn one on
        if (m.isEnabled() || mc.gui.screen() != back) return;
        mc.gui.setScreen(new BlatantConfirmScreen(m, back));
    }

    /** Null-safe screen switch for the dialog's two answers (there is always a client in game, but not in tests). */
    private static void show(Screen screen) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) mc.gui.setScreen(screen);
    }
}
