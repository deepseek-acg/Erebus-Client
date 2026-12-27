package dev.erebus.client.gui.dashboard;

import dev.erebus.client.Erebus;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.gui.widget.ListRow;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.SettingsBuilder;
import dev.erebus.client.hud.HudElement;
import dev.erebus.client.hud.HudManager;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.render.font.Icon;

import java.util.ArrayList;
import java.util.List;

/** HUD element visibility, presets and per-element settings, plus the entry to the HUD editor. */
public final class HudPage extends Page {
    public static final String ID = "hud";

    private HudElement selected;
    private String shownElement;
    private boolean revealedSelection;

    public HudPage(PageScreen screen) {
        super(screen);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String label() {
        return "HUD";
    }

    @Override
    public String badge() {
        int on = 0;
        for (HudElement e : Erebus.hud().all()) if (e.isEnabled()) on++;
        return on + "/" + Erebus.hud().all().size();
    }

    @Override
    public void onShown() {
        // coming back to the page rebuilds the list at the top, so bring the remembered selection into view again
        revealedSelection = false;
    }

    @Override
    public void build(Container root, int x, int y, int w, int h) {
        HudManager hud = Erebus.hud();
        if (selected == null) {
            String was = DashboardScreen.PICKED.get(id());
            for (HudElement e : hud.all()) if (e.name.equals(was)) selected = e;
        }
        if (selected == null) selected = hud.all().get(0);
        DashboardScreen.PICKED.put(id(), selected.name);

        int lx = PageScreen.cardX(x);
        int lw = screen.cardWidth();
        // the way into the editor stays above the list (which is long enough to scroll on a full layout)
        root.add(new ListRow(lx, y + 8, lw, ListRow.CARD_HEIGHT, "Open HUD editor", () -> false, null,
                screen::openHudEditor, null).icon(Icon.GRID)
                .detail(() -> "Move and resize").chevron());
        ScrollPanel list = screen.cardList(root, x, y + 52, h - 58, "hud:list");
        int ry = y + 52;
        int selectedY = -1;
        for (HudElement e : hud.all()) {
            if (e == selected) selectedY = ry;
            list.add(new ListRow(lx, ry, lw, ListRow.CARD_HEIGHT, e.name, () -> e == selected, e::isEnabled,
                    () -> {
                        selected = e;
                        screen.rebuild();
                    },
                    () -> hud.setEnabled(e, !e.isEnabled()))
                    .icon(Icon.GRID)
                    .detail(() -> e.anchorLabel() + " · " + Math.round(e.scale.get() * 100) + "%")
                    .tooltip(e.description));
            ry += ListRow.CARD_PITCH;
        }
        // a remembered selection near the bottom of the list should be visible when the page opens
        if (!revealedSelection) {
            if (selectedY >= 0) list.ensureVisible(selectedY, ListRow.CARD_HEIGHT);
            revealedSelection = true;
        }
        ry += 6;
        ry = SettingsBuilder.section(list, "Layout presets", lx + 2, ry, lw - 4);
        List<String> names = new ArrayList<>(HudManager.PRESETS.keySet());
        int bw = (lw - 4) / 2;
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            int bx = lx + (i % 2) * (bw + 4);
            int by = ry + (i / 2) * 22;
            list.add(new Button(bx, by, bw, 18, name, Button.Style.SECONDARY, () -> {
                hud.applyPreset(name);
                Notifications.info("HUD", name + " preset applied");
            }).active(() -> name.equals(hud.preset())));
        }

        HudElement e = selected;
        int paneX = x + screen.listWidth() + 1;
        ScrollPanel pane = screen.listPanel(root, paneX, y + 1, w - screen.listWidth() - 2, h - 2).key("hud:" + e.name);
        if (!e.name.equals(shownElement)) {
            if (shownElement != null) pane.reveal();
            shownElement = e.name;
        }
        int px = paneX + 12;
        int pw = pane.width - 24;
        int py = y + 12;
        py = screen.paneHeader(pane, px, py, pw, e.name, () -> "HUD", e::isEnabled, v -> hud.setEnabled(e, v));
        py = screen.paragraph(pane, px, py, pw, e.description);

        settings(screen, pane, e, px, py, pw);
    }

    /** Where an element is, and its settings. Returns the y below. */
    public static int settings(PageScreen screen, Container pane, HudElement e, int px, int py, int pw) {
        boolean narrow = pw < 200;
        py = SettingsBuilder.section(pane, "Position", px, py, pw);
        pane.add(new Drawable(px, py, narrow ? pw : pw - 100, 20, (ui, self, mx, my) -> {
            String where = (narrow ? "" : "Anchored ") + e.anchorLabel() + ", offset " + e.offX + ", " + e.offY;
            ui.text(ui.ellipsize(where, self.width), self.x, Ui.centerY(self.y, 20) - 1, ui.theme.dim());
        }));
        if (narrow) py += 18;
        int bw = narrow ? pw : 94;
        pane.add(new Button(px + pw - bw, py + 1, bw, 16, "Reset position", Button.Style.SECONDARY, () -> {
            e.resetPosition();
            Notifications.info(e.name, "Position reset");
        }));
        py += narrow ? 22 : 28;

        if (e.settings().isEmpty()) return py;
        if (SettingsBuilder.startsUngrouped(e.settings())) py = SettingsBuilder.section(pane, "Settings", px, py, pw);
        return SettingsBuilder.build(pane, e.settings(), px, py, pw, screen.roomW(), screen.roomH(), screen::rebuild);
    }
}
