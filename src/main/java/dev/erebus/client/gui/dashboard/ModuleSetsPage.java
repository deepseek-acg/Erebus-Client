package dev.erebus.client.gui.dashboard;

import dev.erebus.client.Erebus;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.gui.widget.KeybindButton;
import dev.erebus.client.gui.widget.ListRow;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.SettingsBuilder;
import dev.erebus.client.gui.widget.Switch;
import dev.erebus.client.gui.widget.TextField;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.sets.Material;
import dev.erebus.client.sets.ModuleSet;
import dev.erebus.client.sets.ModuleSets;

import java.util.ArrayList;
import java.util.List;

/**
 * The Client page for module sets: the sets in the list column (left click picks one to edit, right click switches to
 * it), and on the right auto detect, the cycle key, and the picked set's name, key, modules and kit items.
 */
public final class ModuleSetsPage extends Page {
    public static final String ID = "sets";

    private ModuleSet selected;

    public ModuleSetsPage(PageScreen screen) {
        super(screen);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String label() {
        return "Module Sets";
    }

    @Override
    public void build(Container root, int x, int y, int w, int h) {
        List<ModuleSet> all = ModuleSets.all();
        if (selected == null || !all.contains(selected)) {
            ModuleSet picked = ModuleSets.byName(DashboardScreen.PICKED.get(id()));
            ModuleSet active = ModuleSets.active();
            selected = picked != null ? picked : active != null ? active : all.isEmpty() ? null : all.get(0);
        }
        if (selected == null) DashboardScreen.PICKED.remove(id());
        else DashboardScreen.PICKED.put(id(), selected.name);

        // the sets, in the list column; the switch shows the active one, right click switches to it
        int lx = PageScreen.cardX(x);
        int lw = screen.cardWidth();
        ScrollPanel list = screen.cardList(root, x, y + 8, h - 14, "sets-list");
        int ry = y + 8;
        for (ModuleSet s : all) {
            final ModuleSet row = s;
            list.add(new ListRow(lx, ry, lw, ListRow.CARD_HEIGHT, s.name, () -> row == selected,
                    () -> row == ModuleSets.active(),
                    () -> pick(row),
                    () -> ModuleSets.apply(row, null))
                    .icon(Icon.GRID)
                    .detail(() -> row.modules.size() + (row.modules.size() == 1 ? " module" : " modules")
                            + (row.key != KeybindSetting.NONE ? " · " + KeybindSetting.keyName(row.key) : ""))
                    .tooltip("Left click to edit, right click to switch."));
            ry += ListRow.CARD_PITCH;
        }
        ry += 6;
        list.add(new ListRow(lx, ry, lw, ListRow.CARD_HEIGHT, "New set from modules on", () -> false, null,
                () -> create(true), null).icon(Icon.PLUS).detail(() -> "What's on now").chevron());
        ry += ListRow.CARD_PITCH;
        list.add(new ListRow(lx, ry, lw, ListRow.CARD_HEIGHT, "New empty set", () -> false, null,
                () -> create(false), null).icon(Icon.PLUS).detail(() -> "Pick its modules").chevron());
        ry += ListRow.CARD_PITCH;
        list.add(new ListRow(lx, ry, lw, ListRow.CARD_HEIGHT, "Restore default sets", () -> false, null, () -> {
            int n = ModuleSets.restoreDefaults();
            Notifications.info("Module sets", n == 0 ? "All default sets are already in the list."
                    : "Restored " + n + (n == 1 ? " default set." : " default sets."));
            screen.rebuild();
        }, null).icon(Icon.FLAG).detail(() -> "Any you deleted").chevron());

        // the page: what sets are, auto detect and the cycle key, then the picked set
        int paneX = x + screen.listWidth() + 1;
        ScrollPanel pane = screen.listPanel(root, paneX, y + 1, w - screen.listWidth() - 2, h - 2).key("sets");
        int px = paneX + 12;
        int pw = pane.width - 24;
        int py = y + 12;
        py = screen.paneHeader(pane, px, py, pw, "Module Sets", () -> {
            ModuleSet a = ModuleSets.active();
            return a == null ? "none active" : "active: " + a.name;
        }, null, null);
        py = screen.paragraph(pane, px, py + 2, pw, "A set holds the modules you want for one purpose, such as a PvP "
                + "gamemode. Switching turns its modules on and turns off modules that only other sets use. Modules no set "
                + "lists are left alone. Switch from this list (right click), with the cycle key or with a set's own key. "
                + "One-shot modules (Safe Anchor, Auto Pearl and Pearl Catch) cannot be in a set.");
        py = SettingsBuilder.build(pane, ModuleSets.settings(), px, py, pw, screen.roomW(), screen.roomH(), screen::rebuild);
        pane.add(new Drawable(px, py + 2, pw, 12, (ui, self, mx, my) -> {
            ModuleSet d = ModuleSets.detected();
            String t = "Your kit matches: " + (d == null ? "no set" : d.name);
            ui.text(ui.ellipsize(t, self.width), self.x, self.y, ui.theme.dim());
        }));
        py += 20;

        if (selected == null) {
            screen.paragraph(pane, px, py, pw, "There are no sets. Add one from the list or restore the default sets.");
            return;
        }
        ModuleSet s = selected;
        py = SettingsBuilder.section(pane, "Picked set", px, py + 4, pw);

        screen.label(pane, px, py, 60, SettingsBuilder.rowHeight(), "Name");
        TextField name = new TextField(px + 64, py + 1, pw - 64, 16, s.name, "Set name", ModuleSet.NAME_MAX);
        name.onChange(t -> {
            if (ModuleSets.rename(s, t)) DashboardScreen.PICKED.put(id(), s.name);
        }).onSubmit(t -> screen.rebuild());
        pane.add(name);
        py += SettingsBuilder.rowHeight();
        pane.add(new Drawable(px + 64, py, pw - 64, 12, (ui, self, mx, my) -> {
            String typed = name.text().trim();
            if (typed.isEmpty()) ui.text("A set needs a name.", self.x, self.y, ui.theme.dim());
            else if (!typed.equalsIgnoreCase(s.name)) ui.text("Another set is called that.", self.x, self.y, ui.theme.dim());
        }));
        py += 12;

        screen.label(pane, px, py, pw - 110, SettingsBuilder.rowHeight(), "Key");
        pane.add(new KeybindButton(px + pw - 96, py + 1, 96, 16, s, () -> s.key, k -> s.key = k));
        py += SettingsBuilder.rowHeight() + 4;

        int bw = (pw - 6) / 2;
        pane.add(new Button(px, py, bw, 18, "Switch to it", Button.Style.PRIMARY, () -> {
            ModuleSets.apply(s, null);
            screen.rebuild();
        }).icon(Icon.CHECK));
        pane.add(new Button(px + bw + 6, py, bw, 18, "Duplicate", Button.Style.SECONDARY, () -> {
            ModuleSet c = ModuleSets.duplicate(s);
            if (c == null) Notifications.info("Module sets", "You can have at most " + ModuleSets.COUNT_MAX + " sets.");
            else pick(c);
        }).icon(Icon.COPY));
        py += 24;
        pane.add(new Button(px, py, bw, 18, "Move up", Button.Style.GHOST, () -> {
            ModuleSets.move(s, -1);
            screen.rebuild();
        }).icon(Icon.CHEVRON_UP).tooltip("Move earlier in the list and cycle."));
        pane.add(new Button(px + bw + 6, py, bw, 18, "Move down", Button.Style.GHOST, () -> {
            ModuleSets.move(s, 1);
            screen.rebuild();
        }).icon(Icon.CHEVRON_DOWN).tooltip("Move later in the list and cycle."));
        py += 24;
        if (s.preset != null) {
            pane.add(new Button(px, py, bw, 18, "Reset to default", Button.Style.GHOST, () -> {
                ModuleSets.resetToPreset(s);
                Notifications.info("Module sets", s.name + " reset to its default modules and kit.");
                screen.rebuild();
            }).icon(Icon.FLAG));
        }
        pane.add(new Button(px + bw + 6, py, bw, 18, "Delete", Button.Style.GHOST, () -> {
            String gone = s.name;
            ModuleSets.remove(s);
            selected = null;
            DashboardScreen.PICKED.remove(id());
            Notifications.info("Module sets", "Deleted " + gone + ". Its modules were not changed.");
            screen.rebuild();
        }).icon(Icon.TRASH));
        py += 26;
        py = screen.paragraph(pane, px, py, pw, "The list order is the cycle order. Restore default sets brings back any "
                + "default set you deleted.");

        // which modules are on while it's active, by category
        py = SettingsBuilder.section(pane, "Modules", px, py + 4, pw);
        for (Category c : Category.values()) {
            List<Module> mods = new ArrayList<>(Erebus.modules().all()); // both sides': a set can hold modules of each
            mods.removeIf(m -> m.category != c || !ModuleSets.selectable(m));
            if (mods.isEmpty()) continue;
            final int top = py;
            pane.add(new Drawable(px, top, pw, 12, (ui, self, mx, my) -> ui.text(c.label, self.x, self.y + 1, ui.theme.accent())));
            py += 14;
            for (Module m : mods) {
                screen.label(pane, px + 6, py, pw - Switch.W - 12, SettingsBuilder.rowHeight(), m.name);
                pane.add(new Switch(px + pw - Switch.W, py + (SettingsBuilder.rowHeight() - Switch.H) / 2 - 1,
                        () -> s.modules.contains(m.name), on -> ModuleSets.toggleModule(s, m.name)));
                py += SettingsBuilder.rowHeight();
            }
            py += 4;
        }

        // the kit auto detect matches it by
        py = SettingsBuilder.section(pane, "Kit for auto detect", px, py + 4, pw);
        py = screen.paragraph(pane, px, py, pw, "The items this gamemode usually carries. Auto detect picks the set whose "
                + "listed items best match what you carry. An item you carry that the set lists counts for it. An item it "
                + "lists that you lack, or one you carry that it does not list, counts against it. Sets with no items are "
                + "never picked.");
        for (Material m : Material.values()) {
            screen.label(pane, px + 6, py, pw - Switch.W - 12, SettingsBuilder.rowHeight(), m.label);
            pane.add(new Switch(px + pw - Switch.W, py + (SettingsBuilder.rowHeight() - Switch.H) / 2 - 1,
                    () -> s.materials.contains(m), on -> ModuleSets.toggleMaterial(s, m)));
            py += SettingsBuilder.rowHeight();
        }
    }

    private void pick(ModuleSet s) {
        selected = s;
        DashboardScreen.PICKED.put(id(), s.name);
        screen.rebuild();
    }

    private void create(boolean fromCurrent) {
        ModuleSet s = ModuleSets.create(fromCurrent);
        if (s == null) {
            Notifications.info("Module sets", "You can have at most " + ModuleSets.COUNT_MAX + " sets.");
            return;
        }
        pick(s);
    }
}
