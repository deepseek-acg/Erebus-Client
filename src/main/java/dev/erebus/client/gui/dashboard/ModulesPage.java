package dev.erebus.client.gui.dashboard;

import dev.erebus.client.Erebus;
import dev.erebus.client.gui.MenuState;
import dev.erebus.client.gui.Touch;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.gui.widget.ListRow;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.SettingsBuilder;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.ModuleGroup;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.util.Colors;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * A list of modules with the picked one's settings next to it: one category's, the favorites, or what a search found. A
 * list with groups in it gets a header above each and a strip that narrows it down (see {@link GroupBar}).
 */
public final class ModulesPage extends Page {
    static final String FAVORITES = "favorites", SEARCH = "search";
    /** From this many modules on, a list gets the strip even with no groups in it. */
    private static final int LONG_LIST = 10;

    private final DashboardScreen window;
    private final String id;
    /** The category it lists, or null for the favorites and the search results. */
    private final Category category;
    /** The only group shown, or null for all of them, and whether only modules that are on are. */
    private ModuleGroup only;
    private boolean onOnly;
    private Module selected;
    /** The module whose settings were last shown, so picking another one animates and a rebuild doesn't. */
    private String shownModule;

    public ModulesPage(DashboardScreen screen, Category category) {
        this(screen, category.name().toLowerCase(Locale.ROOT), category);
    }

    /** The {@link #FAVORITES} or the {@link #SEARCH} page. */
    ModulesPage(DashboardScreen screen, String id) {
        this(screen, id, null);
    }

