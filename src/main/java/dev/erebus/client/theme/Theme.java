package dev.erebus.client.theme;

import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;

import java.util.EnumMap;
import java.util.Map;

/**
 * The live, editable theme. Every widget reads colors from here each frame, so edits apply
 * immediately. Raw colors are user-editable; derived colors (hover, selection, ...) are computed.
 */
public final class Theme {
    public static final int GOOD = 0xFF5FD38A;
    public static final int WARN = 0xFFF0C24B;
    public static final int BAD = 0xFFFF5C6C;

    private final Map<ThemeColor, Integer> colors = new EnumMap<>(ThemeColor.class);
    private ThemePreset base = ThemePreset.VOID;
    private boolean modified;

    public int radius;
    public float panelOpacity = 1f;
    public boolean shadow = true;
    public boolean blur;
    public boolean textShadow;
    public boolean animations = true;
    /**
     * Drawn with hard, square widgets whatever the colours say. Only the legacy side's fixed theme sets it; it is not a
     * user theme option and is never saved, so a modern preset with 0 corner radius keeps its rounded controls.
     */
    public boolean square;
    /**
     * A light theme (dark text on a pale background): the translucent tracks and inputs are tinted dark instead of
     * light, or they would vanish into the background. Not saved: only built-in screens set it (the Macro Editor's
     * ELI5 mode).
     */
    public boolean light;
    /** Use Erebus Sans instead of Minecraft's font. */
    public boolean customFont = true;
    /** Animated backdrop drawn behind the dashboard. */
    public MenuBackdrop backdrop = MenuBackdrop.FLOW;
    /** Playback speed of the backdrop. */
    public float backdropSpeed = 1f;

    public Theme() {
        apply(ThemePreset.VOID);
    }

    /** The client's own theme as a fresh install has it: the first preset's colors with every effect off. */
    public static Theme plain() {
        Theme t = new Theme();
        t.shadow = t.blur = t.textShadow = t.customFont = false;
        t.backdrop = MenuBackdrop.NONE;
        t.setAnimations(false);
        return t;
    }

    public void apply(ThemePreset preset) {
        for (ThemeColor c : ThemeColor.values()) colors.put(c, preset.color(c));
        radius = preset.radius;
        shadow = preset.shadow;
        blur = preset.blur;
        panelOpacity = 1f;
        textShadow = false;
        square = false;
        base = preset;
        modified = false;
        Anim.Animations.set(animations);
    }

    public int get(ThemeColor c) {
        return colors.get(c);
    }

    public void set(ThemeColor c, int argb) {
        if (colors.get(c) != argb) {
            colors.put(c, argb);
            modified = true;
        }
    }

    public ThemePreset base() {
        return base;
    }

    public void setBase(ThemePreset base) {
        this.base = base;
    }

    public boolean modified() {
        return modified;
    }

    public void markModified() {
        modified = true;
    }

    public void setModified(boolean modified) {
        this.modified = modified;
    }

    public void setAnimations(boolean on) {
        animations = on;
        Anim.Animations.set(on);
    }

    // ---- resolved colors ----

    public int background() {
        return Colors.mulAlpha(get(ThemeColor.BACKGROUND), panelOpacity);
    }

    public int header() {
        return Colors.mulAlpha(get(ThemeColor.HEADER), panelOpacity);
    }

    public int border() {
        return get(ThemeColor.BORDER);
    }

    public int text() {
        return get(ThemeColor.TEXT);
    }

    public int dim() {
        return get(ThemeColor.TEXT_DIM);
    }

    public int accent() {
        return get(ThemeColor.ACCENT);
    }

    public int accent2() {
        return get(ThemeColor.ACCENT_2);
    }

    public int hudBackground() {
        return get(ThemeColor.HUD_BACKGROUND);
    }

    /** Background for hovered rows. */
    public int hover() {
        return Colors.withAlpha(accent(), 0x1C);
    }

    /** Background for selected / active rows. */
    public int selected() {
        return Colors.withAlpha(accent(), 0x2E);
    }

    /**
     * Whether the window background is light enough that translucent white overlays would disappear into it: a light
     * built-in theme (the macro editor's ELI5 mode), or a dark preset whose background color the player made pale.
     */
    public boolean onLight() {
        return light || Colors.luminance(get(ThemeColor.BACKGROUND)) > 0.6f;
    }

    /** Background of tracks, inputs and secondary buttons. */
    public int track() {
        return onLight() ? 0x16000000 : 0x22FFFFFF;
    }

    /** Recessed background for text inputs. */
    public int inset() {
        return onLight() ? 0xFFFFFFFF : 0x59000000;
    }

    /**
     * Lifted surface of a card or list row: barely lighter than the window, so a screen reads as flat panels
     * floating on one another rather than as a single glowing slab.
     */
    public int surface() {
        return onLight() ? 0x0F000000 : 0x0DFFFFFF;
    }

    /** Surface of a card or row under the mouse. */
    public int surfaceHover() {
        return onLight() ? 0x1B000000 : 0x17FFFFFF;
    }

    /** Hairline outline of a card or list row. */
    public int surfaceBorder() {
        return onLight() ? 0x28000000 : 0x18FFFFFF;
    }

    /** Background of the small icon tile at the start of a row. */
    public int tile() {
        return onLight() ? 0x14000000 : 0x12FFFFFF;
    }

    /** Surface of the selected row or card: a wash of the accent over the ordinary surface. */
    public int selectedSurface() {
        return Colors.withAlpha(accent(), 0x28);
    }

    /** Outline of the selected row or card. */
    public int selectedBorder() {
        return Colors.withAlpha(accent(), 0x80);
    }

    /** Text drawn on top of the accent color. */
    public int onAccent() {
        return Colors.contrastText(accent());
    }

    public int divider() {
        return Colors.mulAlpha(border(), 0.8f);
    }

    /** Gradient color at position t (0..1) between accent and accent 2. */
    public int gradient(float t) {
        return Colors.lerp(accent(), accent2(), t);
    }
}
