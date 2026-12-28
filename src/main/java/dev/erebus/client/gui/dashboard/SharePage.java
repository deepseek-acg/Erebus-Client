package dev.erebus.client.gui.dashboard;

import dev.erebus.client.Erebus;
import dev.erebus.client.ClientSettings;
import dev.erebus.client.config.SettingsShare;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.ContextMenu;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.gui.widget.ListRow;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.SettingsBuilder;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.render.font.Icon;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Settings to give to someone else, or to take from them: pick the parts (modules, HUD, theme, Client settings,
 * macros) and what comes along (keys, which modules are on, friend lists), then copy them to the clipboard or save
 * them to a file. Importing reads a share, shows what it would change, and only then applies it, after saving a backup.
 */
public final class SharePage extends Page {
    /** A share read and waiting for Import or Cancel; kept while the dashboard is closed and opened again. */
    private static SettingsShare.Share pending;

    public SharePage(DashboardScreen screen) {
        super(screen);
    }

    @Override
    public String id() {
        return "share";
    }

    @Override
    public String label() {
        return "Share settings";
    }

    /** The options as the page's switches set them. */
    static SettingsShare.Options options() {
        ClientSettings c = Erebus.client();
        Set<SettingsShare.Part> parts = EnumSet.noneOf(SettingsShare.Part.class);
        if (c.shareModules.get()) parts.add(SettingsShare.Part.MODULES);
        if (c.shareHud.get()) parts.add(SettingsShare.Part.HUD);
        if (c.shareTheme.get()) parts.add(SettingsShare.Part.THEME);
        if (c.shareClient.get()) parts.add(SettingsShare.Part.CLIENT);
        if (c.shareMacros.get()) parts.add(SettingsShare.Part.MACROS);
        return new SettingsShare.Options(parts, c.shareKeys.get(), c.shareOnOff.get(), c.sharePersonal.get());
    }

    @Override
    public void build(Container root, int x, int y, int w, int h) {
        int lx = DashboardScreen.cardX(x);
        int lw = DashboardScreen.cardWidth();
        int cy = SettingsBuilder.section(root, "Give", lx, y + 10, lw);
        root.add(new ListRow(lx, cy, lw, ListRow.CARD_HEIGHT, "Copy to clipboard", () -> false, null, this::copy, null)
                .icon(Icon.COPY).detail(() -> giveDetail("One line for a message")).chevron());
        cy += ListRow.CARD_PITCH;
        root.add(new ListRow(lx, cy, lw, ListRow.CARD_HEIGHT, "Save to a file", () -> false, null, this::saveFile, null)
                .icon(Icon.DROP).detail(() -> giveDetail("config/erebus/shared")).chevron());
        cy += ListRow.CARD_PITCH + 12;
        cy = SettingsBuilder.section(root, "Take", lx, cy, lw);
        root.add(new ListRow(lx, cy, lw, ListRow.CARD_HEIGHT, "Import from clipboard", () -> false, null,
                () -> load(SettingsShare.read(Minecraft.getInstance().keyboardHandler.getClipboard(), "the clipboard")), null)
                .icon(Icon.PLUS).detail(() -> "Paste a share").chevron());
        cy += ListRow.CARD_PITCH;
        int menuY = cy + ListRow.CARD_HEIGHT + 4;
        root.add(new ListRow(lx, cy, lw, ListRow.CARD_HEIGHT, "Import a file", () -> false, null,
                () -> fileMenu(lx, menuY), null)
                .icon(Icon.PLUS).detail(() -> "Newest 20 files").chevron());
        cy += ListRow.CARD_PITCH;
        root.add(new ListRow(lx, cy, lw, ListRow.CARD_HEIGHT, "Open shared folder", () -> false, null, () -> {
            try {
                java.nio.file.Files.createDirectories(SettingsShare.folder());
            } catch (java.io.IOException ignored) {
                // the file manager shows the config folder's error itself
            }
            com.mojang.blaze3d.Blaze3D.openPath(SettingsShare.folder());
        }, null).icon(Icon.MAP).detail(() -> "Browse files").chevron());

        int paneX = x + DashboardScreen.LIST + 1;
        ScrollPanel pane = screen.listPanel(root, paneX, y + 1, w - DashboardScreen.LIST - 2, h - 2).key("share");
        int px = paneX + 12;
        int pw = pane.width - 24;
        int py = y + 12;
        py = screen.paneHeader(pane, px, py, pw, "Share settings", null, null, null);
        if (pending != null) py = preview(pane, px, py, pw);
        py = screen.paragraph(pane, px, py, pw, "Give your settings to someone, or import theirs. Copy to clipboard puts the "
                + "selected parts on one line for a message. Save to a file writes them to config/erebus/shared. Imports "
                + "show their changes before anything is applied.");
        py = SettingsBuilder.build(pane, Erebus.client().shareSettings(), px, py, pw, DashboardScreen.W, DashboardScreen.H, screen::rebuild);
        screen.paragraph(pane, px, py + 4, pw, "The same switches choose which parts an import applies. Keybinds, module "
                + "on/off states and friend lists stay yours unless switched on. An import without them keeps your own. "
                + "Imported macros are added next to yours and start turned off. Every import first saves a backup in "
                + "config/erebus/shared. Import that backup to undo it.");
    }

