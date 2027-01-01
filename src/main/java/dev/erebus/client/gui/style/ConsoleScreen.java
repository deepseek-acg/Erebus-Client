package dev.erebus.client.gui.style;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.Erebus;
import dev.erebus.client.gui.MenuState;
import dev.erebus.client.gui.Touch;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.SettingsBuilder;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.module.Module;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.render.font.Text;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.setting.Setting;
import dev.erebus.client.util.Colors;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Console: a screen of text in fixed-width letters, made for the keyboard. Modules are lines with a checkbox, their
 * settings a tree under them, and a prompt at the bottom filters the list. The mouse works too.
 */
final class ConsoleScreen extends StyleScreen {
    /** The width of a letter, and where a module's description and a setting's value start, in letters. */
    private static final int CELL = 6, ABOUT = 32, VALUE = 34, BAR = 16;

    private int x0, y0, w, h;
    /** The line the keyboard is on, and the key it is known by while lines come and go. */
    private int cursor;
    private String cursorKey;
    private final List<Line> lines = new ArrayList<>();
    private ScrollPanel list;
    /** Whether the cursor was moved by a key, so the list scrolls to it. */
    private boolean moved;

    ConsoleScreen() {
        super(MenuStyle.CONSOLE, Looks.CONSOLE);
    }

    @Override
    protected int minW() {
        return page != null ? PAGE_W + 40 : 560;
    }

    @Override
    protected int minH() {
        return page != null ? PAGE_H + 60 : 330;
    }

    /** In any colors: only the game's letters are as good as fixed-width. */
    @Override
    protected Text.Face face() {
        return Text.Face.GAME;
    }

    @Override
    protected boolean alwaysTyping() {
        return true;
    }

    private static int row() {
        return Touch.size(12, 21);
    }

    @Override
    protected void build() {
        w = Math.min(areaW - 28, 820);
        h = Math.min(areaH - 24, 500);
        x0 = (areaW - w) / 2;
        y0 = (areaH - h) / 2;
        lines.clear();
        List<Section> all = new ArrayList<>(sections());
        all.add(more());
        Section s = picked(all);
        tabs(all, s);
        if (page != null) {
            addPage(root, page, x0 + 8, y0 + 36, w - 16, h - 54);
            return;
        }
        list = root.add(new ScrollPanel(x0 + 6, y0 + 38, w - 12, h - 38 - 36));
        list.key = "console:" + (searching() ? "search" : s.id());
        list.paddingBottom = 2;
        int y = list.y;
        if (!searching() && note(s) != null) {
            for (String part : wrap("! " + note(s), (list.width - 16) / CELL)) {
                list.add(new Spot(list.x, y, list.width, 11, (ui, at, hover) ->
                        mono(ui, part, at.x + 6, at.y + 1, ui.theme.accent2())));
                y += 11;
            }
            y += 4;
        }
        for (Tile t : searching() ? found() : s.tiles()) y = lines(t, y);
        if (lines.isEmpty()) {
            list.add(new Spot(list.x, y, list.width, 12, (ui, at, hover) ->
                    mono(ui, "no match: " + search, at.x + 6, at.y + 2, ui.theme.dim())));
        }
        keepCursor();
        root.add(searchField(x0 + 8 + 8 * CELL + 4, y0 + h - 32, w - 24 - 8 * CELL, 14, "type to filter")
                .noBackground());
        if (!isPreview() && ui.focused() == null) ui.focus(searchField);
    }

    /** Puts the cursor back on the line it was on, or near it when that is gone. */
    private void keepCursor() {
        for (int i = 0; i < lines.size(); i++) if (lines.get(i).key.equals(cursorKey)) cursor = i;
        cursor = Math.clamp(cursor, 0, Math.max(0, lines.size() - 1));
        cursorKey = lines.isEmpty() ? null : lines.get(cursor).key;
        if (moved && !lines.isEmpty()) list.ensureVisible(lines.get(cursor).y, lines.get(cursor).height);
        moved = false;
    }

    private void tabs(List<Section> all, Section open) {
        int x = x0 + 8;
        for (Section s : all) {
            String label = slug(s.label());
            int tw = (label.length() + 2) * CELL;
            if (x + tw > x0 + w - 8) break;
            root.add(new Spot(x, y0 + 20, tw, 12, (ui, at, hover) -> {
                boolean on = s.id().equals(open.id()) && !searching() && page == null;
                if (on) ui.rect(at.x, at.y, at.width, at.height, ui.theme.accent());
                mono(ui, label, at.x + CELL, at.y + 2, on ? ui.theme.onAccent()
                        : Colors.lerp(ui.theme.dim(), ui.theme.text(), hover));
            }).click(() -> pick(s.id())));
            x += tw;
        }
    }

