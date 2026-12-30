package dev.erebus.client.gui;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.Erebus;
import dev.erebus.client.LegacyMode;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.TextBlock;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.world.MapModule;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Colors;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Big buttons that turn your favorite modules on and off, so one key (or the pause screen, without any) does the work
 * of a key per module. What is on but not a favorite comes after them, so it can be turned off here too.
 */
public final class QuickPanelScreen extends UiScreen {
    private static final int W = 400, H = 236, TOP = 30, PAD = 10, GAP = 6, COLUMNS = 3, TILE = 40;
    /** Where the modules' part was scrolled to, for the next time. */
    private static final java.util.Map<String, Float> SCROLLS = new java.util.HashMap<>();
    /** The modules shown, picked once: one turned off here keeps its place. */
    private final List<Module> shown;

    public QuickPanelScreen() {
        super(Component.literal("Quick panel"));
        shown = pick(Erebus.modules().favorites(LegacyMode.active()), Erebus.modules().all());
    }

    /** The favorites, then what else is on. Only available modules are ever in either list. */
    static List<Module> pick(List<Module> favorites, List<Module> all) {
        List<Module> out = new ArrayList<>(favorites);
        for (Module m : all) if (m.isEnabled() && !out.contains(m)) out.add(m);
        return out;
    }

    @Override
    protected int designWidth() {
        return W;
    }

    @Override
    protected int designHeight() {
        return H;
    }

    @Override
    protected float userScale() {
        return Erebus.client().uiScale.floatValue() * (Touch.on() ? 1.25f : 1f);
    }

    @Override
    protected java.util.Map<String, Float> keptScrolls() {
        return SCROLLS;
    }

    @Override
    protected void build() {
        int right = W - PAD;
        right = head(right, "", Icon.CLOSE, this::onClose);
        right = head(right, "Map", Icon.MAP, MapModule::openFullMap);
        head(right, "Menu", Icon.SLIDERS, Menus::open);
        if (shown.isEmpty()) {
            root.add(new TextBlock(PAD + 6, TOP + 14, W - 2 * PAD - 12,
                    "Star a module and it gets a button here. In the "
                    + "dropdown menu, middle-click it, or in Touch mode open its settings and turn on Favorite. In the "
                    + "window, use the star on its row.", TextBlock.Tone.DIM));
            return;
        }
        ScrollPanel list = root.add(new ScrollPanel(PAD, TOP + 6, W - 2 * PAD + 6, H - TOP - 12)).key("quick");
        int w = (W - 2 * PAD - (COLUMNS - 1) * GAP) / COLUMNS;
        for (int i = 0; i < shown.size(); i++) {
            list.add(new Tile(PAD + i % COLUMNS * (w + GAP), TOP + 6 + i / COLUMNS * (TILE + GAP), w, shown.get(i)));
        }
    }

    private int head(int right, String label, Icon icon, Runnable run) {
        int w = label.isEmpty() ? 22 : ui.width(label) + 28;
        root.add(new Button(right - w, 5, w, 20, label, Button.Style.GHOST, run).icon(icon));
        return right - w - 4;
    }

    @Override
    protected void renderFrame(Ui ui, int mx, int my) {
        Theme t = ui.theme;
        if (t.shadow) Render2D.shadow(ui.g, 0, 0, W, H, t.radius, 10, ui.fade(0xA0000000));
        Render2D.roundRect(ui.g, 0, 0, W, H, t.radius, ui.fade(t.background()));
        Render2D.roundRect(ui.g, 0, 0, W, TOP, t.radius, ui.fade(Colors.mulAlpha(t.header(), 0.55f)), true, false);
        Render2D.roundRectBorder(ui.g, 0, 0, W, H, t.radius, ui.fade(t.border()));
        ui.textBold("Quick panel", PAD + 4, Ui.centerY(0, TOP), t.text());
    }

    /** The key that opened it closes it again. */
    @Override
    protected boolean onKey(int key, int modifiers) {
        if (Erebus.quickKey() == null || !KeybindSetting.isBindable(key)
                || KeyMappingHelper.getBoundKeyOf(Erebus.quickKey()).getValue() != key) return false;
        onClose();
        return true;
    }

    @Override
    public void onClose() {
        Erebus.config().save();
        super.onClose();
    }

    /** A module's button: filled while it is on. */
    private static final class Tile extends Widget {
        private final Module module;

        Tile(int x, int y, int w, Module module) {
            bounds(x, y, w, TILE);
            this.module = module;
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            boolean on = module.isEnabled(), hot = contains(mx, my);
            if (hot) ui.cursor(CursorTypes.POINTING_HAND);
            int r = ui.rowRadius();
            ui.round(x, y, width, height, r, on ? ui.theme.accent() : hot ? ui.theme.hover() : ui.theme.surface());
            if (!on) ui.border(x, y, width, height, r, ui.theme.surfaceBorder());
            int color = on ? ui.theme.onAccent() : ui.theme.text();
            ui.icon(module.icon(), x + 9, y + (height - 12) / 2f, 12, color);
            int left = x + 28;
            ui.text(ui.ellipsize(module.label(), right() - left - 6), left, y + 10, color);
            ui.text(on ? "On" : "Off", left, y + 22, on ? color : ui.theme.dim());
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (button != 0 || !contains(mx, my)) return false;
            module.toggle();
            return true;
        }
    }
}
