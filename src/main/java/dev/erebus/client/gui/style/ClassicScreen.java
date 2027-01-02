package dev.erebus.client.gui.style;

import dev.erebus.client.gui.MenuState;
import dev.erebus.client.gui.Touch;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.Switch;
import dev.erebus.client.gui.widget.TextBlock;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.ModuleGroup;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.render.font.Text;
import dev.erebus.client.util.Colors;

import java.util.ArrayList;
import java.util.List;

/**
 * Classic: every category is a narrow window of its own, all of them open side by side, with a bar of tabs on top for
 * everything else. A module's settings open in a window in the middle of the screen.
 */
final class ClassicScreen extends StyleScreen {
    private static final int COLUMN = 104, GAP = 5, EDGE = 8, HEAD = 15, TABS = 16, TOP = EDGE + TABS + 8;
    private static final int SETTINGS_W = 300;
    private static final String MENU = "classic";
    /** The windows from back to front, until the game closes. */
    private static final List<String> ORDER = new ArrayList<>();

    ClassicScreen() {
        super(MenuStyle.CLASSIC, Looks.CLASSIC);
    }

    @Override
    protected int minW() {
        return 8 * (COLUMN + GAP) - GAP + 2 * EDGE;
    }

    @Override
    protected int minH() {
        return 400;
    }

    private static int row() {
        return Touch.size(13, 21);
    }

    @Override
    protected void build() {
        tabs();
        if (page != null) {
            window(entry(page).label(), Math.min(areaW - 2 * EDGE, 640), Math.min(areaH - TOP - 30, 390), (into, at) ->
                    addPage(into, page, at.x, at.y + HEAD, at.width, at.height - HEAD));
        } else {
            columns();
            if (opened != null) settings(opened);
        }
        int w = 170, x = (areaW - w) / 2, y = areaH - 23;
        root.add(new Spot(x, y, w, 18, (ui, at, h) -> {
            ui.rect(at.x, at.y, at.width, at.height, Colors.withAlpha(ui.theme.background(), 0xF4));
            ui.rect(at.x, at.y - 1, at.width, 1, ui.theme.accent());
        }));
        root.add(searchField(x + 1, y + 1, w - 2, 16, "Search modules").noBackground());
    }

    /** The bar on top: back to the modules, and a tab for everything that isn't one. */
    private void tabs() {
        List<Tile> tabs = new ArrayList<>();
        tabs.add(new Tile("modules", "Modules", null, Icon.GRID, () -> page == null, () -> page(null), null));
        tabs.addAll(more().tiles());
        if (MenuState.moved(MENU)) {
            tabs.add(new Tile("tidy", "Tidy", "Puts every window you moved back in its place.", Icon.RESET,
                    () -> false, () -> {
                        MenuState.tidy(MENU);
                        rebuild();
                    }, null));
        }
        int[] widths = tabs.stream().mapToInt(t -> Text.width(t.label()) + 12).toArray();
        int all = 0;
        for (int w : widths) all += w;
        int x = (areaW - all) / 2;
        int from = x;
        root.add(new Spot(from, EDGE, all, TABS, (ui, at, h) -> {
            ui.rect(at.x, at.y, at.width, at.height, ui.theme.background());
            ui.rect(at.x, at.bottom(), at.width, 1, ui.theme.accent());
        }));
        for (int i = 0; i < widths.length; i++) {
            Tile t = tabs.get(i);
            root.add(new Spot(x, EDGE, widths[i], TABS, (ui, at, h) -> {
                boolean on = t.on().getAsBoolean();
                if (on) ui.rect(at.x, at.y, at.width, at.height, ui.theme.accent());
                else ui.rect(at.x, at.y, at.width, at.height, Colors.withAlpha(ui.theme.accent(), Math.round(70 * h)));
                ui.textCentered(t.label(), at.x + at.width / 2, Ui.centerY(at.y, at.height),
                        on ? ui.theme.onAccent() : Colors.lerp(ui.theme.dim(), ui.theme.text(), h));
            }).press(b -> press(t, b)).tip(t.tip()));
            x += widths[i];
        }
    }