    /** The share waiting to be imported: where it's from, what it would change, and Import / Cancel. */
    private int preview(ScrollPanel pane, int px, int py, int pw) {
        SettingsShare.Share s = pending;
        py = SettingsBuilder.section(pane, s.backup ? "Ready to restore" : "Ready to import", px, py, pw);
        String head = "From " + s.source + ", made with Erebus " + s.from + ".";
        py = screen.paragraph(pane, px, py, pw, head + (s.backup
                ? " Restoring it puts all settings back as they were, including keys, on/off states and macros."
                : " Applying it changes:"));
        List<String> lines = SettingsShare.preview(s, options());
        for (String line : lines) {
            List<String> wrapped = dev.erebus.client.render.font.Text.wrap(line, pw - 12);
            int lh = wrapped.size() * 11 + 2;
            pane.add(new Drawable(px, py, pw, lh, (ui, self, mx, my) -> {
                ui.round(self.x, self.y + 3, 3, 3, 1, ui.theme.accent());
                int ly = self.y;
                for (String l : wrapped) {
                    ui.text(l, self.x + 9, ly, ui.theme.text());
                    ly += 11;
                }
            }));
            py += lh + 2;
        }
        Set<SettingsShare.Part> missing = EnumSet.noneOf(SettingsShare.Part.class);
        missing.addAll(options().parts()); // copyOf(Collection) throws on an empty set: every share switch can be off
        missing.removeAll(s.present());
        if (!s.backup && !missing.isEmpty()) {
            StringBuilder b = new StringBuilder("It has no ");
            int i = 0;
            for (SettingsShare.Part p : missing) b.append(i++ == 0 ? "" : i == missing.size() ? " or " : ", ").append(p.label);
            py = screen.paragraph(pane, px, py + 2, pw, b + ", so yours stay as they are.");
        } else {
            py += 6;
        }
        int bw = Math.min(110, (pw - 6) / 2);
        pane.add(new Button(px, py, bw, 20, s.backup ? "Restore" : "Import", Button.Style.PRIMARY, this::apply).icon(Icon.CHECK));
        pane.add(new Button(px + bw + 6, py, bw, 20, "Cancel", Button.Style.SECONDARY, () -> {
            pending = null;
            screen.rebuild();
        }));
        return py + 32;
    }

    /** What a way to give settings does, or that there is nothing selected to give yet (every part starts off). */
    private static String giveDetail(String what) {
        return options().parts().isEmpty() ? "Select a part first" : what;
    }

    private void copy() {
        SettingsShare.Options opt = options();
        if (opt.parts().isEmpty()) {
            Notifications.info("Share settings", "Select at least one part to share.");
            return;
        }
        Minecraft.getInstance().keyboardHandler.setClipboard(SettingsShare.exportText(opt));
        Notifications.info("Copied to clipboard", describe(opt.parts()));
    }

    private void saveFile() {
        SettingsShare.Options opt = options();
        if (opt.parts().isEmpty()) {
            Notifications.info("Share settings", "Select at least one part to share.");
            return;
        }
        try {
            String f = SettingsShare.exportFile(opt);
            Notifications.info("Saved to config/erebus/shared", f);
        } catch (java.io.IOException e) {
            Notifications.info("Share settings", "Could not write the file: " + e.getMessage());
        }
    }

    private void fileMenu(int atX, int atY) {
        List<Path> files = SettingsShare.files();
        if (files.isEmpty()) {
            Notifications.info("Share settings", "No files in config/erebus/shared yet.");
            return;
        }
        ContextMenu menu = new ContextMenu("config/erebus/shared");
        for (Path p : files) {
            String name = p.getFileName().toString();
            menu.item(name.startsWith("Backup") ? Icon.CHEVRON_LEFT : Icon.DROP, name.substring(0, name.length() - 5),
                    () -> load(SettingsShare.read(p)));
        }
        screen.openMenu(menu, atX, atY);
    }

    private void load(SettingsShare.Share s) {
        if (s.problem != null) {
            Notifications.info("Can't import", s.problem);
            return;
        }
        pending = s;
        screen.rebuild();
    }

    private void apply() {
        SettingsShare.Share s = pending;
        if (s == null) return;
        SettingsShare.Result r;
        try {
            r = SettingsShare.apply(s, options());
        } catch (RuntimeException e) {
            // a part that broke must not escape into the click handler; the backup saved before it is on disk
            Notifications.info("Import failed", "Restore the backup in config/erebus/shared to undo it: " + e);
            pending = null;
            screen.rebuild();
            return;
        }
        if (r.problem() != null) {
            Notifications.info("Nothing imported", r.problem());
            return;
        }
        pending = null;
        // the full backup name is in the folder (and the import menu): the toast stays short enough to read
        Notifications.success(s.backup ? "Settings restored" : "Settings imported", describe(EnumSet.copyOf(r.applied()))
                + " · backup saved" + (r.note() == null ? "" : " · " + r.note()));
        screen.rebuild();
    }

    private static String describe(Set<SettingsShare.Part> parts) {
        StringBuilder b = new StringBuilder();
        int i = 0;
        for (SettingsShare.Part p : parts) {
            i++;
            if (i > 1) b.append(i == parts.size() ? " and " : ", ");
            b.append(p.label);
        }
        return b.toString();
    }
}
