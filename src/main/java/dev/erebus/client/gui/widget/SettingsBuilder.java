package dev.erebus.client.gui.widget;

import dev.erebus.client.gui.Touch;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ColorSetting;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.setting.LayoutSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.setting.Setting;
import dev.erebus.client.setting.TextSetting;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Turns a list of {@link Setting}s into labeled editing rows. */
public final class SettingsBuilder {
    private static final int CONTROL_W = 96;
    /** The field a very fine number is typed in. */
    private static final int FINE_W = 46;
    /** Narrower than this, a control goes under its name instead of beside it. */
    private static final int BESIDE = 170;

    private SettingsBuilder() {
    }

    /** The height of a plain row. */
    public static int rowHeight() {
        return Touch.size(20, 25);
    }

    private static int controlHeight() {
        return Touch.size(16, 19);
    }

    /**
     * Adds rows for {@code settings} to {@code into}, starting at {@code y}.
     *
     * @param relayout called after a change that can show or hide other settings
     * @return the y coordinate below the last row
     */
    public static int build(Container into, List<? extends Setting<?>> settings, int x, int y, int w,
                            int designW, int designH, Runnable relayout) {
        String group = null;
        boolean first = true;
        for (Setting<?> s : settings) {
            if (!s.isVisible()) continue;
            if (s.group != null && !s.group.equals(group)) {
                y = section(into, s.group, x, first ? y : y + 8, w);
                group = s.group;
            }
            first = false;
            y = row(into, s, x, y, w, designW, designH, relayout);
        }
        return y;
    }

    /** True if the first visible setting has no group, so the caller should title the list itself. */
    public static boolean startsUngrouped(List<? extends Setting<?>> settings) {
        for (Setting<?> s : settings) {
            if (s.isVisible()) return s.group == null;
        }
        return false;
    }

    public static int row(Container into, Setting<?> s, int x, int y, int w, int designW, int designH, Runnable relayout) {
        int cx = x + w - CONTROL_W;
        if (s instanceof NumberSetting n && n.isFine()) {
            // finer than the slider can be dragged to: the value is a field to type in
            into.add(label(x, y + 1, w - FINE_W - 4, s, () -> n.unit().trim()));
            TextField typed = new TextField(x + w - FINE_W, y - 1, FINE_W, 14, n.text(), "0", 9)
                    .filter(c -> Character.isDigit(c) || c == '.')
                    .onChange(t -> {
                        try {
                            n.set(Double.parseDouble(t));
                        } catch (NumberFormatException unfinished) {
                            // an empty field or a lone dot on the way to a number: the last value stays
                        }
                    });
            into.add(typed);
            into.add(new Slider(x, y + 15, w, n::fraction, f -> {
                n.setFraction(f);
                typed.setText(n.text());
            }));
            return y + 31;
        }
        if (s instanceof NumberSetting n) {
            into.add(label(x, y + 3, w, s, n::format));
            into.add(new Slider(x, y + 15, w, n::fraction, f -> n.setFraction(f)));
            return y + 31;
        }
        if (s instanceof RangeSetting r) {
            into.add(label(x, y + 3, w, s, r::format));
            into.add(new RangeSlider(x, y + 15, w, r::lowFraction, r::highFraction,
                    r::setLowFraction, r::setHighFraction));
            return y + 31;
        }
        if (s instanceof LayoutSetting l) return layout(into, l, x, y, w, relayout);
        boolean under = w < BESIDE && !(s instanceof BoolSetting);
        int sw = w < BESIDE ? Touch.size(20, 26) : Switch.W, sh = w < BESIDE ? Touch.size(11, 14) : Switch.H;
        int beside = s instanceof BoolSetting && w < BESIDE ? sw : CONTROL_W;
        into.add(label(x, y, under ? w : w - beside - 6, s, null));
        int cw = CONTROL_W;
        if (under) {
            y += rowHeight() - 5;
            cx = x;
            cw = w;
        }
        if (s instanceof BoolSetting b) {
            into.add(new Switch(x + w - sw, y + (rowHeight() - sh) / 2 - 1, sw, sh, b::get, v -> {
                b.set(v);
                relayout.run();
            }));
        } else if (s instanceof ModeSetting m) {
            into.add(new CycleButton(cx, y + 1, cw, controlHeight(), m::get, dir -> {
                m.cycle(dir);
                relayout.run();
            }));
        } else if (s instanceof ColorSetting c) {
            into.add(new ColorButton(cx, y + 1, cw, controlHeight(), c::get, c::set, designW, designH));
        } else if (s instanceof TextSetting t) {
            into.add(new TextField(cx, y + 1, cw, controlHeight(), t.get(), t.name, t.maxLength).onChange(t::set));
        } else if (s instanceof KeybindSetting k) {
            into.add(new KeybindButton(cx, y + 1, cw, controlHeight(), k, k::get, k::set));
        }
        return y + rowHeight() + (under ? 1 : 0);
    }

