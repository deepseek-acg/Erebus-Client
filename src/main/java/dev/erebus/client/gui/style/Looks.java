package dev.erebus.client.gui.style;

import dev.erebus.client.Erebus;
import dev.erebus.client.theme.MenuBackdrop;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.theme.ThemeColor;

/** The colors each menu was made with, used while Menu colors is on Own. */
final class Looks {
    static final Theme CLASSIC = look(0xD2131316, 0xFF7C4DD8, 0x30FFFFFF, 0xFFF2F2F2, 0xFFA8A8B0, 0xFF7C4DD8,
            0xFFB08CFF, 0, true);
    static final Theme SLOP = look(0xF00F0A1F, 0xFF1A1233, 0x38A78BFA, 0xFFF5F3FF, 0xFFA69DC7, 0xFF8B5CF6,
            0xFFEC4899, 10, false);
    static final Theme CONSOLE = look(0xEE070B08, 0xFF0D150F, 0xFF2C4A33, 0xFFBDEBC4, 0xFF5F8F69, 0xFF4BE37A,
            0xFFF2C14E, 0, true);
    /** The screen that asks which menu you want. */
    static final Theme PICKER = look(0xF61D1D20, 0xFF26262A, 0x2EFFFFFF, 0xFFF1F1F3, 0xFF8E8E97, 0xFF4F8EF7,
            0xFF7FB0FF, 8, false);

    private Looks() {
    }

    private static Theme look(int background, int header, int border, int text, int dim, int accent, int accent2,
                              int radius, boolean square) {
        Theme t = new Theme();
        t.set(ThemeColor.BACKGROUND, background);
        t.set(ThemeColor.HEADER, header);
        t.set(ThemeColor.BORDER, border);
        t.set(ThemeColor.TEXT, text);
        t.set(ThemeColor.TEXT_DIM, dim);
        t.set(ThemeColor.ACCENT, accent);
        t.set(ThemeColor.ACCENT_2, accent2);
        t.radius = radius;
        t.square = square;
        t.shadow = true;
        t.blur = false;
        t.backdrop = MenuBackdrop.NONE;
        // Theme's constructor applies a preset, which sets the global animation switch: put the player's own back
        t.setAnimations(Erebus.theme().animations);
        t.setModified(false);
        return t;
    }
}
