package dev.erebus.client.gui.widget;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.gui.Touch;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;

import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Row in a list. Left click selects; right click runs the optional secondary action (toggling a module or HUD
 * element). Rows at least {@link #CARD} units tall are drawn as cards: an icon tile, the bold name with a muted
 * detail after it, and a switch on the right. Shorter rows keep the dense layout, for long lists in editors.
 */
public final class ListRow extends Widget {
    /** At this height a row is drawn as a card instead of a dense line. */
    public static final int CARD = 32;
    /** Height and pitch of a card row. */
    public static final int CARD_HEIGHT = 38;
    public static final int CARD_PITCH = 43;

    private final String label;
    private final BooleanSupplier selected;
    private final BooleanSupplier enabled;
    private final Runnable onSelect;
    private final Runnable onSecondary;
    private Supplier<String> trailing = () -> null;
    private Supplier<String> detail = () -> null;
    private Icon icon = Icon.DOTS;
    private boolean denseIcon;
    private BooleanSupplier favorite;
    private Runnable onFavorite;
    private boolean glided;
    private boolean chevron;

    private IntSupplier[] swatches = new IntSupplier[0];
    private final Anim hover = new Anim(0f, 20f);
    private final Anim knob;
    private String tooltip;
    private Supplier<String> warning = () -> null;

    public ListRow(int x, int y, int w, int h, String label, BooleanSupplier selected, BooleanSupplier enabled,
                   Runnable onSelect, Runnable onSecondary) {
        bounds(x, y, w, h);
        this.label = label;
        this.selected = selected;
        this.enabled = enabled;
        this.onSelect = onSelect;
        this.onSecondary = onSecondary;
        this.knob = new Anim(enabled != null && enabled.getAsBoolean() ? 1f : 0f, 22f);
    }

    /**
     * The selected dense row's highlight is drawn by a {@link Glide} under the list instead (so it can slide between
     * rows). Card rows draw their own selected surface and ignore this.
     */
    public ListRow glided() {
        glided = true;
        return this;
    }

    public ListRow tooltip(String text) {
        this.tooltip = text;
        return this;
    }

    /** Draws a warning sign at the row's right edge and adds this text to its tooltip while it's non-null. */
    public ListRow warning(Supplier<String> warning) {
        this.warning = warning;
        return this;
    }

    /** Dim text drawn at the right edge, such as a keybind or a category name. */
    public ListRow trailing(Supplier<String> trailing) {
        this.trailing = trailing;
        return this;
    }

    /** Dim text drawn after the name in card rows, such as a module's live status. */
    public ListRow detail(Supplier<String> detail) {
        this.detail = detail;
        return this;
    }

    /** Icon of a card row's tile. */
    public ListRow icon(Icon icon) {
        this.icon = icon;
        return this;
    }

    /** Icon of a dense row, drawn in place of its on/off dot and lit while the row is on. */
    public ListRow denseIcon(Icon icon) {
        this.icon = icon;
        this.denseIcon = true;
        return this;
    }

    /** A star that marks the row as a favorite. It shows while it is one, or while the mouse is on the row. */
    public ListRow favorite(BooleanSupplier favorite, Runnable toggle) {
        this.favorite = favorite;
        this.onFavorite = toggle;
        return this;
    }

    /** A chevron at the right edge, for a card that opens something instead of selecting a row. */
    public ListRow chevron() {
        this.chevron = true;
        return this;
    }

    /** Color dots drawn at the right edge instead of the switch (used for theme presets). */
    public ListRow swatches(IntSupplier... colors) {
        this.swatches = colors;
        return this;
    }

    private boolean card() {
        return height >= CARD;
    }

    private int switchX() {
        return right() - 9 - Switch.W;
    }

    private int switchY() {
        return y + (height - Switch.H) / 2;
    }

    private boolean overSwitch(double mx, double my) {
        int more = Touch.size(0, 8);
        return card() && enabled != null && onSecondary != null && mx >= switchX() - more / 2
                && mx < switchX() + Switch.W + more && my >= switchY() - more && my < switchY() + Switch.H + more;
    }

    private static final int STAR = 9;

    private int starX() {
        return (card() && enabled != null && onSecondary != null ? switchX() : right() - 3) - STAR - 6;
    }

    private boolean overStar(double mx, double my) {
        return favorite != null && mx >= starX() - 3 && mx < starX() + STAR + 3 && my >= y && my < y + height;
    }

    /** Draws the star when it has one to draw, and returns where the space left of it ends. */
    private int star(Ui ui, int mx, int my, int rightX) {
        boolean fav = favorite != null && favorite.getAsBoolean();
        if (favorite == null || !fav && !Touch.on() && !contains(mx, my)) return rightX; // a finger never hovers
        boolean hot = overStar(mx, my);
        if (hot) ui.tooltip(favorite, fav ? "Remove from Favorites" : "Add to Favorites");
        ui.icon(fav ? Icon.STAR : Icon.STAR_OUTLINE, starX(), y + (height - STAR) / 2f, STAR,
                fav || hot ? ui.theme.accent2() : Colors.mulAlpha(ui.theme.dim(), 0.7f));
        return starX() - 4;
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        boolean hot = contains(mx, my);
        if (hot) ui.cursor(CursorTypes.POINTING_HAND);
        String warn = warning.get();
        String tip = tooltip == null ? warn : warn == null ? tooltip : tooltip + "  " + warn;
        if (hot && tip != null && !overStar(mx, my)) ui.tooltip(this, tip);
        hover.target(hot ? 1f : 0f);
        float h = hover.update(ui.dt);
        boolean sel = selected.getAsBoolean();
        boolean on = enabled != null && enabled.getAsBoolean();
        if (card()) {
            renderCard(ui, mx, my, h, sel, on, warn);
        } else {
            renderDense(ui, mx, my, h, sel, on, warn);
        }
    }

    private void renderCard(Ui ui, int mx, int my, float h, boolean sel, boolean on, String warn) {
        int r = ui.rowRadius();
        int fill = sel ? ui.theme.selectedSurface()
                : Colors.lerp(ui.theme.surface(), ui.theme.surfaceHover(), Math.min(1f, h));
        ui.round(x, y, width, height, r, fill);
        ui.border(x, y, width, height, r, sel ? ui.theme.selectedBorder()
                : Colors.mulAlpha(ui.theme.surfaceBorder(), 0.65f + 0.35f * h));

        // icon tile
        int ts = Math.min(26, height - 12);
        int tx = x + 7;
        int ty = y + (height - ts) / 2;
        int tile = sel || on ? Colors.withAlpha(ui.theme.accent(), 0x24) : ui.theme.tile();
        ui.round(tx, ty, ts, ts, Math.max(0, r - 1), tile);
        int iconColor = sel || on ? ui.theme.accent() : Colors.mulAlpha(ui.theme.dim(), 0.95f);
        ui.icon(icon, tx + (ts - 12) / 2f, ty + (ts - 12) / 2f, 12, iconColor);

        int left = tx + ts + 9;
        int rightX = right() - 9;
        boolean hasSwitch = enabled != null && onSecondary != null;
        if (hasSwitch) rightX -= Switch.W + 6;
        int chevronX = Integer.MIN_VALUE;
        if (chevron) {
            rightX -= 14;
            chevronX = rightX + 3;
        }
        if (swatches.length > 0) {
            for (int i = swatches.length - 1; i >= 0; i--) {
                ui.round(rightX - 8, y + height / 2 - 4, 8, 8, 4, swatches[i].getAsInt());
                rightX -= 11;
            }
            rightX -= 2;
        }
        rightX = star(ui, mx, my, rightX);
        if (warn != null) {
            rightX -= 14;
            ui.warningSign(rightX + 2, Ui.centerY(y, height), Theme.WARN);
        }
        String tail = trailing.get();
        if (tail != null && !tail.isEmpty()) {
            tail = ui.ellipsize(tail, Math.max(12, Math.min(72, rightX - left - 24)));
            ui.textRight(tail, rightX - 2, Ui.centerY(y, height), Colors.mulAlpha(ui.theme.dim(), 0.9f));
            rightX -= ui.width(tail) + 8;
        }

        int textY = Ui.centerY(y, height);
        int room = Math.max(0, rightX - left);
        if (room > 2) {
            int tw = ui.textBold(ui.ellipsize(label, room), left, textY, ui.theme.text());
            String d = detail.get();
            if (d != null && !d.isBlank()) {
                int detailRoom = rightX - (left + tw) - 8;
                if (detailRoom > 18) ui.text(ui.ellipsize(d, detailRoom), left + tw + 7, textY, Colors.mulAlpha(ui.theme.dim(), 0.9f));
            }
        }

        if (hasSwitch) {
            boolean hotSwitch = overSwitch(mx, my);
            if (hotSwitch) ui.cursor(CursorTypes.POINTING_HAND);
            knob.target(on ? 1f : 0f);
            Switch.draw(ui, switchX(), switchY(), Switch.W, Switch.H, on, knob.update(ui.dt), hotSwitch);
        }
        if (chevronX != Integer.MIN_VALUE) {
            ui.icon(Icon.CHEVRON_RIGHT, chevronX, y + (height - 8) / 2f, 8, Colors.mulAlpha(ui.theme.dim(), 0.8f));
        }
    }

    private void renderDense(Ui ui, int mx, int my, float h, boolean sel, boolean on, String warn) {
        int r = ui.smallRadius();
        if (sel && !glided) {
            ui.round(x, y, width, height, r, ui.theme.selected());
            ui.rect(x, y + 3, 2, height - 6, ui.theme.accent());
        } else if (!sel && h > 0.01f) {
            ui.round(x, y, width, height, r, Colors.mulAlpha(ui.theme.hover(), h));
        }
        int tx = x + 8;
        if (denseIcon) {
            ui.icon(icon, tx - 1, y + (height - 10) / 2f, 10,
                    on ? ui.theme.accent() : Colors.mulAlpha(ui.theme.dim(), 0.6f + 0.3f * h));
            tx += 14;
        } else if (enabled != null) {
            int dot = on ? ui.theme.accent() : ui.theme.track();
            if (on) ui.round(tx - 1, y + height / 2 - 4, 8, 8, 4, Colors.withAlpha(ui.theme.accent(), 0x40));
            ui.round(tx + 1, y + height / 2 - 2, 4, 4, 2, dot);
            tx += 11;
        }
        int textColor = sel || on ? ui.theme.text() : Colors.lerp(ui.theme.dim(), ui.theme.text(), h * 0.6f);
        int rightX = star(ui, mx, my, right() - 6);
        if (swatches.length > 0) {
            for (int i = swatches.length - 1; i >= 0; i--) {
                ui.round(rightX - 8, y + height / 2 - 4, 8, 8, 4, swatches[i].getAsInt());
                rightX -= 11;
            }
        }
        String tail = trailing.get();
        if (tail != null && !tail.isEmpty()) {
            // the chip gives way to the label: it takes what the label leaves, but never less than ~40% of the row
            int room = rightX - tx - 2;
            int max = Math.max(room * 2 / 5, room - ui.width(label) - 8) - 8;
            if (ui.width(tail) > max) tail = ui.ellipsize(tail, Math.max(12, max));
            int tw = ui.width(tail) + 8;
            ui.round(rightX - tw, y + height / 2 - 6, tw, 12, 2, ui.theme.track());
            ui.text(tail, rightX - tw + 4, Ui.centerY(y, height), ui.theme.dim());
            rightX -= tw + 4;
        }
        if (warn != null) {
            rightX -= 14;
            ui.warningSign(rightX, Ui.centerY(y, height), Theme.WARN);
        }
        ui.text(ui.ellipsize(label, rightX - tx - 2), tx, Ui.centerY(y, height), textColor);
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        if (!contains(mx, my)) return false;
        if (button == 0) {
            if (overStar(mx, my)) {
                onFavorite.run();
                return true;
            }
            if (overSwitch(mx, my)) {
                onSecondary.run();
                return true;
            }
            onSelect.run();
            return true;
        }
        if (button == 1 && onSecondary != null) {
            onSecondary.run();
            return true;
        }
        return false;
    }
}
