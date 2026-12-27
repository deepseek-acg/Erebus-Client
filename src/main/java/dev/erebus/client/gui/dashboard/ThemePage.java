package dev.erebus.client.gui.dashboard;

import dev.erebus.client.Erebus;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.ColorButton;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.gui.widget.ListRow;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.SettingsBuilder;
import dev.erebus.client.gui.widget.Slider;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.theme.MenuBackdrop;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.theme.ThemeColor;
import dev.erebus.client.theme.ThemePreset;
import dev.erebus.client.util.Colors;

import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/** Theme editor: pick a preset, then edit colors, shape and effects. Changes apply live. */
public final class ThemePage extends Page {
    public static final String ID = "theme";

    public ThemePage(PageScreen screen) {
        super(screen);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String label() {
        return "Theme";
    }

    @Override
    public void build(Container root, int x, int y, int w, int h) {
        Theme t = Erebus.theme();
        int lx = PageScreen.cardX(x);
        int lw = screen.cardWidth();
        int ry = SettingsBuilder.section(root, "Presets", lx, y + 10, lw);
        for (ThemePreset p : ThemePreset.values()) {
            root.add(new ListRow(lx, ry, lw, ListRow.CARD_HEIGHT, p.label, () -> t.base() == p, null, () -> apply(p), null)
                    .icon(Icon.DROP)
                    .trailing(() -> t.base() == p && t.modified() ? "edited" : null)
                    .swatches(() -> Colors.withAlpha(p.color(ThemeColor.BACKGROUND), 255),
                            () -> p.color(ThemeColor.ACCENT), () -> p.color(ThemeColor.ACCENT_2)));
            ry += ListRow.CARD_PITCH;
        }
        ry += 8;
        screen.paragraph(root, lx, ry, lw,
                "Pick a preset, then adjust anything on the right. Changes apply immediately and save when you close the menu.");

        int paneX = x + screen.listWidth() + 1;
        ScrollPanel pane = screen.listPanel(root, paneX, y + 1, w - screen.listWidth() - 2, h - 2).key("theme");
        int px = paneX + 12;
        int pw = pane.width - 24;
        int py = y + 12;
        py = screen.paneHeader(pane, px, py, pw, "Theme",
                () -> t.base().label + (t.modified() ? " · edited" : ""), null, null);

        py = buildSections(pane, px, py, pw);
        pane.add(new Button(px, py, 140, 18, () -> "Reset to " + t.base().label, Button.Style.SECONDARY,
                () -> apply(t.base())));
    }

    @Override
    public List<Section> sections() {
        return List.of(new Section("Colors", null, this::colors), new Section("Shape", null, this::shape),
                new Section("Effects", "Blur uses Minecraft's Menu Background Blur setting and does nothing when it is "
                        + "set to 0.", this::effects),
                new Section("Menu backdrop", null, this::backdrop));
    }

    private int colors(Container into, int x, int y, int w) {
        Theme t = Erebus.theme();
        for (ThemeColor c : ThemeColor.values()) {
            y = SettingsBuilder.control(into, c.label, x, y, w, (cx, cy, cw, ch) -> new ColorButton(cx, cy, cw, ch,
                    () -> t.get(c), v -> t.set(c, v), screen.roomW(), screen.roomH()));
        }
        return y;
    }

    private int shape(Container into, int x, int y, int w) {
        Theme t = Erebus.theme();
        y = slider(into, x, y, w, "Corner radius", () -> t.radius + "px",
                () -> t.radius / 10.0, f -> {
                    int r = (int) Math.round(f * 10);
                    if (r != t.radius) {
                        t.radius = r;
                        t.markModified();
                    }
                });
        y = slider(into, x, y, w, "Panel opacity", () -> Math.round(t.panelOpacity * 100) + "%",
                () -> (t.panelOpacity - 0.3) / 0.7, f -> {
                    float v = Math.round((0.3f + (float) f * 0.7f) * 20f) / 20f;
                    if (v != t.panelOpacity) {
                        t.panelOpacity = v;
                        t.markModified();
                    }
                });
        return y;
    }

    private int effects(Container into, int x, int y, int w) {
        Theme t = Erebus.theme();
        y = SettingsBuilder.toggle(into, "Drop shadow", x, y, w, () -> t.shadow, v -> {
            t.shadow = v;
            t.markModified();
        });
        y = SettingsBuilder.toggle(into, "Blur game behind menu", x, y, w, () -> t.blur, v -> {
            t.blur = v;
            t.markModified();
        });
        y = SettingsBuilder.toggle(into, "Erebus Sans font", x, y, w, () -> t.customFont, v -> {
            t.customFont = v;
            t.markModified();
            screen.rebuild();
        });
        y = SettingsBuilder.toggle(into, "Text shadow", x, y, w, () -> t.textShadow, v -> {
            t.textShadow = v;
            t.markModified();
        });
        y = SettingsBuilder.toggle(into, "Animations", x, y, w, () -> t.animations, t::setAnimations);
        return y;
    }

    private int backdrop(Container into, int x, int y, int w) {
        Theme t = Erebus.theme();
        MenuBackdrop[] styles = MenuBackdrop.values();
        int columns = w < 170 ? 2 : 3;
        int bw = (w - 4 * (columns - 1)) / columns;
        for (int i = 0; i < styles.length; i++) {
            MenuBackdrop style = styles[i];
            // a preference like Animations, not part of the color preset
            into.add(new Button(x + i % columns * (bw + 4), y + i / columns * 21, bw, 18, style.label,
                    Button.Style.SECONDARY, () -> t.backdrop = style).active(() -> t.backdrop == style));
        }
        y += (styles.length + columns - 1) / columns * 21 + 4;
        y = slider(into, x, y, w, "Backdrop speed", () -> Math.round(t.backdropSpeed * 100) + "%",
                () -> (t.backdropSpeed - 0.25) / 1.75, f -> {
                    float v = Math.round((0.25f + (float) f * 1.75f) * 20f) / 20f;
                    if (v != t.backdropSpeed) {
                        t.backdropSpeed = v;
                    }
                });
        return y;
    }

    /** Puts on a preset. What it doesn't cover, the animations and the font, stays. */
    public static void apply(ThemePreset p) {
        Theme t = Erebus.theme();
        boolean animations = t.animations;
        boolean font = t.customFont;
        t.apply(p);
        t.setAnimations(animations);
        t.customFont = font;
        Notifications.info("Theme", p.label + " applied");
    }

    private int slider(Container into, int x, int y, int w, String label, Supplier<String> value,
                       DoubleSupplier get, DoubleConsumer set) {
        into.add(new Drawable(x, y, w, 12, (ui, self, mx, my) -> {
            ui.text(label, self.x, self.y + 1, ui.theme.text());
            ui.textRight(value.get(), self.right(), self.y + 1, ui.theme.accent());
        }));
        into.add(new Slider(x, y + 12, w, get, set));
        return y + 28;
    }
}
