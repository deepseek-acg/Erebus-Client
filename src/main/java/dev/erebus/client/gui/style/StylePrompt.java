package dev.erebus.client.gui.style;

import dev.erebus.client.Erebus;
import dev.erebus.client.gui.MenuState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;

/** Asks a player who never picked a menu to pick one, when the game has started. */
public final class StylePrompt {
    /** Whether they put it off. It holds until the game closes. */
    private static boolean later;

    private StylePrompt() {
    }

    /** Whether to ask. A menu other than the default one was picked before there was anything to remember that. */
    static boolean wanted(boolean picked, String style, boolean later) {
        return !picked && !later && style.equals(MenuStyle.DEFAULT.label);
    }

    /** Doesn't ask any more until the game is started again. */
    public static void later() {
        later = true;
    }

    /** Opens the picker over the title screen, or in the world for a game that was started right into one. */
    public static void tick(Minecraft mc) {
        if (mc.gui.overlay() != null) return; // still loading
        Screen on = mc.gui.screen();
        if (!(on instanceof TitleScreen) && !(on == null && mc.player != null)) return;
        if (wanted(MenuState.picked(), Erebus.client().menuStyle.get(), later)) {
            mc.gui.setScreen(new StylePickerScreen(on, true));
        }
    }
}
