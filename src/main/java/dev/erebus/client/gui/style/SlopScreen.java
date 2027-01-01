package dev.erebus.client.gui.style;

import dev.erebus.client.gui.MenuState;
import dev.erebus.client.gui.Touch;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.Switch;
import dev.erebus.client.gui.widget.TextBlock;
import dev.erebus.client.module.Module;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.render.font.Text;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

/**
 * Slop: what you get when you ask an AI for a beautiful, modern dashboard. A glass window full of gradients with a hero
 * banner, a row of big numbers nobody needs, a card for each module, and a sheet that slides in with the settings.
 */
final class SlopScreen extends StyleScreen {
    private static final int W = 664, H = 408, RAIL = 46, PAD = 14, CARD_GAP = 8, CARD_H = 52, SHEET = 236;

    private int x0, y0;
    /** How far the settings sheet is in. */
    private final Anim sheet = new Anim(0f, 13f);
    /** Seconds since it opened, for the lights drifting behind the glass. */
    private float time;

    SlopScreen() {
        super(MenuStyle.SLOP, Looks.SLOP);
    }

    @Override
    protected int minW() {
        return W + 24;
    }

    @Override
    protected int minH() {
        return H + 24;
    }

    @Override
    protected void build() {
        x0 = (areaW - W) / 2;
        y0 = (areaH - H) / 2;
        List<Section> all = sections();
        Section more = more();
        Section s = MORE.equals(sectionId()) ? more : picked(all);
        rail(all, more, s);
        int x = x0 + RAIL + PAD, w = W - RAIL - 2 * PAD;
        if (page != null) {
            head(entry(page).label(), x, w);
            addPage(root, page, x0 + RAIL + 2, y0 + 42, W - RAIL - 4, H - 50);
            return;
        }
        hero(x, w);
        stats(x, y0 + 84, w);
        pills(all, more, s, x, y0 + 130, w);
        cards(s, x, y0 + 152, w);
        sheet.target(opened == null ? 0f : 1f);
        if (opened == null) sheet.snap(0f);
        else sheet(opened);
    }

    private static int accent(Ui ui, float t) {
        return ui.theme.gradient(t);
    }

    /** A rounded shape filled from the accent to the second accent, left to right. */
    private static void gradient(Ui ui, int x, int y, int w, int h, int r, float alpha) {
        int from = Colors.mulAlpha(ui.theme.accent(), alpha), to = Colors.mulAlpha(ui.theme.accent2(), alpha);
        r = Math.min(r, Math.min(w, h) / 2);
        // the rounded ends in one color each, and the gradient in between
        ui.g.enableScissor(x, y, x + r, y + h);
        ui.round(x, y, 2 * r + 2, h, r, from);
        ui.g.disableScissor();
        ui.g.enableScissor(x + w - r, y, x + w, y + h);
        ui.round(x + w - 2 * r - 2, y, 2 * r + 2, h, r, to);
        ui.g.disableScissor();
        Render2D.gradientH(ui.g, x + r, y, w - 2 * r, h, ui.fade(from), ui.fade(to));
    }

    /** The four-pointed sparkle that says an AI was here. */
    private static void sparkle(Ui ui, float cx, float cy, float size, int color) {
        ui.g.pose().pushMatrix();
        ui.g.pose().translate(cx, cy);
        ui.g.pose().scale(size / 12f, size / 12f);
        for (int i = -12; i <= 12; i++) {
            float t = 1f - Math.abs(i) / 12f;
            int half = Math.round(12 * t * t * t);
            ui.rect(-half, i, 2 * half + 1, 1, color);
        }
        ui.g.pose().popMatrix();
    }

    private static void big(Ui ui, String s, int x, int y, float size, int from, int to) {
        ui.g.pose().pushMatrix();
        ui.g.pose().translate(x, y);
        ui.g.pose().scale(size, size);
        ui.gradientText(s, 0, 0, from, to, true);
        ui.g.pose().popMatrix();
    }

    private static void small(Ui ui, String s, int x, int y, int color) {
        ui.g.pose().pushMatrix();
        ui.g.pose().translate(x, y);
        ui.g.pose().scale(0.8f, 0.8f);
        ui.text(s, 0, 0, color);
        ui.g.pose().popMatrix();
    }

    /** The icons down the left side. */
    private void rail(List<Section> all, Section more, Section open) {
        int y = y0 + 44, pitch = Math.min(34, (H - 90) / Math.max(1, all.size()));
        for (Section s : all) {
            root.add(railIcon(s, open, y));
            y += pitch;
        }
        root.add(railIcon(more, open, y0 + H - 40));
        root.add(new Spot(x0 + 10, y0 + 12, 26, 24, (ui, at, h) -> sparkle(ui, at.x + 13, at.y + 11,
                10 + 1.5f * (float) Math.sin(time * 2), accent(ui, 0.5f + 0.5f * (float) Math.sin(time)))));
    }

