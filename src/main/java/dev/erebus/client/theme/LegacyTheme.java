package dev.erebus.client.theme;

import dev.erebus.client.Erebus;

/**
 * The theme the dashboard draws its legacy side with: the same Erebus identity (violet light, an amber ember) aged
 * into the look of the clients it comes from. Square corners, hard bevelled borders, a warm off-white that reads like
 * old chat text, a visible metal frame around every panel, and no modern motion in the background.
 *
 * <p>It is not a preset and cannot be edited: the legacy side is meant to look the same for everyone, and the Theme
 * page (which belongs to the modern side) is not part of it. The user's own theme is untouched and comes back with the
 * modern side.
 */
public final class LegacyTheme {
    /** The one instance: widgets only read it, so one is enough. */
    private static final Theme THEME = build();

    private LegacyTheme() {
    }

    public static Theme get() {
        return THEME;
    }

    private static Theme build() {
        Theme t = new Theme();
        t.set(ThemeColor.BACKGROUND, 0xF7090810);  // near-black ink with a violet cast
        t.set(ThemeColor.HEADER, 0xFA171120);       // aged chrome a shade lighter
        t.set(ThemeColor.BORDER, 0xFF4C3E69);       // a frame you can see, not a hairline
        t.set(ThemeColor.TEXT, 0xFFEDE6D6);         // warm off-white, like old chat text
        t.set(ThemeColor.TEXT_DIM, 0xFF9187A6);
        t.set(ThemeColor.ACCENT, 0xFFB49BFF);       // Erebus violet, a little desaturated
        t.set(ThemeColor.ACCENT_2, 0xFFFFC15E);     // the ember, turned amber
        t.set(ThemeColor.HUD_BACKGROUND, 0x66000000);
        t.radius = 0;                               // hard corners
        t.square = true;                            // and hard, square controls: switches and sliders too
        t.shadow = false;                           // a flat, hard-offset frame instead of a soft shadow
        t.blur = false;
        t.panelOpacity = 1f;
        t.textShadow = true;                        // the drop shadow every old client's text had
        t.backdrop = MenuBackdrop.NONE;             // the side draws its own grid and soft vignette
        // Theme's constructor applies a preset, which sets the global animation switch: put the player's own back
        t.setAnimations(Erebus.theme().animations);
        t.setModified(false);
        return t;
    }
}