    private static String slug(String label) {
        return label.toLowerCase(Locale.ROOT).replace(' ', '_');
    }

    /** A module's line, with its settings under it while they are open. Returns the y below. */
    private int lines(Tile t, int y) {
        y = add(new ModuleLine(t, y));
        Module m = t.module();
        if (m == null || !expanded(t.id())) return y;
        List<Setting<?>> shown = new ArrayList<>(m.settings().stream().filter(Setting::isVisible).toList());
        shown.add(m.keybind);
        if (m.shownWarning() != null) {
            for (String part : wrap("! " + m.shownWarning(), (list.width - 60) / CELL)) {
                list.add(new Spot(list.x, y, list.width, 11, (ui, at, hover) -> {
                    mono(ui, "   |", at.x + 6, at.y + 1, ui.theme.dim());
                    mono(ui, part, at.x + 6 + 6 * CELL, at.y + 1, ui.theme.accent2());
                }));
                y += 11;
            }
        }
        for (Module.Action a : m.actions()) {
            list.add(new Button(list.x + 6 + 6 * CELL, y + 1, 180, 15, a.label(), Button.Style.SECONDARY, () -> {
                onClose();
                a.run().run();
            }));
            y += 18;
        }
        for (int i = 0; i < shown.size(); i++) {
            Setting<?> s = shown.get(i);
            String branch = i == shown.size() - 1 ? "   `- " : "   |- ";
            boolean typed = s instanceof NumberSetting n && n.isFine();
            if (s instanceof BoolSetting || s instanceof ModeSetting || s instanceof RangeSetting
                    || s instanceof NumberSetting && !typed) {
                y = add(new SettingLine(t.id(), s, branch, y));
            } else {
                // text, colors, keys and numbers that are typed in have their usual fields
                int at = list.x + 6 + branch.length() * CELL, top = y;
                list.add(new Spot(list.x, y, 6 + branch.length() * CELL, 20, (ui, spot, hover) ->
                        mono(ui, branch, spot.x + 6, top + 5, ui.theme.dim())));
                y = SettingsBuilder.row(list, s, at, y, (VALUE - branch.length()) * CELL + 96, areaW, areaH,
                        this::rebuild);
            }
        }
        return y + 3;
    }

    private int add(Line line) {
        lines.add(line);
        list.add(line);
        return line.bottom();
    }

