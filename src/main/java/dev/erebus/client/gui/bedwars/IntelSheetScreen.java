package dev.erebus.client.gui.bedwars;

import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.UiScreen;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.module.combat.FireballDeflect;
import dev.erebus.client.module.misc.BedwarsIntel;
import dev.erebus.client.module.misc.bedwars.IntelModel;
import dev.erebus.client.module.misc.bedwars.SheetCloseRules;
import dev.erebus.client.module.misc.bedwars.SheetLayout;
import dev.erebus.client.module.misc.bedwars.TeamIntel;
import dev.erebus.client.module.misc.bedwars.ThreatRules;
import dev.erebus.client.module.movement.AntiVoid;
import dev.erebus.client.util.Colors;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/**
 * The Bedwars Intel sheet: a full-screen, scrollable document drawn from {@link SheetLayout} live every frame, in the
 * client's own look. A normal screen, so the mouse is free and movement and combat input stop while it is open. It
 * closes on Escape, on the sheet's own key again, or when {@link SheetCloseRules} says so: a fireball on its way to
 * you, a fall into the void, or the collector turned off. With no BedWars match seen it says so and shows what it has.
 */
public final class IntelSheetScreen extends UiScreen {
    private static final int HEADER = 30;
    private static final int FOOTER = 18;
    private static final int PAD = 12;
    private static final int LINE_H = 11;
    private static final int BAR_W = 90;
    private static final int INDENT = 9;

    public IntelSheetScreen() {
        super(Component.literal("Bedwars Intel"));
    }

    @Override
    protected boolean fullWindow() {
        return true;
    }

    @Override
    protected int designWidth() {
        return width;
    }

    @Override
    protected int designHeight() {
        return height;
    }

    @Override
    protected void build() {
        int top = HEADER;
        int h = Math.max(1, height - HEADER - FOOTER);
        int w = Math.max(1, width - PAD * 2 - 6);
        ScrollPanel panel = root.add(new ScrollPanel(PAD, top, w, h).key("intel"));
        panel.paddingBottom = 14;
        // one drawable holding the whole document: its height follows the lines every frame, so scrolling keeps up
        panel.add(new Drawable(PAD, top, w, 1, (ui, self, mx, my) -> paint(ui, self)));
    }

    private void paint(Ui ui, Drawable self) {
        long now = System.currentTimeMillis();
        IntelModel model = BedwarsIntel.model();
        int y = self.y;
        List<SheetLayout.Line> lines;
        if (model == null) {
            lines = List.of(new SheetLayout.Line("Bedwars Intel is off", SheetLayout.COLOUR_DIM, 0,
                    SheetLayout.Kind.TEXT));
        } else {
            TeamIntel yours = model.yourTeam();
            Vec3 bed = yours != null && yours.bedPos != null ? Vec3.atCenterOf(yours.bedPos.value()) : null;
            List<ThreatRules.Score> scores = new ArrayList<>();
            for (TeamIntel t : model.teams()) scores.add(ThreatRules.score(t, yours, bed, now));
            List<ThreatRules.Suggestion> suggestions = ThreatRules.suggest(scores, yours, model, now);
            lines = SheetLayout.build(model, scores, suggestions, now);
        }
        if (!BedwarsIntel.inMatch()) {
            ui.text("No BedWars match seen yet", self.x, y, ui.theme.dim());
            y += LINE_H + 2;
        }
        for (SheetLayout.Line l : lines) {
            int x = self.x + l.indent() * INDENT;
            switch (l.kind()) {
                case TITLE, HEADING -> ui.textBold(l.text(), x, y, l.colour());
                case BAR -> {
                    double v = fraction(l.text());
                    ui.round(x, y + 2, BAR_W, 5, 2, Colors.withAlpha(ui.theme.track(), 0xFF));
                    ui.round(x, y + 2, Math.max(1, (int) Math.round(BAR_W * v)), 5, 2, l.colour());
                    ui.text(l.text(), x + BAR_W + 6, y, l.colour());
                }
                case DIAGRAM -> ui.text(l.text(), x, y, Colors.withAlpha(ui.theme.text(), 0xC0));
                default -> ui.text(l.text(), x, y, l.colour());
            }
            y += LINE_H;
        }
        self.height = Math.max(1, y - self.y + 4);
    }

    private static double fraction(String text) {
        try {
            return Math.max(0, Math.min(1, Double.parseDouble(text)));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        if (SheetCloseRules.shouldClose(FireballDeflect.threatened(), AntiVoid.needs(), BedwarsIntel.model() == null)) {
            close();
            return;
        }
        super.render(g, mouseX, mouseY, delta);
    }

    @Override
    protected void renderFrame(Ui ui, int mx, int my) {
        ui.rect(0, 0, width, height, 0xF2101117);
        ui.rect(0, 0, width, HEADER - 6, Colors.withAlpha(ui.theme.header(), 0xF0));
        ui.textBold("Bedwars Intel", PAD, 9, ui.theme.text());
        ui.text("I or Esc to close · scroll to read", PAD, height - 13, ui.theme.dim());
    }

    @Override
    protected boolean onKey(int key, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_I) {
            close();
            return true;
        }
        return false;
    }

    private void close() {
        if (minecraft != null) minecraft.setScreen(null);
    }
}
