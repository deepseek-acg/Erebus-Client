package dev.erebus.client.gui.dashboard;

import dev.erebus.client.Erebus;
import dev.erebus.client.ClientSettings;
import dev.erebus.client.config.SettingsShare;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.ContextMenu;
import dev.erebus.client.gui.widget.Drawable;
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

    @Override
    public Icon icon() {
        return Icon.COPY;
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
        int lx = x + 8;
        int lw = DashboardScreen.LIST - 16;
        int cy = SettingsBuilder.section(root, "Give", lx, y + 10, lw);
        root.add(new Button(lx, cy, lw, 18, "Copy to clipboard", Button.Style.PRIMARY, this::copy).icon(Icon.COPY));
        root.add(new Button(lx, cy + 22, lw, 18, "Save to a file", Button.Style.SECONDARY, this::saveFile).icon(Icon.DROP));
        cy = SettingsBuilder.section(root, "Take", lx, cy + 50, lw);
        root.add(new Button(lx, cy, lw, 18, "Import from clipboard", Button.Style.SECONDARY, () ->
                load(SettingsShare.read(Minecraft.getInstance().keyboardHandler.getClipboard(), "the clipboard"))).icon(Icon.PLUS));
        final int menuY = cy + 40;
        root.add(new Button(lx, cy + 22, lw, 18, "Import a file", Button.Style.SECONDARY, () -> fileMenu(lx, menuY)).icon(Icon.PLUS));
        root.add(new Button(lx, cy + 50, lw, 18, "Open shared folder", Button.Style.GHOST, () -> {
            try {
                java.nio.file.Files.createDirectories(SettingsShare.folder());
            } catch (java.io.IOException ignored) {
                // the file manager shows the config folder's error itself
            }
            Util.getPlatform().openPath(SettingsShare.folder());
        }));

        int paneX = x + DashboardScreen.LIST + 1;
        ScrollPanel pane = screen.listPanel(root, paneX, y + 1, w - DashboardScreen.LIST - 2, h - 2).key("share");
        int px = paneX + 12;
        int pw = pane.width - 24;
        int py = y + 12;
        py = screen.paneHeader(pane, px, py, pw, "Share settings", null, null, null);
        if (pending != null) py = preview(pane, px, py, pw);
        py = screen.paragraph(pane, px, py, pw, "Give your settings to someone, or take theirs: Copy to clipboard puts the "
                + "picked parts in one line of text to paste in a message, and Save to a file writes them to "
                + "config/erebus/shared. Importing shows what it would change before changing anything.");
        py = SettingsBuilder.build(pane, Erebus.client().shareSettings(), px, py, pw, DashboardScreen.W, DashboardScreen.H, screen::rebuild);
        screen.paragraph(pane, px, py + 4, pw, "The same switches pick which parts of an import are applied. Keys, which "
                + "modules are on and friend lists are yours: they stay out unless switched on, and an import without them "
                + "keeps your own. Imported macros are added next to yours, turned off. Before every import, all your "
                + "settings are saved as a backup in config/erebus/shared; import that file to undo it.");
    }

    /** The share waiting to be imported: where it's from, what it would change, and Import / Cancel. */
    private int preview(ScrollPanel pane, int px, int py, int pw) {
        SettingsShare.Share s = pending;
        py = SettingsBuilder.section(pane, s.backup ? "Ready to restore" : "Ready to import", px, py, pw);
        String head = "From " + s.source + ", made with Erebus " + s.from + ".";
        py = screen.paragraph(pane, px, py, pw, head + (s.backup
                ? " Restoring it puts all its settings back as they were, keys, on/off and macros included."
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
        Set<SettingsShare.Part> missing = EnumSet.copyOf(options().parts());
        missing.removeAll(s.present());
        if (!s.backup && !missing.isEmpty()) {
            StringBuilder b = new StringBuilder("It has no ");
            int i = 0;
            for (SettingsShare.Part p : missing) b.append(i++ == 0 ? "" : i == missing.size() ? " or " : ", ").append(p.label);
            py = screen.paragraph(pane, px, py + 2, pw, b + ": yours stay as they are.");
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

    private void copy() {
        SettingsShare.Options opt = options();
        if (opt.parts().isEmpty()) {
            Notifications.info("Share settings", "Pick at least one part to share.");
            return;
        }
        Minecraft.getInstance().keyboardHandler.setClipboard(SettingsShare.exportText(opt));
        Notifications.info("Copied to clipboard", describe(opt.parts()));
    }

    private void saveFile() {
        SettingsShare.Options opt = options();
        if (opt.parts().isEmpty()) {
            Notifications.info("Share settings", "Pick at least one part to share.");
            return;
        }
        try {
            String f = SettingsShare.exportFile(opt);
            Notifications.info("Saved to config/erebus/shared", f);
        } catch (java.io.IOException e) {
            Notifications.info("Share settings", "Couldn't write the file: " + e.getMessage());
        }
    }

    private void fileMenu(int atX, int atY) {
        List<Path> files = SettingsShare.files();
        if (files.isEmpty()) {
            Notifications.info("Share settings", "No files in config/erebus/shared yet");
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
        SettingsShare.Result r = SettingsShare.apply(s, options());
        if (r.problem() != null) {
            Notifications.info("Nothing imported", r.problem());
            return;
        }
        pending = null;
        // the full backup name is in the folder (and the import menu): the toast stays short enough to read
        Notifications.success(s.backup ? "Settings restored" : "Settings imported", describe(EnumSet.copyOf(r.applied()))
                + " · backup saved");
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
