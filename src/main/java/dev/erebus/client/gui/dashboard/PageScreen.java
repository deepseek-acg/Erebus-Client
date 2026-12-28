package dev.erebus.client.gui.dashboard;

import dev.erebus.client.Erebus;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.UiScreen;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.Switch;
import dev.erebus.client.gui.widget.TextBlock;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Colors;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * A menu that can show the Client pages: the window, or the dropdown menu with a page as one of its panels. Has what
 * the pages build themselves from, and the ways out of them.
 */
public abstract class PageScreen extends UiScreen {
    protected PageScreen(Component title) {
        super(title);
    }

    /** A Client page as a menu lists it, and how to make it. */
    public record Entry(String id, String label, Icon icon, Function<PageScreen, Page> open) {
    }

    /** The Client pages of a side, in order. The legacy side has a look of its own, so no Theme. */
    public static List<Entry> clientEntries(boolean legacy) {
        List<Entry> all = new ArrayList<>(List.of(
                new Entry("messages", "Messages", Icon.INFO, MessagesPage::new),
                new Entry(HudPage.ID, "HUD", Icon.GRID, HudPage::new),
                new Entry(ThemePage.ID, "Theme", Icon.DROP, ThemePage::new),
                new Entry(ClientPage.ID, "Client settings", Icon.SLIDERS, ClientPage::new),
                new Entry(ModuleSetsPage.ID, "Module Sets", Icon.FLAG, ModuleSetsPage::new),
                new Entry(MacroEditorPage.ID, "Macro Editor", Icon.RESET, MacroEditorPage::new),
                new Entry("share", "Share settings", Icon.COPY, SharePage::new),
                new Entry("terminal", "Terminal", Icon.CHEVRON_RIGHT, TerminalPage::new)));
        if (legacy) all.removeIf(e -> e.id().equals(ThemePage.ID));
        return all;
    }

    /** How wide a page's left column is. */
    public abstract int listWidth();

    /** The room a color picker or a menu opened from a page has. */
    public int roomW() {
        return designWidth();
    }

    public int roomH() {
        return designHeight();
    }

    public void openHudEditor() {
        Erebus.config().save();
        minecraft.setScreen(new dev.erebus.client.gui.hud.HudEditorScreen(this));
    }

    /** Opens the macro sandbox fullscreen, on {@code macro} (or the first one when null), like the map does. */
    public void openMacroEditor(dev.erebus.client.macro.Macro macro) {
        Erebus.config().save();
        minecraft.setScreen(new dev.erebus.client.gui.macro.MacroEditorScreen(this, macro));
    }

    /** What the terminal was asked to show goes over everything. */
    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        EggShow.render(g, Erebus.theme(), minecraft.getWindow().getGuiScale());
    }

    /** Opens a menu at a point of the page, kept on the screen. */
    public void openMenu(dev.erebus.client.gui.widget.ContextMenu menu, int x, int y) {
        menu.openAt(ui, x, y, designWidth(), designHeight());
    }

    public ScrollPanel listPanel(Container root, int x, int y, int w, int h) {
        return root.add(new ScrollPanel(x, y, w, h));
    }

    /** Inset of the left column's cards from the content area's left edge. */
    private static final int CARD_INSET = 8;
    /** Right gutter a card list keeps for its scroll bar, so the bar never sits on a card's border. */
    private static final int CARD_GUTTER = 5;

    /** Left edge of the cards in a page whose content starts at {@code contentX}. */
    public static int cardX(int contentX) {
        return contentX + CARD_INSET;
    }

    /** Width of a card in the left column. Buttons above a card list use it too, so their edges line up. */
    public int cardWidth() {
        return listWidth() - CARD_INSET * 2 - CARD_GUTTER;
    }

    /** The scrolling list of cards in the left column, starting at {@code y} and {@code h} tall. */
    public ScrollPanel cardList(Container root, int contentX, int y, int h, String key) {
        ScrollPanel list = root.add(new ScrollPanel(cardX(contentX), y, listWidth() - CARD_INSET * 2, h));
        list.key = key;
        return list;
    }

    /** Pane title with an optional category chip and enable switch. Returns the y below it. */
    public int paneHeader(Container into, int x, int y, int w, String title, Supplier<String> chip,
                          BooleanSupplier on, Consumer<Boolean> set) {
        into.add(new Drawable(x, y, w, 24, (ui, self, mx, my) -> {
            String c = chip == null ? null : chip.get();
            int chipW = c == null ? 0 : ui.width(c) + 7;
            int tx = self.x;
            int tw = ui.textBold(ui.ellipsize(title, self.width - (on != null ? 118 : 30) - chipW),
                    tx, self.y + 5, ui.theme.text());
            if (c != null) ui.text(c, tx + tw + 7, self.y + 5, ui.theme.dim());
            ui.rect(self.x, self.y + 19, self.width, 1, Colors.mulAlpha(ui.theme.divider(), 0.7f));
        }));
        if (on != null) into.add(new Switch(x + w - Switch.W - 2, y + 1, on, set));
        return y + 30;
    }

    /** An amber warning box under a module's description. */
    public int warning(Container into, int x, int y, int w, String text) {
        java.util.List<String> lines = ui.wrap(text, w - 36);
        int h = lines.size() * 11 + 12;
        int accent = Theme.WARN;
        into.add(new Drawable(x, y, w, h, (ui, self, mx, my) -> {
            int r = ui.smallRadius();
            ui.round(self.x, self.y, self.width, self.height, r, Colors.withAlpha(accent, 0x20));
            ui.border(self.x, self.y, self.width, self.height, r, Colors.withAlpha(accent, 0x66));
            ui.warningSign(self.x + 7, self.y + 6, accent); // about 10 wide, leaving the text 3 past its base
            int ly = self.y + 6;
            int color = Colors.lerp(ui.theme.text(), accent, 0.5f);
            for (String line : lines) {
                ui.text(line, self.x + 20, ly, color);
                ly += 11;
            }
        }));
        return y + h + 8;
    }

    public int paragraph(Container into, int x, int y, int w, String text) {
        if (text == null || text.isBlank()) return y;
        TextBlock tb = into.add(new TextBlock(x, y, w, text, TextBlock.Tone.DIM));
        return tb.bottom() + 10;
    }

    public void emptyState(Container into, int x, int y, int w, int h, Icon icon, String title, String body) {
        into.add(new Drawable(x, y, w, h, (ui, self, mx, my) -> {
            List<String> lines = ui.wrap(body, Math.min(260, self.width - 40));
            int blockH = 30 + 16 + lines.size() * 11;
            int top = self.y + (self.height - blockH) / 2;
            int cx = self.x + self.width / 2;
            int r = ui.rowRadius();
            ui.round(cx - 13, top, 26, 26, r, ui.theme.tile());
            ui.border(cx - 13, top, 26, 26, r, ui.theme.surfaceBorder());
            ui.icon(icon, cx - 5.5f, top + 7, 12, ui.theme.accent());
            ui.textCentered(title, cx, top + 36, ui.theme.text());
            int ly = top + 52;
            for (String line : lines) {
                ui.textCentered(line, cx, ly, ui.theme.dim());
                ly += 11;
            }
        }));
    }

    /** Label on the left, {@code control} placed by the caller on the right. */
    public void label(Container into, int x, int y, int w, int h, String text) {
        into.add(new Drawable(x, y, w, h, (ui, self, mx, my) ->
                ui.text(ui.ellipsize(text, self.width), self.x, Ui.centerY(self.y, self.height) - 1, ui.theme.text())));
    }

    public void minecraftOptionsSave() {
        minecraft.options.save();
    }
}
