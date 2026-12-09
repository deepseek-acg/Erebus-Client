package dev.erebus.client.gui.dashboard;

import dev.erebus.client.Erebus;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.ListRow;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.SettingsBuilder;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;

import java.util.List;
import java.util.Locale;

/** Modules of one category, or search results across all categories when {@code category} is null. */
public final class ModulesPage extends Page {
    private final Category category;
    private Module selected;
    /** The module whose settings were last shown, so picking another one animates and a rebuild doesn't. */
    private String shownModule;

    public ModulesPage(DashboardScreen screen, Category category) {
        super(screen);
        this.category = category;
    }

    @Override
    public String id() {
        return category == null ? "search" : category.name().toLowerCase(Locale.ROOT);
    }

    @Override
    public String label() {
        return category == null ? "Search" : category.label;
    }

    @Override
    public String badge() {
        if (category == null) return null;
        // the badge counts the side's own list: the legacy Combat page does not list the modern-only combat modules
        List<Module> mods = Erebus.modules().byCategory(category, screen.legacy());
        if (mods.isEmpty()) return null;
        int on = 0;
        for (Module m : mods) if (m.isEnabled()) on++;
        return on + "/" + mods.size();
    }

    @Override
    public void build(Container root, int x, int y, int w, int h) {
        boolean legacy = screen.legacy();
        List<Module> mods = category == null
                ? Erebus.modules().search(screen.search(), legacy)
                : Erebus.modules().byCategory(category, legacy);
        if (mods.isEmpty()) {
            emptyContent(true); // no list means no divider either: the empty state gets the whole content area
            if (category == null) {
                screen.emptyState(root, x, y, w, h, dev.erebus.client.render.font.Icon.SEARCH, "No results",
                        "Nothing matches “" + screen.search().trim() + "”" + (legacy ? " on the 1.8 side." : ". Try part of a module or category name."));
            } else {
                screen.emptyState(root, x, y, w, h, category.icon, "No " + category.label + " modules",
                        "Nothing in this category exists on this side of the client.");
            }
            return;
        }
        if (selected == null) { // the module this page had picked when the menu was last closed
            String was = DashboardScreen.PICKED.get(id());
            for (Module m : mods) if (m.name.equals(was)) selected = m;
        }
        if (selected == null || !mods.contains(selected)) selected = mods.get(0);
        if (category != null) DashboardScreen.PICKED.put(id(), selected.name);

        int lx = DashboardScreen.cardX(x);
        int rowW = DashboardScreen.cardWidth();
        ScrollPanel list = screen.cardList(root, x, y + 8, h - 14, "modules-list:" + id());
        int ry = y + 8;
        // the legacy side lists modules the way the old clients did: a compact line with a dot, no cards or icon tiles
        int rowH = legacy ? 20 : ListRow.CARD_HEIGHT;
        int pitch = legacy ? 21 : ListRow.CARD_PITCH;
        for (Module m : mods) {
            list.add(new ListRow(lx, ry, rowW, rowH, m.name, () -> m == selected, m::isEnabled,
                    () -> {
                        selected = m;
                        screen.rebuild();
                    }, m::toggle)
                    .icon(m.category.icon)
                    .detail(() -> {
                        // the live status when it has one, otherwise the module's first mode: the settings summary the
                        // row is meant to show
                        String summary = m.suffix();
                        if (summary == null && category == null) summary = m.category.label;
                        return summary;
                    })
                    .warning(m::warning)
                    .tooltip(m.description));
            ry += pitch;
        }

        Module m = selected;
        int paneX = x + DashboardScreen.LIST + 1;
        ScrollPanel pane = screen.listPanel(root, paneX, y + 1, w - DashboardScreen.LIST - 2, h - 2).key("module:" + m.name);
        if (!m.name.equals(shownModule)) { // a module just picked: its settings cascade in (not on every rebuild)
            if (shownModule != null) pane.reveal();
            shownModule = m.name;
        }
        int px = paneX + 12;
        int pw = pane.width - 24;
        int py = y + 12;
        py = screen.paneHeader(pane, px, py, pw, m.name,
                () -> legacy && m.category == Category.COMBAT ? "1.8 combat" : m.category.label, m::isEnabled, m::setEnabled);
        py = screen.paragraph(pane, px, py, pw, m.description);
        if (legacy && category == Category.COMBAT) {
            // said once on the side's Combat page, above whichever module is picked, so the missing ones are explained
            py = screen.paragraph(pane, px, py, pw, "Legacy combat: a 1.8 server has no attack cooldown, so every click is a full "
                    + "hit. The modules that need shields, crystals, anchors or totems are not part of this side; movement, render "
                    + "and the rest are the same modules as on the modern side.");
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
            py = SettingsBuilder.build(pane, m.settings(), px, py, pw, DashboardScreen.W, DashboardScreen.H, screen::rebuild) + 8;
        }
        py = SettingsBuilder.section(pane, "Controls", px, py, pw);
        py = SettingsBuilder.row(pane, m.keybind, px, py, pw, DashboardScreen.W, DashboardScreen.H, screen::rebuild) + 8;
        screen.paragraph(pane, px, py, pw, legacy
                ? "Tip: right-click a module in the list to turn it on or off; its settings are here."
                : "Tip: use the switch on a module's row, or right-click the row, to turn it on or off.");
    }
}