    private Spot railIcon(Section s, Section open, int y) {
        return new Spot(x0 + 9, y, 28, 28, (ui, at, h) -> {
            boolean on = s.id().equals(open.id()) && (page == null || s.id().equals(MORE));
            if (on) gradient(ui, at.x, at.y, 28, 28, 9, 1f);
            else ui.round(at.x, at.y, 28, 28, 9, Colors.withAlpha(0xFFFFFF, Math.round(0x1A * h)));
            ui.icon(s.icon(), at.x + 8, at.y + 8, 12, on ? 0xFFFFFFFF
                    : Colors.lerp(ui.theme.dim(), ui.theme.text(), h));
        }).click(() -> pick(s.id())).tip(s.label());
    }

    private void head(String title, int x, int w) {
        root.add(new Spot(x - 4, y0 + 12, 24, 22, (ui, at, h) -> ui.icon(Icon.CHEVRON_LEFT, at.x + 6, at.y + 6, 10,
                Colors.lerp(ui.theme.dim(), ui.theme.text(), h))).click(this::back).tip("Back"));
        root.add(new Spot(x + 22, y0 + 12, w - 22, 22, (ui, at, h) ->
                big(ui, title, at.x, at.y + 4, 1.5f, ui.theme.text(), ui.theme.accent2())));
    }

    private void hero(int x, int w) {
        String name = minecraft.getUser().getName();
        root.add(new Spot(x, y0 + 12, 130, 14, (ui, at, h) -> {
            String tag = "NEXT-GEN EXPERIENCE";
            int tw = Math.round(ui.width(tag) * 0.8f) + 24;
            gradient(ui, at.x, at.y, tw, 14, 7, 0.28f);
            ui.border(at.x, at.y, tw, 14, 7, Colors.withAlpha(ui.theme.accent2(), 0x70));
            sparkle(ui, at.x + 9, at.y + 7, 4, ui.theme.accent2());
            small(ui, tag, at.x + 17, at.y + 4, ui.theme.text());
        }));
        root.add(new Spot(x, y0 + 32, w - 190, 44, (ui, at, h) -> {
            big(ui, ui.ellipsize("Welcome back, " + name, 210), at.x, at.y, 1.9f, ui.theme.text(), ui.theme.accent2());
            ui.text("Seamlessly elevate your gameplay with " + modules() + " powerful modules.", at.x, at.y + 24,
                    ui.theme.dim());
        }));
        root.add(searchField(x + w - 176, y0 + 14, 176, 22, "Search anything...").icon(Icon.SEARCH));
    }

    /** Three big numbers, one of them with a bar. */
    private void stats(int x, int y, int w) {
        int gap = CARD_GAP, sw = (w - 2 * gap) / 3;
        int all = modules(), on = modulesOn();
        int starred = (int) sections().stream().filter(s -> s.id().equals(FAVORITES)).mapToLong(s -> s.tiles().size())
                .sum();
        stat(x, y, sw, 0f, Icon.BOLT, on, "Active now", on / (float) Math.max(1, all));
        stat(x + sw + gap, y, sw, 0.5f, Icon.GRID, all, "Total modules", 1f);
        stat(x + 2 * (sw + gap), y, sw, 1f, Icon.HEART, starred, "Favorites", Math.min(1f, starred / 12f));
    }

    private void stat(int x, int y, int w, float shade, Icon icon, int number, String label, float bar) {
        root.add(new Spot(x, y, w, 38, (ui, at, h) -> {
            glass(ui, at, h);
            ui.round(at.x + 8, at.y + 8, 22, 22, 7, Colors.withAlpha(accent(ui, shade), 0x38));
            ui.icon(icon, at.x + 14, at.y + 14, 10, accent(ui, shade));
            big(ui, String.valueOf(number), at.x + 38, at.y + 6, 1.5f, ui.theme.text(), ui.theme.text());
            small(ui, label, at.x + 38, at.y + 24, ui.theme.dim());
            int bw = at.width - 112, bx = at.right() - bw - 10;
            ui.round(bx, at.y + 17, bw, 4, 2, ui.theme.track());
            if (bar > 0) gradient(ui, bx, at.y + 17, Math.max(4, Math.round(bw * bar)), 4, 2, 1f);
        }));
    }

    private static void glass(Ui ui, Spot at, float h) {
        if (h > 0.01f) {
            Render2D.shadow(ui.g, at.x, at.y, at.width, at.height, 10, 6,
                    ui.fade(Colors.withAlpha(ui.theme.accent(), Math.round(0x70 * h))));
        }
        ui.round(at.x, at.y, at.width, at.height, 10, Colors.lerp(ui.theme.surface(), ui.theme.surfaceHover(), h));
        ui.border(at.x, at.y, at.width, at.height, 10, Colors.lerp(ui.theme.surfaceBorder(),
                Colors.withAlpha(ui.theme.accent2(), 0xA0), h));
    }