    private static List<String> wrap(String text, int letters) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (!line.isEmpty() && line.length() + 1 + word.length() > letters) {
                out.add(line.toString());
                line.setLength(0);
            }
            if (!line.isEmpty()) line.append(' ');
            line.append(word);
        }
        out.add(line.toString());
        return out;
    }

    /** Text with every letter in a cell of its own, so lines stand in columns in any font. */
    private static void mono(Ui ui, String s, int x, int y, int color) {
        int run = 0;
        for (int i = 0; i <= s.length(); i++) {
            // letters that are as wide as a cell anyway are drawn together
            boolean wide = i < s.length() && Text.width(s.substring(i, i + 1)) == CELL;
            if (wide) continue;
            if (i > run) ui.text(s.substring(run, i), x + run * CELL, y, color);
            if (i < s.length() && s.charAt(i) != ' ') {
                String letter = s.substring(i, i + 1);
                ui.text(letter, x + i * CELL + (CELL - Text.width(letter)) / 2, y, color);
            }
            run = i + 1;
        }
    }

    private static String cut(String s, int letters) {
        return s.length() <= letters ? s : s.substring(0, Math.max(0, letters - 2)) + "..";
    }

    // ------------------------------------------------------------------ lines

    /** A line the cursor can be on. */
    private abstract class Line extends Widget {
        final String key;

        Line(String key, int y) {
            this.key = key;
            bounds(list.x, y, list.width, row());
        }

        /** What Enter does, and the arrows to the sides. */
        abstract void enter();

        abstract void side(int by);

        boolean current() {
            return key.equals(cursorKey);
        }

        void mark(Ui ui, int mx, int my) {
            boolean hot = contains(mx, my);
            if (hot) ui.cursor(CursorTypes.POINTING_HAND);
            if (current()) {
                ui.rect(x, y, width, height, Colors.withAlpha(ui.theme.accent(), 0x30));
                mono(ui, ">", x + 1, text(), ui.theme.accent());
            } else if (hot) {
                ui.rect(x, y, width, height, Colors.withAlpha(ui.theme.accent(), 0x14));
            }
        }

        int text() {
            return y + (height - 8) / 2;
        }

        void here() {
            cursor = lines.indexOf(this);
            cursorKey = key;
        }
    }

    private final class ModuleLine extends Line {
        private final Tile tile;

        ModuleLine(Tile tile, int y) {
            super(tile.id(), y);
            this.tile = tile;
        }

        @Override
        void enter() {
            press(tile, 0);
        }

        @Override
        void side(int by) {
            if (tile.module() != null && expanded(key) != by > 0) expand(key);
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            mark(ui, mx, my);
            boolean on = tile.on().getAsBoolean(), module = tile.module() != null;
            int left = x + 6 + CELL, ty = text();
            String box = module || tile.id().equals("legacy") ? on ? "[x]" : "[ ]" : " ->";
            mono(ui, box, left, ty, on ? ui.theme.accent() : ui.theme.dim());
            String name = slug(tile.label()) + (module && MenuState.favorite(key) ? " *" : "");
            mono(ui, cut(name, ABOUT - 6), left + 4 * CELL, ty, on ? ui.theme.accent() : ui.theme.text());
            int room = (right() - left) / CELL - ABOUT - 1;
            if (tile.tip() != null && room > 8) {
                mono(ui, cut(tile.tip(), room), left + ABOUT * CELL, ty, Colors.mulAlpha(ui.theme.dim(), 0.9f));
                if (contains(mx, my) && tile.tip().length() > room) ui.tooltip(key, tile.tip());
            }
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (!contains(mx, my)) return false;
            here();
            if (button == 1 && tile.module() != null) {
                click();
                expand(key);
                return true;
            }
            return press(tile, button);
        }
    }

    /** A setting written out: a checkbox, a word to step through, or a bar. */
    private final class SettingLine extends Line {
        private final Setting<?> setting;
        private final String branch;
        private boolean low;

        SettingLine(String module, Setting<?> setting, String branch, int y) {
            super(module + "/" + setting.id, y);
            this.setting = setting;
            this.branch = branch;
        }

        private int valueX() {
            return x + 6 + VALUE * CELL;
        }

        private int barX() {
            return valueX() + CELL;
        }

        @Override
        void enter() {
            change(1);
        }

        @Override
        void side(int by) {
            change(by);
        }

        private void change(int by) {
            switch (setting) {
                case BoolSetting b -> b.toggle();
                case ModeSetting m -> m.cycle(by);
                case NumberSetting n -> n.set(n.chosen() + by * n.step);
                case RangeSetting r -> {
                    // both ends move along
                    double step = r.step * by;
                    if (r.low() + step < r.min || r.high() + step > r.max) return;
                    r.set(new RangeSetting.Range(r.low() + step, r.high() + step));
                }
                default -> {
                    return;
                }
            }
            rebuild();
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            mark(ui, mx, my);
            if (contains(mx, my)) ui.tooltip(key, setting.description);
            int ty = text(), left = x + 6;
            mono(ui, branch, left, ty, ui.theme.dim());
            String name = cut(slug(setting.name), VALUE - branch.length() - 2);
            mono(ui, name, left + branch.length() * CELL, ty, ui.theme.text());
            StringBuilder dots = new StringBuilder();
            for (int i = branch.length() + name.length() + 1; i < VALUE - 1; i++) dots.append('.');
            mono(ui, dots.toString(), left + (branch.length() + name.length() + 1) * CELL, ty,
                    Colors.mulAlpha(ui.theme.dim(), 0.45f));
            int vx = valueX();
            switch (setting) {
                case BoolSetting b -> mono(ui, b.chosen() ? "[x]" : "[ ]", vx, ty,
                        b.chosen() ? ui.theme.accent() : ui.theme.dim());
                case ModeSetting m -> mono(ui, "<" + m.chosen() + ">", vx, ty, ui.theme.accent2());
                case NumberSetting n -> bar(ui, 0, n.fraction(), n.format(), ty);
                case RangeSetting r -> bar(ui, r.lowFraction(), r.highFraction(), r.format(), ty);
                default -> {
                }
            }
        }

        private void bar(Ui ui, double from, double to, String value, int ty) {
            int a = (int) Math.round(from * BAR), b = Math.max(a + 1, (int) Math.round(to * BAR));
            mono(ui, "[", valueX(), ty, ui.theme.dim());
            mono(ui, "-".repeat(BAR), barX(), ty, Colors.mulAlpha(ui.theme.dim(), 0.5f));
            for (int i = a; i < Math.min(b, BAR); i++) {
                ui.rect(barX() + i * CELL, ty, CELL - 1, 7, ui.theme.accent());
            }
            mono(ui, "]", barX() + BAR * CELL, ty, ui.theme.dim());
            mono(ui, value, barX() + (BAR + 2) * CELL, ty, ui.theme.accent2());
        }

        private boolean onBar(double mx) {
            return (setting instanceof NumberSetting || setting instanceof RangeSetting) && mx >= barX() - 3
                    && mx <= barX() + BAR * CELL + 3;
        }

        @Override
        public boolean drags(double mx, double my, boolean sideways) {
            return sideways && contains(mx, my) && onBar(mx);
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (!contains(mx, my) || button > 1) return false;
            here();
            if (setting instanceof NumberSetting || setting instanceof RangeSetting) {
                if (button != 0 || !onBar(mx)) return true;
                double f = fraction(mx);
                // the nearer end of a range moves
                low = setting instanceof RangeSetting r
                        && Math.abs(f - r.lowFraction()) < Math.abs(f - r.highFraction());
                ui.capture(this);
                mouseDragged(ui, mx, my, button);
            } else {
                click();
                change(button == 0 ? 1 : -1);
            }
            return true;
        }

        private double fraction(double mx) {
            return Math.clamp((mx - barX()) / (BAR * CELL), 0, 1);
        }

        @Override
        public void mouseDragged(Ui ui, double mx, double my, int button) {
            if (setting instanceof NumberSetting n) n.setFraction(fraction(mx));
            if (setting instanceof RangeSetting r) {
                if (low) r.setLowFraction(fraction(mx));
                else r.setHighFraction(fraction(mx));
            }
        }
    }

    // ------------------------------------------------------------------ frame and keys

    @Override
    protected void renderFrame(Ui ui, int mx, int my) {
        ui.rect(x0, y0, w, h, ui.theme.background());
        Render2D.outline(ui.g, x0, y0, w, h, ui.fade(ui.theme.border()));
        ui.rect(x0 + 1, y0 + 1, w - 2, 15, ui.theme.header());
        mono(ui, "erebus " + Erebus.VERSION, x0 + 8, y0 + 5, ui.theme.accent());
        String state = modulesOn() + " of " + modules() + " on" + (legacy() ? " | 1.8" : "");
        mono(ui, state, x0 + w - 8 - state.length() * CELL, y0 + 5, ui.theme.dim());
        ui.rect(x0 + 1, y0 + 34, w - 2, 1, ui.theme.border());
        if (page != null) {
            mono(ui, "esc back", x0 + 8, y0 + h - 13, ui.theme.dim());
            return;
        }
        ui.rect(x0 + 1, y0 + h - 36, w - 2, 1, ui.theme.border());
        mono(ui, "erebus>", x0 + 8, y0 + h - 29, ui.theme.accent());
        mono(ui, cut("up/down move   enter switch   right/left open, change   tab next list   esc close",
                (w - 16) / CELL), x0 + 8, y0 + h - 13, Colors.mulAlpha(ui.theme.dim(), 0.9f));
    }

    @Override
    protected void searched() {
        cursor = 0;
        cursorKey = null;
    }

    @Override
    protected void pick(String id) {
        cursor = 0;
        cursorKey = null;
        super.pick(id);
    }

    /** A module's settings open under its line. */
    @Override
    protected void open(Module m) {
        if (m != null && !expanded(m.name)) expand(m.name);
    }

    @Override
    protected boolean back() {
        if (page == null && search.isEmpty() && !lines.isEmpty()) {
            // out of a module's settings first
            String module = lines.get(cursor).key;
            int slash = module.indexOf('/');
            if (slash > 0) {
                cursorKey = module.substring(0, slash);
                expand(cursorKey);
                return true;
            }
        }
        return super.back();
    }

    /** After a press on a line the keyboard goes on with the list, not with a field that was open. */
    @Override
    protected boolean onPress(MouseButtonEvent event, boolean doubleClick) {
        boolean done = super.onPress(event, doubleClick);
        if (ui.focused() == null && searchField != null && ui.popover() == null) ui.focus(searchField);
        return done;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        boolean list = page == null && ui.popover() == null && (ui.focused() == null || ui.focused() == searchField);
        if (list && !lines.isEmpty() && navigate(event.key(), event.hasShiftDown())) return true;
        return super.keyPressed(event);
    }

    private boolean navigate(int key, boolean shift) {
        Line at = lines.get(cursor);
        switch (key) {
            case InputConstants.KEY_UP -> move(-1);
            case InputConstants.KEY_DOWN -> move(1);
            case InputConstants.KEY_PAGEUP -> move(-12);
            case InputConstants.KEY_PAGEDOWN -> move(12);
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> at.enter();
            case InputConstants.KEY_RIGHT -> at.side(1);
            case InputConstants.KEY_LEFT -> at.side(-1);
            case InputConstants.KEY_TAB -> {
                List<Section> all = new ArrayList<>(sections());
                all.add(more());
                String id = picked(all).id();
                int now = all.indexOf(all.stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow());
                pick(all.get(step(now, shift ? -1 : 1, all.size())).id());
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private void move(int by) {
        cursor = step(cursor, by, lines.size());
        cursorKey = lines.get(cursor).key;
        list.ensureVisible(lines.get(cursor).y, lines.get(cursor).height);
    }

    @Override
    protected void pose() {
        super.pose();
        cursor = 3;
    }
}