    /** A saved inventory: the items where they go, with the buttons to fill and empty it underneath. */
    private static int layout(Container into, LayoutSetting l, int x, int y, int w, Runnable relayout) {
        into.add(label(x, y + 3, w, l, () -> l.get().isEmpty() ? "empty" : ""));
        LayoutGrid grid = new LayoutGrid(x, y + 16, w, l);
        into.add(grid);
        y = grid.bottom() + 4;
        boolean empty = l.chosen().isEmpty();
        int bw = Math.min(CONTROL_W, (w - 4) / 2);
        String label = empty ? "Save" : "Save over";
        Button save = new Button(x, y, bw, controlHeight(), label, Button.Style.SECONDARY, () -> {
            if (l.capture()) relayout.run();
        });
        into.add(save.tooltip("Saves the inventory you have now. You need to be in a world."));
        if (!empty) {
            into.add(new Button(x + bw + 4, y, bw, controlHeight(), "Clear", Button.Style.GHOST, () -> {
                l.reset();
                relayout.run();
            }));
        }
        return y + controlHeight() + 6;
    }

    private static Drawable label(int x, int y, int w, Setting<?> s, java.util.function.Supplier<String> value) {
        return new Drawable(x, y, w, value == null ? rowHeight() : 12, (ui, self, mx, my) -> {
            int ty = Ui.centerY(self.y, value == null ? rowHeight() : 10) + (value == null ? -1 : 0);
            String shown = value == null ? null : value.get();
            int room = shown == null ? 0 : ui.width(shown) + 8; // ranges are long: keep the name clear of the value
            String name = ui.ellipsize(s.name, self.width - room);
            int tw = ui.text(name, self.x, ty, ui.theme.text());
            if (shown != null) ui.textRight(shown, self.right(), ty, ui.theme.accent());
            if (!s.description.isBlank() && mx >= self.x && mx < self.x + tw + 4 && my >= self.y && my < self.bottom()) {
                ui.tooltip(s, s.description);
            }
        });
    }

    /** Makes a control that fills the given place. */
    public interface Control {
        Widget at(int x, int y, int w, int h);
    }

    /** A row for something that isn't a {@link Setting}: its name, with the control beside or under it. */
    public static int control(Container into, String name, int x, int y, int w, Control make) {
        boolean under = w < BESIDE;
        name(into, name, x, y, under ? w : w - CONTROL_W - 6);
        if (under) y += rowHeight() - 5;
        into.add(make.at(under ? x : x + w - CONTROL_W, y + 1, under ? w : CONTROL_W, controlHeight()));
        return y + rowHeight() + (under ? 1 : 0);
    }

    /** A switch for something that isn't a {@link Setting}. */
    public static int toggle(Container into, String name, int x, int y, int w, BooleanSupplier get,
                             Consumer<Boolean> set) {
        int sw = w < BESIDE ? Touch.size(20, 26) : Switch.W, sh = w < BESIDE ? Touch.size(11, 14) : Switch.H;
        name(into, name, x, y, w - sw - 6);
        into.add(new Switch(x + w - sw, y + (rowHeight() - sh) / 2 - 1, sw, sh, get, set));
        return y + rowHeight();
    }

    private static void name(Container into, String name, int x, int y, int w) {
        into.add(new Drawable(x, y, w, rowHeight(), (ui, self, mx, my) ->
                ui.text(ui.ellipsize(name, self.width), self.x, Ui.centerY(self.y, rowHeight()) - 1, ui.theme.text())));
    }

    /** Uppercase, letterspaced section label with a hairline divider underneath. */
    public static int section(Container into, String title, int x, int y, int w) {
        into.add(new Drawable(x, y, w, 14, (ui, self, mx, my) -> {
            // letterspacing adds a pixel after every letter: leave room for it too
            String shown = ui.ellipsize(title.toUpperCase(java.util.Locale.ROOT), self.width - title.length());
            ui.textSpaced(shown, self.x, self.y + 1,
                    dev.erebus.client.util.Colors.mulAlpha(ui.theme.dim(), 0.85f), 1);
            ui.rect(self.x, self.y + 12, self.width, 1, dev.erebus.client.util.Colors.mulAlpha(ui.theme.divider(), 0.6f));
        }));
        return y + 18;
    }
}