    /** The sections once more, as pills, because there can't be too many ways to get around. */
    private void pills(List<Section> all, Section more, Section open, int x, int y, int w) {
        List<Section> shown = new ArrayList<>(all);
        shown.add(more);
        for (Section s : shown) {
            int pw = Text.width(s.label()) + 16;
            if (x + pw > x0 + W - PAD) return;
            root.add(new Spot(x, y, pw, 16, (ui, at, h) -> {
                boolean on = s.id().equals(open.id()) && !searching();
                if (on) gradient(ui, at.x, at.y, at.width, at.height, 8, 1f);
                else ui.round(at.x, at.y, at.width, at.height, 8, Colors.lerp(ui.theme.surface(),
                        ui.theme.surfaceHover(), h));
                ui.textCentered(s.label(), at.x + at.width / 2, Ui.centerY(at.y, at.height),
                        on ? 0xFFFFFFFF : Colors.lerp(ui.theme.dim(), ui.theme.text(), h));
            }).click(() -> pick(s.id())));
            x += pw + 5;
        }
    }

    private void cards(Section s, int x, int y, int w) {
        List<Tile> tiles = searching() ? found() : s.tiles();
        ScrollPanel list = root.add(new ScrollPanel(x - 6, y, w + 12, y0 + H - 10 - y));
        list.key = "slop:" + (searching() ? "search" : s.id());
        int top = y + 4;
        if (!searching() && note(s) != null) {
            TextBlock warn = list.add(new TextBlock(x + 2, top, w, note(s), TextBlock.Tone.DIM));
            top = warn.bottom() + 8;
        }
        if (tiles.isEmpty()) {
            emptyState(list, x, y, w, 180, Icon.SEARCH, "No results", "Even AI has its limits. Try another word.");
            return;
        }
        int columns = Touch.size(3, 2), cw = (w - (columns - 1) * CARD_GAP) / columns;
        for (int i = 0; i < tiles.size(); i++) {
            Tile t = tiles.get(i);
            float shade = i % columns / (float) (columns - 1);
            int cx = x + i % columns * (cw + CARD_GAP), cy = top + i / columns * (CARD_H + CARD_GAP);
            list.add(new Spot(cx, cy, cw, CARD_H, (ui, at, h) -> card(ui, at, h, t, shade)).press(b -> press(t, b)));
            if (t.module() != null) {
                list.add(new Spot(cx + cw - 26, cy + CARD_H - 20, 22, 16, (ui, at, h) -> ui.icon(Icon.SLIDERS,
                        at.x + 7, at.y + 4, 8, Colors.lerp(ui.theme.dim(), ui.theme.accent2(), h)))
                        .click(() -> open(t.module())).tip("Settings"));
            }
        }
    }

    private static void card(Ui ui, Spot at, float h, Tile t, float shade) {
        glass(ui, at, h);
        boolean on = t.on().getAsBoolean();
        if (on) gradient(ui, at.x, at.y, at.width, at.height, 10, 0.16f);
        if (on) gradient(ui, at.x + 9, at.y + 9, 22, 22, 7, 1f);
        else ui.round(at.x + 9, at.y + 9, 22, 22, 7, Colors.withAlpha(accent(ui, shade), 0x30));
        ui.icon(t.icon(), at.x + 15, at.y + 15, 10, on ? 0xFFFFFFFF : accent(ui, shade));
        boolean module = t.module() != null;
        int room = at.width - 38 - (module ? 32 : 8);
        ui.textBold(Text.ellipsize(t.label(), room, true), at.x + 38, at.y + 10,
                ui.theme.text());
        if (module && MenuState.favorite(t.id())) small(ui, "Favorite", at.x + 38, at.y + 21, ui.theme.accent2());
        else small(ui, on ? "Active" : module ? "Ready" : "Open", at.x + 38, at.y + 21,
                on ? ui.theme.accent2() : Colors.mulAlpha(ui.theme.dim(), 0.8f));
        if (module) Switch.draw(ui, at.right() - 30, at.y + 10, 22, 12, on, on ? 1f : 0f, false);
        if (t.tip() != null) {
            small(ui, ui.ellipsize(t.tip(), Math.round((at.width - 34) / 0.8f)), at.x + 9, at.y + 38,
                    Colors.mulAlpha(ui.theme.dim(), 0.8f));
        }
    }

