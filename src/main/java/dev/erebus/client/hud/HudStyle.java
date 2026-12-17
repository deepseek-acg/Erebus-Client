package dev.erebus.client.hud;

import dev.erebus.client.gui.Ui;
import dev.erebus.client.util.Colors;

import java.util.Locale;

/**
 * The shared look of the built-in HUD elements: a dark rounded card lit along its bottom edge in the theme's accent,
 * small uppercase labels in wide tracking with the value at the right, thin bars filled in the theme gradient, and the
 * keycap tiles the Inputs element is built from.
 *
 * <p>Colours come from the live {@link dev.erebus.client.theme.Theme}: the card fill, its glow, the bars, the label and
 * value ink, the hairline around a card and the keycaps. So does the corner radius, capped here so a large theme radius
 * doesn't turn a card into a pill (a square theme keeps square cards). Elements draw through this rather than laying out
 * their own rectangles, so the HUD reads as one family: one corner radius, one glow, one set of label and bar metrics.
 */
public final class HudStyle {
    /** Largest corner radius a card takes, whatever the theme's radius is. */
    public static final int RADIUS = 7;
    /** Padding inside a panel. */
    public static final int PAD = 6;
    /** Space added after every letter of a label. */
    public static final int TRACK = 1;
    /** Height of a {@link #stat} row: its label line plus the bar under it. */
    public static final int STAT_H = 14;
    /** Space between two {@link #stat} rows. */
    public static final int STAT_GAP = 4;

    private HudStyle() {
    }

    /** The corner radius of a HUD card or keycap: the theme's own radius, up to {@link #RADIUS} (5 for a keycap). */
    public static int radius(Ui ui, int cap) {
        return Math.max(0, Math.min(cap, ui.theme.radius));
    }

    /** A dark card with the theme's accent glowing along its bottom edge and a hairline around it. */
    public static void panel(Ui ui, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0) return;
        int r = radius(ui, RADIUS);
        ui.round(x, y, w, h, r, ui.theme.hudBackground());
        // lit from below: a wash of the accent along the bottom of the card, deepest at its edge
        int glow = Math.max(3, Math.min(12, h / 4));
        ui.round(x + 1, y + h - glow - 1, Math.max(1, w - 2), glow, Math.max(1, r - 2),
                Colors.withAlpha(ui.theme.accent(), 0x14));
        ui.round(x + 3, y + h - glow / 2 - 1, Math.max(1, w - 6), Math.max(2, glow / 2), Math.max(1, r - 3),
                Colors.withAlpha(ui.theme.accent2(), 0x10));
        ui.rect(x + r, y + h - 1, Math.max(0, w - r * 2), 1, Colors.withAlpha(ui.theme.accent(), 0x30));
        ui.border(x, y, w, h, r, Colors.mulAlpha(ui.theme.border(), 0.55f));
    }

    /** Small uppercase label with wide tracking, in the muted text colour. Returns the width drawn. */
    public static int label(Ui ui, String text, int x, int y) {
        return label(ui, text, x, y, ui.theme.dim());
    }

    /** Small uppercase label with wide tracking in {@code color}. Returns the width drawn. */
    public static int label(Ui ui, String text, int x, int y, int color) {
        return ui.textSpaced(text.toUpperCase(Locale.ROOT), x, y, color, TRACK);
    }

    /** How wide {@link #label} draws {@code text}. */
    public static int labelWidth(Ui ui, String text) {
        return spacedWidth(ui, text.toUpperCase(Locale.ROOT));
    }

    /** Width of {@code text} with {@link #TRACK} after every letter but the last: the metric every tracked label uses. */
    public static int spacedWidth(Ui ui, String text) {
        int w = 0;
        for (int i = 0; i < text.length(); i++) {
            w += ui.width(String.valueOf(text.charAt(i)));
            if (i < text.length() - 1) w += TRACK;
        }
        return w;
    }

    /** The value at the right end of a row, bold in the bright text colour. Returns its width. */
    public static int value(Ui ui, String text, int right, int y) {
        int w = ui.widthBold(text);
        ui.textBold(text, right - w, y, ui.theme.text());
        return w;
    }

    /** A thin bar: a dim track with a fill across it, in the theme gradient. */
    public static void bar(Ui ui, int x, int y, int w, int h, float fraction) {
        bar(ui, x, y, w, h, fraction, Colors.lerp(ui.theme.accent(), ui.theme.accent2(), 0.35f));
    }

    /** A thin bar in {@code color}, for a reading that has its own meaning (low health, a used-up piece). */
    public static void bar(Ui ui, int x, int y, int w, int h, float fraction, int color) {
        if (w <= 0 || h <= 0) return;
        ui.round(x, y, w, h, h / 2, ui.theme.track());
        float f = Math.max(0f, Math.min(1f, fraction));
        int fw = Math.round(w * f);
        if (fw <= 0) return;
        ui.round(x, y, Math.max(Math.min(w, h), Math.min(w, fw)), h, h / 2, color);
    }

    /**
     * One stat row, the shape the health/food cards use: its label at the left, its value at the right, and a bar
     * under both. {@code y} is the top of the row; the next one goes at {@code y + STAT_H + STAT_GAP}. The bar can take
     * a colour of its own for a reading with its own meaning; the value stays in the text colour, as the cards do.
     */
    public static void stat(Ui ui, int x, int y, int w, String label, String value, float fraction, Integer barColor) {
        label(ui, label, x, y + 1);
        value(ui, value, x + w, y);
        if (barColor == null) bar(ui, x, y + 11, w, 3, fraction);
        else bar(ui, x, y + 11, w, 3, fraction, barColor);
    }

    /** A keycap: a rounded tile that lights up in the accent while the key is held. */
    public static void key(Ui ui, int x, int y, int w, int h, String text, float press) {
        key(ui, x, y, w, h, text, null, press);
    }

    /** A keycap with a second, smaller line under its label (the clicks-per-second under a mouse button). */
    public static void key(Ui ui, int x, int y, int w, int h, String text, String sub, float press) {
        float p = Math.max(0f, Math.min(1f, press));
        int r = radius(ui, 5);
        ui.round(x, y, w, h, r, Colors.lerp(ui.theme.tile(), Colors.withAlpha(ui.theme.accent(), 0xE8), p));
        ui.border(x, y, w, h, r, Colors.lerp(ui.theme.surfaceBorder(), Colors.withAlpha(ui.theme.accent(), 0xD0), p));
        int color = Colors.lerp(ui.theme.text(), ui.theme.onAccent(), p);
        int ty = sub == null ? y + (h - 8) / 2 : y + (h - 16) / 2 + 1;
        ui.text(text, x + (w - ui.width(text)) / 2, ty, color);
        if (sub != null) {
            ui.text(sub, x + (w - ui.width(sub)) / 2, ty + 10, Colors.lerp(ui.theme.dim(), ui.theme.onAccent(), p));
        }
    }
}