    private void columns() {
        Frames frames = root.add(new Frames(areaW, areaH, ORDER, this::rebuild));
        List<Section> all = sections();
        int perRow = Math.max(1, (areaW - 2 * EDGE + GAP) / (COLUMN + GAP));
        int shown = Math.min(perRow, all.size());
        int left = (areaW - shown * (COLUMN + GAP) + GAP) / 2;
        List<Tile> hits = searching() ? found() : null;
        for (int i = 0; i < all.size(); i++) {
            Section s = all.get(i);
            List<Tile> tiles = hits == null ? s.tiles()
                    : s.tiles().stream().filter(t -> hits.stream().anyMatch(f -> f.id().equals(t.id()))).toList();
            // one more than fit next to each other: the last ones lie over the lower half of the first ones
            int x = left + i % perRow * (COLUMN + GAP), y = TOP + i / perRow * (areaH - TOP) / 2;
            frames.add(new Column(frames, s, tiles, x, y));
        }
        frames.sort();
    }

    /** One category's window. A right-click on its title folds it. */
    private final class Column extends Frames.Frame {
        private final Section section;
        private final ScrollPanel list;

        Column(Frames frames, Section s, List<Tile> tiles, int x, int y) {
            frames.super(MENU + ":" + s.id(), x, y, COLUMN, HEAD, HEAD);
            section = s;
            list = add(new ScrollPanel(this.x, this.y + HEAD, COLUMN, 0));
            list.key = id;
            list.paddingBottom = 2;
            list.bleed = 1;
            boolean folded = MenuState.folded(id) && !searching();
            list.visible = !folded;
            if (folded) return;
            int at = this.y + HEAD + 2;
            if (note(s) != null && !tiles.isEmpty()) {
                TextBlock warn = list.add(new TextBlock(this.x + 5, at + 2, COLUMN - 10, note(s), TextBlock.Tone.DIM));
                at = warn.bottom() + 5;
            }
            ModuleGroup under = null;
            boolean grouped = !s.id().equals(FAVORITES)
                    && s.tiles().stream().map(t -> t.module().listGroup()).distinct().count() > 1;
            for (Tile t : tiles) {
                ModuleGroup group = t.module().listGroup();
                if (grouped && group != null && group != under) {
                    under = group;
                    list.add(new Spot(this.x, at, COLUMN, 12, (ui, spot, h) -> {
                        ui.textCentered(ui.ellipsize(group.label, COLUMN - 12), spot.x + COLUMN / 2, spot.y + 2,
                                Colors.mulAlpha(ui.theme.accent2(), 0.9f));
                        ui.rect(spot.x + 4, spot.bottom() - 1, COLUMN - 8, 1, ui.theme.divider());
                    }));
                    at += 13;
                }
                list.add(row(t, this.x, at));
                at += ClassicScreen.row();
            }
            int room = areaH - 30 - list.y;
            list.height = Math.clamp(at + 2 - list.y, 0, Math.max(ClassicScreen.row() * 3, room));
            height = HEAD + list.height;
        }

