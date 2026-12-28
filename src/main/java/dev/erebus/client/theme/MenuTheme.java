package dev.erebus.client.theme;

import dev.erebus.client.Erebus;

/**
 * The dropdown menu's own look: flat dark gray panels, light gray text and one green accent. It is used while Menu
 * colors is on Classic, so the menu looks the same for everyone; the player's theme still colors the HUD and the rest.
 */
public final class MenuTheme {
    /** The one instance: widgets only read it, so one is enough. */
    private static final Theme THEME = build();

    private MenuTheme() {
    }

    public static Theme get() {
        return THEME;
    }

    private static Theme build() {
        Theme t = new Theme();
        t.set(ThemeColor.BACKGROUND, 0xFF1A191A);
        t.set(ThemeColor.HEADER, 0xFF141414);
        t.set(ThemeColor.BORDER, 0x14FFFFFF);
        t.set(ThemeColor.TEXT, 0xFFD1D1D1);
        t.set(ThemeColor.TEXT_DIM, 0xFFA3A3A3);
        t.set(ThemeColor.ACCENT, 0xFF058669);
        t.set(ThemeColor.ACCENT_2, 0xFF058669);
        t.radius = 3;
        t.shadow = true;
        t.blur = false;
        t.backdrop = MenuBackdrop.NONE;
        // Theme's constructor applies a preset, which sets the global animation switch: put the player's own back
        t.setAnimations(Erebus.theme().animations);
        t.setModified(false);
        return t;
    }
}
