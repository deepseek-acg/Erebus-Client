package dev.erebus.client.gui.dashboard;

import com.mojang.blaze3d.platform.InputConstants;
import dev.erebus.client.Erebus;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.gui.widget.ListRow;
import dev.erebus.client.gui.widget.KeybindButton;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.SettingsBuilder;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.util.Colors;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.util.Util;
import net.minecraft.client.KeyMapping;

/** Client-wide preferences, the menu keybind and version info. */
public final class ClientPage extends Page {
    public ClientPage(DashboardScreen screen) {
        super(screen);
    }

    @Override
    public String id() {
        return "client";
    }

    @Override
    public String label() {
        return "Client";
    }

    @Override
    public void build(Container root, int x, int y, int w, int h) {
        int lx = DashboardScreen.cardX(x);
        int lw = DashboardScreen.cardWidth();
        String loader = FabricLoader.getInstance().getModContainer("fabricloader")
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
        String mc = SharedConstants.getCurrentVersion().name();
        int cy = SettingsBuilder.section(root, "About", lx, y + 10, lw);
        // a one-off info card, kept in step with the card shell ListRow draws for rows
        root.add(new Drawable(lx, cy, lw, 58, (ui, self, mx, my) -> {
            int r = ui.rowRadius();
            ui.round(self.x, self.y, self.width, self.height, r, ui.theme.surface());
            ui.border(self.x, self.y, self.width, self.height, r, ui.theme.surfaceBorder());
            int ts = 26, tx = self.x + 7, ty = self.y + 7;
            ui.round(tx, ty, ts, ts, Math.max(0, r - 1), Colors.withAlpha(ui.theme.accent(), 0x24));
            ui.icon(dev.erebus.client.render.font.Icon.LOGO, tx + 7, ty + 7, 12, ui.theme.accent());
            int bx = tx + ts + 9;
            int by = self.y + 8;
            int gw = ui.gradientText("Erebus", bx, by, ui.theme.accent(), ui.theme.accent2(), true);
            ui.text(" " + Erebus.VERSION, bx + gw, by, ui.theme.dim());
            ui.text("Minecraft " + mc, bx, by + 12, ui.theme.dim());
            ui.text("Fabric Loader " + loader, bx, by + 24, ui.theme.dim());
            ui.text(Erebus.modules().all().size() + " modules loaded", bx, by + 36, ui.theme.dim());
        }));
        cy += 68;
        root.add(new ListRow(lx, cy, lw, ListRow.CARD_HEIGHT, "Open config folder", () -> false, null,
                () -> Util.getPlatform().openPath(FabricLoader.getInstance().getConfigDir().resolve("erebus")), null)
                .icon(dev.erebus.client.render.font.Icon.MAP).detail(() -> "config/erebus").chevron());
        cy += ListRow.CARD_PITCH;
        root.add(new ListRow(lx, cy, lw, ListRow.CARD_HEIGHT, "Save settings now", () -> false, null, () -> {
            Erebus.config().save();
            Notifications.success("Settings", "saved");
        }, null).icon(dev.erebus.client.render.font.Icon.CHECK)
                .detail(() -> "To config/erebus").chevron());

        int paneX = x + DashboardScreen.LIST + 1;
        ScrollPanel pane = screen.listPanel(root, paneX, y + 1, w - DashboardScreen.LIST - 2, h - 2).key("client");
        int px = paneX + 12;
        int pw = pane.width - 24;
        int py = y + 12;
        py = screen.paneHeader(pane, px, py, pw, "Client", null, null, null);

        py = SettingsBuilder.section(pane, "Interface", px, py, pw);
        py = SettingsBuilder.build(pane, Erebus.client().interfaceSettings(), px, py, pw, DashboardScreen.W, DashboardScreen.H, screen::rebuild);
        py = screen.paragraph(pane, px, py + 2, pw, "Menu scale applies the next time you open the menu.");

        py = SettingsBuilder.section(pane, "Messages", px, py, pw);
        py = SettingsBuilder.build(pane, Erebus.client().messageSettings(), px, py, pw, DashboardScreen.W, DashboardScreen.H, screen::rebuild);
        py = screen.paragraph(pane, px, py + 2, pw, "Everything the modules tell you shows as a notification and is kept on the "
                + "Messages page, with buttons to copy coordinates or a seed.");

        py = SettingsBuilder.section(pane, "World tags", px, py, pw);
        py = SettingsBuilder.build(pane, Erebus.client().tagSettings(), px, py, pw, DashboardScreen.W, DashboardScreen.H, screen::rebuild);
        py = screen.paragraph(pane, px, py + 2, pw, "The labels over finds, lit areas, activity, players and waypoints. Modules that "
                + "draw them have their own Tag size too, to make one module's tags smaller than the rest.");

        py = SettingsBuilder.section(pane, "Keybinds", px, py, pw);
        for (Object[] kb : new Object[][]{{"Open menu", Erebus.menuKey()}, {"Open map", Erebus.mapKey()}}) {
            KeyMapping mapping = (KeyMapping) kb[1];
            screen.label(pane, px, py, pw - 110, SettingsBuilder.ROW, (String) kb[0]);
            pane.add(new KeybindButton(px + pw - 96, py + 1, 96, 16,
                    () -> mapping == null ? KeybindSetting.NONE : KeyBindingHelper.getBoundKeyOf(mapping).getValue(),
                    key -> {
                        if (mapping == null) return;
                        mapping.setKey(key == KeybindSetting.NONE ? InputConstants.UNKNOWN : InputConstants.Type.KEYSYM.getOrCreate(key));
                        KeyMapping.resetMapping();
                        screen.minecraftOptionsSave();
                    }));
            py += SettingsBuilder.ROW;
        }
        py += 4;
        pane.add(new Drawable(px, py, pw, 12, (ui, self, mx, my) ->
                ui.text("Right-click a keybind to clear it.", self.x, self.y, ui.theme.dim())));
    }
}