        private Spot row(Tile t, int x, int y) {
            return new Spot(x, y, COLUMN, ClassicScreen.row(), (ui, at, h) -> {
                boolean on = t.on().getAsBoolean();
                int accent = ui.theme.accent();
                if (on) {
                    Render2D.gradientH(ui.g, at.x, at.y, at.width, at.height,
                            ui.fade(Colors.withAlpha(accent, 0x78)), ui.fade(Colors.withAlpha(accent, 0x20)));
                    ui.rect(at.x, at.y, 2, at.height, ui.theme.accent2());
                }
                ui.rect(at.x, at.y, at.width, at.height, Colors.withAlpha(0xFFFFFF, Math.round(0x1C * h)));
                int right = at.right() - 5;
                if (MenuState.favorite(t.id())) {
                    right -= 7;
                    ui.icon(Icon.STAR, right, at.y + (at.height - 6) / 2f, 6, ui.theme.accent2());
                }
                ui.text(ui.ellipsize(t.label(), right - at.x - 9), at.x + 7, Ui.centerY(at.y, at.height),
                        on ? ui.theme.text() : Colors.lerp(ui.theme.dim(), ui.theme.text(), h));
            }).press(b -> press(t, b)).tip(t.tip());
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            if (ui.theme.shadow) Render2D.shadow(ui.g, x, y, width, height, 0, 4, ui.fade(0x80000000));
            ui.rect(x, y + HEAD, width, height - HEAD, ui.theme.background());
            ui.rect(x, y, width, HEAD, ui.theme.accent());
            int w = ui.widthBold(section.label()) + 13, left = x + (width - w) / 2;
            ui.icon(section.icon(), left, y + (HEAD - 9) / 2f, 9, ui.theme.onAccent());
            ui.textBold(section.label(), left + 13, Ui.centerY(y, HEAD), ui.theme.onAccent());
            super.render(ui, mx, my);
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (button != 1 || !onHead(mx, my)) return super.mouseClicked(ui, mx, my, button);
            MenuState.toggleFolded(id);
            rebuild();
            return true;
        }
    }

    private interface Filling {
        void fill(Container into, Container at);
    }

    /** A window in the middle of the screen with a title, over everything else. */
    private Container window(String title, int w, int h, Filling filling) {
        int x = (areaW - w) / 2, y = Math.max(TOP, (areaH - h) / 2);
        Container window = root.add(new Container() {
            @Override
            public void render(Ui ui, int mx, int my) {
                if (ui.theme.shadow) Render2D.shadow(ui.g, this.x, this.y, width, height, 0, 8, ui.fade(0xB0000000));
                ui.rect(this.x, this.y + HEAD, width, height - HEAD,
                        Colors.withAlpha(ui.theme.background(), 0xF4));
                ui.rect(this.x, this.y, width, HEAD, ui.theme.accent());
                ui.textBold(title, this.x + (width - ui.widthBold(title)) / 2, Ui.centerY(this.y, HEAD),
                        ui.theme.onAccent());
                super.render(ui, mx, my);
            }

            @Override
            public boolean mouseClicked(Ui ui, double mx, double my, int button) {
                return super.mouseClicked(ui, mx, my, button) || contains(mx, my);
            }
        });
        window.bounds(x, y, w, h);
        filling.fill(window, window);
        window.add(new Spot(x + w - HEAD, y, HEAD, HEAD, (ui, at, hover) -> ui.icon(Icon.CLOSE, at.x + 4, at.y + 4, 7,
                Colors.mulAlpha(ui.theme.onAccent(), 0.7f + 0.3f * hover))).click(this::back));
        return window;
    }

    private void settings(Module m) {
        // a press anywhere else closes it
        root.add(new Spot(0, TOP, areaW, areaH - TOP, (ui, at, h) ->
                ui.rect(0, 0, areaW, areaH, 0x70000000)).press(b -> {
                    open(null);
                    return true;
                }));
        ScrollPanel body = new ScrollPanel(0, 0, 0, 0);
        int room = areaH - TOP - 40, x = (areaW - SETTINGS_W) / 2;
        // laid out at the top first, to learn how tall it is
        int y = HEAD + 8;
        TextBlock about = body.add(new TextBlock(x + 10, y, SETTINGS_W - 60, m.description, TextBlock.Tone.DIM));
        body.add(new Switch(x + SETTINGS_W - Switch.W - 12, y, m::isEnabled, m::setEnabled));
        y = Math.max(about.bottom(), y + Switch.H) + 10;
        y = SettingRows.build(this, body, m, x + 10, y, SETTINGS_W - 22, true) + 6;
        int h = Math.min(room, y);
        window(m.label(), SETTINGS_W, h, (into, at) -> {
            body.children().forEach(w -> w.y += at.y);
            body.bounds(at.x, at.y + HEAD, at.width, at.height - HEAD);
            body.key = MENU + ":" + m.name;
            into.add(body);
        });
    }
}