    /** A module's settings, in a sheet that comes in from the right. */
    private void sheet(Module m) {
        root.add(new Spot(x0, y0, W, H, (ui, at, h) -> ui.round(at.x, at.y, at.width, at.height, 16,
                Colors.withAlpha(0, Math.round(0x8C * sheet.get())))).press(b -> {
                    open(null);
                    return true;
                }));
        int x = x0 + W - SHEET - 8, y = y0 + 8, h = H - 16;
        Container panel = root.add(new Container() {
            @Override
            public void render(Ui ui, int mx, int my) {
                float in = sheet.update(ui.dt);
                float off = (1f - in) * 40f;
                float before = ui.alpha;
                ui.alpha *= in;
                ui.g.pose().pushMatrix();
                ui.g.pose().translate(off, 0);
                Render2D.shadow(ui.g, this.x, this.y, width, height, 14, 12,
                        ui.fade(Colors.withAlpha(ui.theme.accent(), 0x80)));
                ui.round(this.x, this.y, width, height, 14, Colors.withAlpha(ui.theme.header(), 0xFC));
                ui.border(this.x, this.y, width, height, 14, Colors.withAlpha(ui.theme.accent2(), 0x80));
                super.render(ui, mx, my);
                ui.g.pose().popMatrix();
                ui.alpha = before;
            }

            @Override
            public boolean mouseClicked(Ui ui, double mx, double my, int button) {
                return super.mouseClicked(ui, mx, my, button) || contains(mx, my);
            }
        });
        panel.bounds(x, y, SHEET, h);
        panel.add(new Spot(x + 12, y + 12, SHEET - 24, 26, (ui, at, hover) -> {
            gradient(ui, at.x, at.y, 26, 26, 8, 1f);
            ui.icon(m.icon(), at.x + 7, at.y + 7, 12, 0xFFFFFFFF);
            ui.textBold(ui.ellipsize(m.label(), 110), at.x + 34, at.y + 4, ui.theme.text());
            small(ui, m.category.label, at.x + 34, at.y + 16, ui.theme.accent2());
        }));
        panel.add(new Switch(x + SHEET - 62, y + 17, m::isEnabled, m::setEnabled));
        panel.add(new Spot(x + SHEET - 27, y + 16, 18, 18, (ui, at, hover) -> ui.icon(Icon.CLOSE, at.x + 5, at.y + 5, 8,
                Colors.lerp(ui.theme.dim(), ui.theme.text(), hover))).click(() -> open(null)));
        ScrollPanel body = panel.add(new ScrollPanel(x, y + 46, SHEET, h - 54));
        body.key = "slop:module:" + m.name;
        TextBlock about = body.add(new TextBlock(x + 12, y + 48, SHEET - 26, m.description, TextBlock.Tone.DIM));
        SettingRows.build(this, body, m, x + 12, about.bottom() + 10, SHEET - 28, true);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        int a = Math.round(0x66 * shown());
        g.fillGradient(0, 0, width, height, Colors.withAlpha(0x0B0620, a), Colors.withAlpha(0x1A0626, a));
    }

    @Override
    protected void renderFrame(Ui ui, int mx, int my) {
        time += ui.dt;
        int r = ownLook() ? 16 : ui.theme.radius;
        Render2D.shadow(ui.g, x0, y0, W, H, r, 20, ui.fade(Colors.withAlpha(ui.theme.accent(), 0x90)));
        ui.round(x0, y0, W, H, r, ui.theme.background());
        // colored light behind the glass, drifting about
        ui.g.enableScissor(x0 + 1, y0 + 1, x0 + W - 1, y0 + H - 1);
        light(ui, x0 + 120 + 40 * (float) Math.sin(time * 0.3), y0 + 30, 150, ui.theme.accent());
        light(ui, x0 + W - 110, y0 + 90 + 40 * (float) Math.cos(time * 0.25), 130, ui.theme.accent2());
        light(ui, x0 + 300 + 60 * (float) Math.cos(time * 0.2), y0 + H, 150, accent(ui, 0.35f));
        ui.g.disableScissor();
        ui.border(x0, y0, W, H, r, ui.theme.border());
        // the thin bright line along the top edge that every one of these has
        Render2D.gradientH(ui.g, x0 + 60, y0, W / 2 - 60, 1, ui.fade(Colors.withAlpha(ui.theme.accent(), 0)),
                ui.fade(ui.theme.accent2()));
        Render2D.gradientH(ui.g, x0 + W / 2, y0, W / 2 - 60, 1, ui.fade(ui.theme.accent2()),
                ui.fade(Colors.withAlpha(ui.theme.accent(), 0)));
        ui.rect(x0 + RAIL, y0 + 12, 1, H - 24, ui.theme.surfaceBorder());
    }

    /** A soft round light: a stack of ever smaller faint discs. */
    private static void light(Ui ui, float cx, float cy, int radius, int color) {
        for (int i = 0; i < 10; i++) {
            int r = radius - i * radius / 10;
            Render2D.circle(ui.g, Math.round(cx), Math.round(cy), r, ui.fade(Colors.withAlpha(color, 5)));
        }
    }
}
