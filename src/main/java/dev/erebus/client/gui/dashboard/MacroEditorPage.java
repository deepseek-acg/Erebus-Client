package dev.erebus.client.gui.dashboard;

import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.ListRow;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.SettingsBuilder;
import dev.erebus.client.macro.Macro;
import dev.erebus.client.macro.Macros;
import dev.erebus.client.module.Module;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.setting.KeybindSetting;

import java.util.List;

/**
 * The Client page for the macro sandbox: lists the player's macros and opens the full-screen editor that builds them
 * (like the HUD page's editor, or the map opening fullscreen). The list itself can turn a macro on or off and run it.
 */
public final class MacroEditorPage extends Page {
    /** The page's id, also what the full-screen editor files its pick under. */
    public static final String ID = "macros";

    private Macro selected;

    public MacroEditorPage(DashboardScreen screen) {
        super(screen);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String label() {
        return "Macro Editor";
    }

    @Override
    public String badge() {
        List<Macro> all = Macros.all();
        return all.isEmpty() ? null : String.valueOf(all.size());
    }

    @Override
    public void build(Container root, int x, int y, int w, int h) {
        List<Macro> all = Macros.all();
        // the editor's pick wins (it may have just duplicated one), so Open editor reopens the copy it picked
        Macro wanted = null;
        String picked = DashboardScreen.PICKED.get(id());
        for (Macro m : all) if (m.name.equals(picked)) wanted = m;
        if (wanted != null) selected = wanted;
        else if (selected == null || !all.contains(selected)) selected = all.isEmpty() ? null : all.get(0);
        if (selected == null) DashboardScreen.PICKED.remove(id());
        else DashboardScreen.PICKED.put(id(), selected.name);

        // the macros, in the list column (right click turns one on or off, like a module)
        int lx = DashboardScreen.cardX(x);
        int lw = DashboardScreen.cardWidth();
        if (all.isEmpty()) {
            screen.emptyState(root, lx, y + 8, DashboardScreen.LIST - 16, h - 14, Icon.GRID, "No macros yet",
                    "Open the editor and build one: a key, then the steps it runs.");
        } else {
            ScrollPanel list = screen.cardList(root, x, y + 8, h - 14, "macros-list");
            int ry = y + 8;
            for (Macro m : all) {
                final Macro row = m;
                list.add(new ListRow(lx, ry, lw, ListRow.CARD_HEIGHT, m.displayName(), () -> row == selected,
                        () -> row.enabled,
                        () -> {
                            selected = row;
                            DashboardScreen.PICKED.put(id(), row.name);
                            screen.rebuild();
                        }, () -> Macros.toggle(row))
                        .icon(Icon.TARGET)
                        .detail(() -> row.triggerSummary() != null ? row.triggerSummary()
                                : row.key >= 0 ? KeybindSetting.keyName(row.key) : null)
                        .trailing(() -> String.valueOf(row.stepCount()))
                        .tooltip(row.stepCount() + " steps · left click to pick it, right click to turn it on or off."));
                ry += ListRow.CARD_PITCH;
            }
            ry += 6;
            list.add(new ListRow(lx, ry, lw, ListRow.CARD_HEIGHT, "New macro", () -> false, null, () -> {
                Macro created = Macros.create();
                if (created == null) {
                    Notifications.info("Macro Editor", "The editor keeps at most " + Macro.COUNT_MAX + " macros.");
                    return;
                }
                selected = created;
                DashboardScreen.PICKED.put(id(), created.name);
                screen.rebuild();
            }, null).icon(Icon.PLUS).detail(() -> "Key or event, then steps").chevron());
            ry += ListRow.CARD_PITCH;
            list.add(new ListRow(lx, ry, lw, ListRow.CARD_HEIGHT, "Duplicate picked macro", () -> false, null,
                    this::duplicate, null).icon(Icon.COPY)
                    .detail(() -> selected == null ? "No macro picked" : selected.displayName()).chevron());
        }

        // the page: what the editor is, then the picked macro and the way in
        int paneX = x + DashboardScreen.LIST + 1;
        ScrollPanel pane = screen.listPanel(root, paneX, y + 1, w - DashboardScreen.LIST - 2, h - 2).key("macros");
        int px = paneX + 12;
        int pw = pane.width - 24;
        int py = y + 12;
        py = screen.paneHeader(pane, px, py, pw, "Macro Editor", () -> all.size() + (all.size() == 1 ? " macro" : " macros"), null, null);
        py = screen.paragraph(pane, px, py + 2, pw, "Build your own macros: a key or a game event (a hit, being hurt, a "
                + "totem pop, a module turning on, a timer, low health) runs a list of steps, and every input step only "
                + "presses the keys and clicks you would, so the game sends what its own crosshair and hands do. Steps "
                + "attack, use, jump, sneak or pick a slot; wait (with a Gaussian random extra); branch with If, loop with "
                + "Repeat or wait until something holds; set variables with arithmetic; and turn modules on or off, change "
                + "their settings or run another macro.");
        py = screen.paragraph(pane, px, py, pw, "It opens fullscreen, like the map, as a list or a node graph you drag "
                + "steps around in, or in ELI5 mode as colorful blocks that snap together. Macros save to "
                + "config/erebus/macros.json, and copy to the clipboard or a file to share.");
        py = screen.warning(pane, px, py, pw, Module.DEVELOPMENT_NOTE);
        pane.add(new Button(px, py, Math.min(pw, 170), 22, "Open editor", Button.Style.PRIMARY,
                () -> screen.openMacroEditor(selected)).icon(Icon.GRID));
        py += 30;
        py = SettingsBuilder.build(pane, dev.erebus.client.Erebus.client().macroSettings(), px, py, pw,
                DashboardScreen.W, DashboardScreen.H, screen::rebuild);
        if (selected == null) {
            py = screen.paragraph(pane, px, py, pw, "Press New macro to start one.");
            return;
        }
        py = SettingsBuilder.section(pane, "Selected", px, py + 4, pw);
        Macro m = selected;
        pane.add(new dev.erebus.client.gui.widget.Drawable(px, py, pw, 36, (ui, self, mx, my) -> {
            ui.textBold(ui.ellipsize(m.displayName(), self.width), self.x, self.y, ui.theme.text());
            String when = m.triggerSummary();
            String detail = m.stepCount() + " · " + (when != null ? when : m.key >= 0 ? KeybindSetting.keyName(m.key) : "no key");
            if (m.repeat && m.trigger == Macro.Trigger.KEY) detail += " · repeat";
            ui.text(ui.ellipsize(detail, self.width), self.x, self.y + 13, ui.theme.dim());
            ui.text(m.enabled ? "On" : "Off", self.x, self.y + 25, ui.theme.dim());
        }));
        py += 42;
        pane.add(new Button(px, py, Math.min(pw, 120), 18, "Run now", Button.Style.SECONDARY, () -> {
            Macros.request(m);
            screen.onClose();
        }).icon(Icon.CHECK));
        py += 26;
        py = screen.paragraph(pane, px, py, pw, "Its name, trigger and steps are in the editor, and the list's right "
                + "click turns it on or off. Run now closes the menu and runs it once in the world. A key a vanilla "
                + "control also uses (L opens advancements) does both, so pick a free key.");
        py = SettingsBuilder.section(pane, "Steps", px, py + 4, pw);
        if (m.steps.isEmpty()) {
            screen.paragraph(pane, px, py, pw, "No steps yet: open the editor to add them.");
        } else {
            for (dev.erebus.client.macro.Step s : m.steps) {
                pane.add(new dev.erebus.client.gui.widget.Drawable(px, py, pw, 15, (ui, self, mx, my) -> {
                    ui.text(s.kind.label, self.x + 6, self.y + 3, ui.theme.text());
                    String tail = s.summary();
                    if (tail != null) ui.textRight(tail, self.right() - 6, self.y + 3, ui.theme.dim());
                }));
                py += 15;
            }
        }
    }

    /** Copies the picked macro's steps and conditions, and picks the copy to open or edit. */
    private void duplicate() {
        if (selected == null) return;
        String from = selected.displayName();
        Macro copy = Macros.duplicate(selected);
        if (copy == null) {
            Notifications.info("Macro Editor", "The editor keeps at most " + Macro.COUNT_MAX + " macros.");
            return;
        }
        selected = copy;
        DashboardScreen.PICKED.put(id(), copy.name);
        screen.rebuild();
        Notifications.info("Macro Editor", "Copied " + from + " to " + copy.displayName()
                + ": it starts off with no key, so set its own key, then turn it on.");
    }
}