    private ModulesPage(DashboardScreen screen, String id, Category category) {
        super(screen);
        this.window = screen;
        this.id = id;
        this.category = category;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String label() {
        return category != null ? category.label : id.equals(FAVORITES) ? "Favorites" : "Search";
    }

    /** What it lists on that side, before the strip above the list narrows it down. */
    private List<Module> modules(boolean legacy) {
        if (category != null) return Erebus.modules().byCategory(category, legacy);
        if (id.equals(SEARCH)) return Erebus.modules().search(window.search(), legacy);
        return Erebus.modules().favorites(legacy);
    }

    @Override
    public String badge() {
        if (id.equals(SEARCH)) return null;
        // the badge counts the side's own list: the legacy Combat page does not list the modern-only combat modules
        List<Module> mods = modules(window.legacy());
        if (mods.isEmpty()) return null;
        int on = 0;
        for (Module m : mods) if (m.isEnabled()) on++;
        return on + "/" + mods.size();
    }

    @Override
    public void build(Container root, int x, int y, int w, int h) {
        boolean legacy = window.legacy();
        List<Module> mods = modules(legacy);
        if (mods.isEmpty()) {
            emptyContent(true); // no list means no divider either: the empty state gets the whole content area
            if (id.equals(FAVORITES)) {
                screen.emptyState(root, x, y, w, h, Icon.STAR, "No favorites yet",
                        "Point at a module in any list and click its star to keep it here.");
            } else if (category == null) {
                screen.emptyState(root, x, y, w, h, Icon.SEARCH, "No results",
                        "Nothing matches “" + window.search().trim() + "”" + (legacy ? " on the 1.8 side." : ". Try a module or category name."));
            } else {
                screen.emptyState(root, x, y, w, h, category.icon, "No " + category.label + " modules",
                        "No modules in this category on this side of the client.");
            }
            return;
        }
        if (selected == null) { // the module this page had picked when the menu was last closed
            String was = DashboardScreen.PICKED.get(id());
            for (Module m : mods) if (m.name.equals(was)) selected = m;
        }
        if (selected == null || !mods.contains(selected)) selected = mods.get(0);
        if (!id.equals(SEARCH)) DashboardScreen.PICKED.put(id(), selected.name);

        // the Blatant page opens with the warning that the section is open cheats and that turning one on needs a yes
        int listTop = y, bodyH = h;
        if (category == Category.BLATANT) {
            listTop = screen.warning(root, x + 8, y + 6, w - 16, dev.erebus.client.BlatantMode.warning()) - 4;
            bodyH = y + h - listTop;
        }

        list(root, mods, x, listTop, bodyH, legacy);

        Module m = selected;
        int paneX = x + screen.listWidth() + 1;
        ScrollPanel pane = screen.listPanel(root, paneX, listTop + 1, w - screen.listWidth() - 2, bodyH - 2).key("module:" + m.name);
        if (!m.name.equals(shownModule)) { // a module just picked: its settings cascade in (not on every rebuild)
            if (shownModule != null) pane.reveal();
            shownModule = m.name;
        }
        int px = paneX + 12;
        int pw = pane.width - 24;
        int py = listTop + 12;
        pane.add(new Drawable(px, py + 3, 12, 12, (ui, self, mx, my) ->
                ui.icon(m.icon(), self.x, self.y, 12, m.isEnabled() ? ui.theme.accent() : ui.theme.dim())));
        screen.paneHeader(pane, px + 18, py, pw - 18, m.label(),
                () -> legacy && m.category == Category.COMBAT ? "1.8 combat" : m.category.label, m::isEnabled, m::setEnabled);
        py += 30;
        py = screen.paragraph(pane, px, py, pw, m.description);
        if (legacy && category == Category.COMBAT) {
            // said once on the side's Combat page, above whichever module is picked, so the missing ones are explained
            py = screen.paragraph(pane, px, py, pw, "Legacy combat: 1.8 servers have no attack cooldown, so every click is "
                    + "a full hit. Modules that need shields, crystals, anchors or totems are not on this side. Movement, render "
                    + "and the rest work the same as on the modern side.");
        }
        if (m.shownWarning() != null) py = screen.warning(pane, px, py, pw, m.shownWarning());
        if (!m.actions().isEmpty()) {
            int bx = px;
            for (Module.Action a : m.actions()) {
                int bw = dev.erebus.client.render.font.Text.width(a.label()) + 34;
                if (bx > px && bx + bw > px + pw) { // no room left on this row: start the next
                    bx = px;
                    py += 24;
                }
                pane.add(new dev.erebus.client.gui.widget.Button(bx, py, bw, 18, a.label(), dev.erebus.client.gui.widget.Button.Style.PRIMARY, () -> {
                    screen.onClose();
                    a.run().run();
                }));
                bx += bw + 6;
            }
            py += 28;
        }
        if (!m.settings().isEmpty()) {
            if (SettingsBuilder.startsUngrouped(m.settings())) py = SettingsBuilder.section(pane, "Settings", px, py, pw);
            py = SettingsBuilder.build(pane, m.settings(), px, py, pw, screen.roomW(), screen.roomH(), screen::rebuild) + 8;
        }
        py = SettingsBuilder.section(pane, "Controls", px, py, pw);
        py = SettingsBuilder.row(pane, m.keybind, px, py, pw, screen.roomW(), screen.roomH(), screen::rebuild) + 8;
        screen.paragraph(pane, px, py, pw, legacy
                ? "Tip: " + Touch.rightClick() + " a module in the list to turn it on or off. Its settings are here."
                : "Tip: use a module's switch or " + Touch.rightClick() + " its row to turn it on or off.");
    }

    /** The left column: the strip that narrows the list down when it is long, then the modules under their groups. */
    private void list(Container root, List<Module> mods, int x, int y, int h, boolean legacy) {
        List<ModuleGroup> groups = mods.stream().map(Module::listGroup).filter(Objects::nonNull).distinct()
                .sorted().toList();
        // search results are in order of how well they fit, so they are never split up
        boolean grouped = groups.size() > 1 && category != null;
        boolean strip = category != null && (grouped || mods.size() >= LONG_LIST);
        if (!strip) onOnly = false;
        if (!grouped || !groups.contains(only)) only = null;

        int lx = PageScreen.cardX(x);
        int rowW = screen.cardWidth();
        int top = y + 8;
        if (strip) {
            root.add(new GroupBar(lx, top, rowW, grouped ? groups : List.of(), only, onOnly, g -> {
                only = g;
                // the settings beside the list are of a module that is in it
                if (g != null && selected.listGroup() != g) {
                    selected = mods.stream().filter(m -> m.listGroup() == g).findFirst().orElse(selected);
                }
                screen.rebuild();
            }, () -> {
                onOnly = !onOnly;
                screen.rebuild();
            }));
            top += GroupBar.HEIGHT + 6;
        }
        List<Module> shown = mods.stream().filter(m -> (only == null || m.listGroup() == only)
                && (!onOnly || m.isEnabled())).toList();
        ScrollPanel list = screen.cardList(root, x, top, y + h - 6 - top, "modules-list:" + id());
        if (shown.isEmpty()) {
            screen.paragraph(list, lx + 4, top + 6, rowW - 8, "Nothing here is on.");
            return;
        }
        // the legacy side lists modules the way the old clients did: a compact line, no cards or icon tiles
        boolean dense = legacy || Erebus.client().compactList.get();
        int rowH = legacy ? 20 : dense ? 22 : ListRow.CARD_HEIGHT;
        int pitch = dense ? rowH + 1 : ListRow.CARD_PITCH;
        int ry = top;
        ModuleGroup under = null;
        for (Module m : shown) {
            if (grouped && m.listGroup() != under) {
                under = m.listGroup();
                ry = groupHeader(list, under, mods, lx, ry == top ? ry : ry + 5, rowW);
            }
            ListRow row = list.add(new ListRow(lx, ry, rowW, rowH, m.label(), () -> m == selected, m::isEnabled,
                    () -> {
                        selected = m;
                        screen.rebuild();
                    }, () -> {
                        m.toggle();
                        if (onOnly) screen.rebuild();
                    })
                    .detail(() -> {
                        // the live status when it has one, otherwise the module's first mode: the settings summary the
                        // row is meant to show
                        String summary = m.suffix();
                        if (summary == null && category == null) summary = m.category.label;
                        return summary;
                    })
                    .favorite(() -> MenuState.favorite(m.name), () -> {
                        MenuState.toggleFavorite(m.name);
                        screen.rebuild();
                    })
                    .warning(m::warning)
                    .tooltip(m.description));
            if (dense) row.denseIcon(m.icon());
            else row.icon(m.icon());
            ry += pitch;
        }
    }

    /** A group's name over its modules, with how many of them are on. Returns the y below it. */
    private static int groupHeader(Container into, ModuleGroup group, List<Module> mods, int x, int y, int w) {
        into.add(new Drawable(x, y, w, 13, (ui, self, mx, my) -> {
            int all = 0, on = 0;
            for (Module m : mods) {
                if (m.listGroup() != group) continue;
                all++;
                if (m.isEnabled()) on++;
            }
            ui.textSpaced(group.label.toUpperCase(Locale.ROOT), self.x + 2, self.y + 2,
                    Colors.mulAlpha(ui.theme.dim(), 0.85f), 1);
            ui.textRight(on + "/" + all, self.right() - 2, self.y + 2,
                    on > 0 ? ui.theme.accent() : Colors.mulAlpha(ui.theme.dim(), 0.7f));
        }));
        return y + 16;
    }
}
