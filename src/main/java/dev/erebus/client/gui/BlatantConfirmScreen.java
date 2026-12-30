package dev.erebus.client.gui;

import dev.erebus.client.BlatantMode;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.TextBlock;
import dev.erebus.client.module.Module;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Colors;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The warning a player must answer before a Blatant module turns on. It names the module and what it will do, spells
 * out the risk in plain words, and offers only two answers: go back with nothing changed, or confirm and turn this one
 * module on for this server. Escape (or Cancel) counts as "no".
 */
public final class BlatantConfirmScreen extends UiScreen {
    private static final int W = 380, H = 220, TOP = 32;

    private final Module module;
    private final Screen parent;

    public BlatantConfirmScreen(Module module, Screen parent) {
        super(Component.literal("Confirm blatant module"));
        this.module = module;
        this.parent = parent;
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
    public void extractBackground(GuiGraphicsExtractor g) {
        g.fill(0, 0, width, height, 0x90000000);
    }

    @Override
    protected void build() {
        int x = 22, w = W - 44;
        TextBlock warning = root.add(new TextBlock(x, 56, w,
                "Blatant modules are open cheats with no attempt to look like a normal player. "
                        + "A server with an anticheat or rules against cheats will detect or ban you. "
                        + "Turn one on only on a server that allows it and has no anticheat.",
                TextBlock.Tone.TEXT));
        String own = module.shownWarning();
        root.add(new TextBlock(x, warning.bottom() + 12, w,
                module.name + ": " + module.description + (own == null ? "" : " " + own), TextBlock.Tone.DIM));

        int bh = 24, bw = 104;
        int by = H - 20 - bh;
        String yes = "Turn on " + module.name;
        int yw = Math.max(118, ui.width(yes) + 26);
        root.add(new Button(W - 22 - bw, by, bw, bh, "Cancel", Button.Style.SECONDARY,
                () -> BlatantMode.cancel(parent)));
        root.add(new Button(W - 22 - bw - 8 - yw, by, yw, bh, yes, Button.Style.PRIMARY,
                () -> BlatantMode.confirm(module, parent)));
    }

    @Override
    protected void renderFrame(Ui ui, int mx, int my) {
        Theme t = ui.theme;
        int r = t.radius;
        if (t.shadow) Render2D.shadow(ui.g, 0, 0, W, H, r, 10, ui.fade(0xA0000000));
        Render2D.roundRect(ui.g, 0, 0, W, H, r, ui.fade(t.background()));
        Render2D.roundRect(ui.g, 0, 0, W, TOP, r, ui.fade(Colors.mulAlpha(t.header(), 0.55f)), true, false);
        Render2D.roundRectBorder(ui.g, 0, 0, W, H, r, ui.fade(t.border()));
        // an amber line and warning sign: this is a warning, not a normal settings page
        ui.rect(0, TOP - 2, W, 2, Colors.withAlpha(Theme.WARN, 0xCC));
        ui.icon(Icon.WARNING, 22, 8, 14, Theme.WARN);
        ui.textBold("Turn on " + module.name + "?", 44, Ui.centerY(0, TOP - 2), t.text());
    }

    @Override
    public void onClose() {
        BlatantMode.cancel(parent);
    }
}
