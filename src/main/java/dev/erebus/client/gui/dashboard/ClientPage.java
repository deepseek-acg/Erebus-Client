package dev.erebus.client.gui.dashboard;

import com.mojang.blaze3d.platform.InputConstants;
import dev.erebus.client.ClientSettings;
import dev.erebus.client.Erebus;
import dev.erebus.client.gui.style.StylePickerScreen;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.gui.widget.ListRow;
import dev.erebus.client.gui.widget.KeybindButton;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.SettingsBuilder;
import dev.erebus.client.hud.elements.InputTestElement;
import dev.erebus.client.input.CameraProfile;
import dev.erebus.client.input.CameraRecorder;
import dev.erebus.client.input.CameraSample;
import dev.erebus.client.input.CameraStyle;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.setting.Setting;
import dev.erebus.client.util.Colors;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.util.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.Optional;

/** Client-wide preferences, the camera style, the menu keybind and version info. */
public final class ClientPage extends Page {
    public static final String ID = "client";

    public ClientPage(PageScreen screen) {
        super(screen);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String label() {
        return "Client";
    }

    /** Opens the folder everything is saved in. */
    public static void openFolder() {
        com.mojang.blaze3d.Blaze3D.openPath(FabricLoader.getInstance().getConfigDir().resolve("erebus"));
    }

    public static void save() {
        Erebus.config().save();
        Notifications.success("Settings", "saved");
    }

    @Override
    public void build(Container root, int x, int y, int w, int h) {
        int lx = PageScreen.cardX(x);
        int lw = screen.cardWidth();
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
            int bx = tx + ts + 6;
            int by = self.y + 8;
            int gw = ui.gradientText("Erebus", bx, by, ui.theme.accent(), ui.theme.accent2(), true);
            ui.text(Erebus.VERSION, bx + gw + 3, by, ui.theme.dim());
            ui.text("Minecraft " + mc, bx, by + 12, ui.theme.dim());
            ui.text("Fabric Loader " + loader, bx, by + 24, ui.theme.dim());
            ui.text(Erebus.modules().all().size() + " modules loaded", bx, by + 36, ui.theme.dim());
        }));
        cy += 68;
        root.add(new ListRow(lx, cy, lw, ListRow.CARD_HEIGHT, "Open config folder", () -> false, null,
                ClientPage::openFolder, null)
                .icon(dev.erebus.client.render.font.Icon.MAP).detail(() -> "config/erebus").chevron());
        cy += ListRow.CARD_PITCH;
        root.add(new ListRow(lx, cy, lw, ListRow.CARD_HEIGHT, "Save settings now", () -> false, null, ClientPage::save,
                null).icon(dev.erebus.client.render.font.Icon.CHECK)
                .detail(() -> "To config/erebus").chevron());

        int paneX = x + screen.listWidth() + 1;
        ScrollPanel pane = screen.listPanel(root, paneX, y + 1, w - screen.listWidth() - 2, h - 2).key("client");
        int px = paneX + 12;
        int pw = pane.width - 24;
        int py = y + 12;
        py = screen.paneHeader(pane, px, py, pw, "Client", null, null, null);

        py = SettingsBuilder.section(pane, "Sides", px, py, pw);
        py = screen.paragraph(pane, px, py, pw, "Erebus has two sides. The modern side has every module. The legacy "
                + "side is built for 1.8 servers: a square dashboard and combat without an attack cooldown. Movement, render, "
                + "player, world and basefinding modules work the same on both sides. Switch with the Legacy mode button under "
                + "Client.");
        buildSections(pane, px, py, pw);
    }

    @Override
    public List<Section> sections() {
        ClientSettings c = Erebus.client();
        return List.of(
                new Section("Interface", "Menu style and Menu scale apply the next time you open the menu.",
                        this::look),
                new Section("Phone and touch", "For playing on a phone. The quick panel has a big button for each of "
                        + "your favorite modules: give it one key, or open it from the pause screen. Input test shows "
                        + "over the game whether your presses arrive.", this::touch),
                new Section("Messages", "Module messages appear as notifications and stay on the Messages page, "
                        + "with buttons to copy coordinates or a seed.", rows(c.messageSettings())),
                new Section("Friends and teams", "Who Ignore teammates skips in the combat modules, and who "
                        + "Auto P-Crit and Auto Mace never hit. Leather color comes first: a shared dye on any leather "
                        + "piece makes a teammate, and a different dye an opponent. Armor trims are asked only when one "
                        + "of you wears no dyed leather, and need the whole set trimmed alike.", rows(c.teamSettings())),
                new Section("World tags", "Labels over finds, lit areas, activity, players and waypoints. Modules "
                        + "that draw them also have their own Tag size.", rows(c.tagSettings())),
                new Section("Camera style", "Record your mouse for a few seconds and modules will shape their "
                        + "turns like yours: how quickly a flick starts, how far and where it bends within safe bounds, "
                        + "how often it overshoots and how quickly you correct. Each module keeps its turn speed range "
                        + "and a correction is never slower than the module's own ease. Aim Assist keeps its own pull, "
                        + "with hand-like drift, short effort bursts and small aim corrections at the same speed and "
                        + "spread settings. Only mouse movement is read, never names, chat or coordinates. The profile "
                        + "stays in config/erebus/camera.json on this computer and is left out of Share settings.",
                        this::camera),
                new Section("Timing", "Every module and macro delay, reaction and pause passes through "
                        + "this. Small Gaussian noise is added below one tick, so a 3-tick delay is sometimes 2 or 4 but "
                        + "stays at 3 on average. A delay of 0 stays 0, and a delay of one tick or more never drops to "
                        + "0. Inventory clicks and cursor moves also fall at random points between ticks, in order and "
                        + "before the next tick.", rows(c.timingSettings())),
                new Section("Keybinds", "The arrow on a keybind lists every key. "
                        + "Right-click a keybind to clear it. A warning sign means something else uses the key too.",
                        this::keybinds));
    }

    private Rows rows(List<? extends Setting<?>> settings) {
        return (into, x, y, w) ->
                SettingsBuilder.build(into, settings, x, y, w, screen.roomW(), screen.roomH(), screen::rebuild);
    }

    private int look(Container into, int x, int y, int w) {
        into.add(new Button(x, y, w, SettingsBuilder.rowHeight() - 2, "Change menu", Button.Style.SECONDARY,
                () -> Minecraft.getInstance().gui.setScreen(new StylePickerScreen(screen, false)))
                .tooltip("Shows what every menu looks like."));
        return rows(Erebus.client().interfaceSettings()).build(into, x, y + SettingsBuilder.rowHeight() + 2, w);
    }

    private int keybinds(Container into, int x, int y, int w) {
        y = keybind(into, "Open menu", Erebus.menuKey(), x, y, w);
        y = keybind(into, "Open map", Erebus.mapKey(), x, y, w);
        y = keybind(into, "Open quick panel", Erebus.quickKey(), x, y, w);
        return keybind(into, "Open Bedwars sheet", Erebus.sheetKey(), x, y, w);
    }

    private int touch(Container into, int x, int y, int w) {
        y = rows(Erebus.client().touchSettings()).build(into, x, y, w);
        var test = Erebus.hud().get(InputTestElement.ID);
        y = SettingsBuilder.toggle(into, "Input test", x, y, w, test::isEnabled,
                on -> Erebus.hud().setEnabled(test, on));
        into.add(new Button(x, y + 2, w, SettingsBuilder.rowHeight() - 2, "Open quick panel", Button.Style.SECONDARY,
                () -> Minecraft.getInstance().gui.setScreen(
                        new dev.erebus.client.gui.QuickPanelScreen())));
        return y + SettingsBuilder.rowHeight() + 4;
    }

    private int keybind(Container into, String name, KeyMapping mapping, int x, int y, int w) {
        return SettingsBuilder.control(into, name, x, y, w, (cx, cy, cw, ch) -> new KeybindButton(cx, cy, cw, ch,
                mapping,
                () -> mapping == null ? KeybindSetting.NONE : KeyMappingHelper.getBoundKeyOf(mapping).getValue(),
                key -> {
                    if (mapping == null) return;
                    mapping.setKey(key == KeybindSetting.NONE ? InputConstants.UNKNOWN
                            : InputConstants.Type.KEYBOARD.getOrCreate(key));
                    KeyMapping.resetMapping();
                    screen.minecraftOptionsSave();
                }));
    }

    private int camera(Container into, int x, int y, int w) {
        y = SettingsBuilder.row(into, Erebus.client().cameraStyle, x, y, w, screen.roomW(), screen.roomH(),
                screen::rebuild);
        return cameraRecording(into, x, y, w);
    }

    /** What is recorded, and the buttons that record a style, build it, or delete it. */
    private int cameraRecording(Container pane, int px, int py, int pw) {
        boolean recording = CameraRecorder.recording();
        pane.add(new Drawable(px, py + 2, pw, 12, (ui, self, mx, my) ->
                ui.text(ui.ellipsize(CameraStyle.status(), self.width), self.x, self.y, recording ? ui.theme.accent() : ui.theme.dim())));
        py += 18;
        boolean narrow = pw < 220; // "Delete recording" doesn't fit in half of it
        int bw = narrow ? pw : Math.min(150, (pw - 6) / 2);
        pane.add(new Button(px, py, bw, 18,
                () -> CameraRecorder.recording() ? "Stop and build" : "Start recording",
                recording ? Button.Style.PRIMARY : Button.Style.SECONDARY, this::record));
        if (CameraStyle.profile() != null) {
            if (narrow) py += 21;
            pane.add(new Button(narrow ? px : px + bw + 6, py, bw, 18, "Delete recording", Button.Style.GHOST, this::deleteRecording));
        }
        return py + 26;
    }

    /** Starts recording, or stops and turns what was recorded into a style. */
    private void record() {
        if (!CameraRecorder.recording()) {
            CameraRecorder.start();
            Notifications.info("Camera style", "Recording. Turn the camera as you normally would, then return and press Stop and build.");
            screen.rebuild();
            return;
        }
        List<CameraSample> frames = CameraRecorder.snapshot();
        CameraRecorder.stop();
        Optional<CameraProfile> built = CameraStyle.learn(frames);
        if (built.isEmpty()) {
            // the frames are dropped and the style that was already there stays: a bad take never replaces a good one
            Notifications.message("Camera style", "Not enough movement in that recording. Turn the camera a few times like "
                    + "you would in a fight, then stop.", Notifications.Kind.WARNING);
        } else {
            CameraProfile p = built.get();
            Erebus.config().saveCamera();
            Erebus.client().cameraStyle.set("Recorded");
            Notifications.message("Camera style", "Saved " + p.flicks() + " flicks and " + p.tracking()
                    + " tracking turns from " + p.segments() + " turns. Modules now use this turn shape.",
                    Notifications.Kind.SUCCESS);
        }
        screen.rebuild();
    }

    /** Forgets the style, removes camera.json and puts every module back on its own settings. */
    private void deleteRecording() {
        CameraStyle.forget();
        Erebus.client().cameraStyle.set("Off");
        Erebus.config().saveCamera();
        Notifications.success("Camera style", "Recording deleted. Modules are back to their own camera settings.");
        screen.rebuild();
    }
}
