package dev.erebus.client.gui.dashboard;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.Erebus;
import dev.erebus.client.gui.MenuBackdropRenderer;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.UiScreen;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.Switch;
import dev.erebus.client.gui.widget.TextBlock;
import dev.erebus.client.gui.widget.TextField;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.render.brand.ErebusLogo;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.InputQuirks;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The main Erebus window: brand bar with search, a sidebar of pages, a list column and a settings
 * pane. Opened with the menu key (Right Shift by default).
 */
public final class DashboardScreen extends UiScreen {
    public static final int W = 660;
    public static final int H = 400;
    public static final int TOP = 34;
    public static final int SIDE = 120;
    public static final int LIST = 264;

    private static String lastPageId = "combat";
    /** Where everything was when the menu was last closed (this session): scroll positions, and what each page had picked. */
    private static final java.util.Map<String, Float> SCROLLS = new java.util.HashMap<>();
    /** What each page last picked (a module, a HUD element, a macro...), remembered until the game closes. */
    public static final java.util.Map<String, String> PICKED = new java.util.HashMap<>();

    private final List<Page> modulePages = new ArrayList<>();
    private final List<Page> clientPages = new ArrayList<>();
    private final ModulesPage searchPage;
    private final ThemePage themePage;
    private Page current;
    private String search = "";
    private TextField searchField;
    /** 0 closed, 1 open; a spring, so the window lands with a little give. */
    private final dev.erebus.client.util.Spring open = new dev.erebus.client.util.Spring(0f, 300f, 26f);
    private boolean closing;
    /** The page built this frame, so the frame knows whether it had anything to list. */
    private Page builtPage;

    public DashboardScreen() {
        super(Component.translatable("erebus.screen.dashboard"));
        for (Category c : Category.values()) modulePages.add(new ModulesPage(this, c));
        clientPages.add(new MessagesPage(this));
        clientPages.add(new HudPage(this));
        themePage = new ThemePage(this);
        clientPages.add(themePage);
        clientPages.add(new ClientPage(this));
        clientPages.add(new MacroEditorPage(this));
        clientPages.add(new SharePage(this));
        clientPages.add(new TerminalPage(this));
        searchPage = new ModulesPage(this, null);
        String wanted = Erebus.client().rememberPage.get() ? lastPageId : "combat";
        current = modulePages.get(0);
        for (Page p : allPages()) {
            if (p.id().equals(wanted)) current = p;
        }
        open.target(1f);
    }

    private List<Page> allPages() {
        List<Page> all = new ArrayList<>(modulePages);
        all.addAll(clientPages);
        return all;
    }

    public String search() {
        return search;
    }

    public void show(Page page) {
        if (page != current) {
            pageIn.snap(0f);
            page.onShown();
        }
        pageIn.target(1f);
        current = page;
        lastPageId = page.id();
        search = "";
        rebuild();
    }

    /** Closes the menu and opens the full map. */
    private void openMap() {
        onClose();
        dev.erebus.client.module.world.MapModule.openFullMap();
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

    @Override
    protected java.util.Map<String, Float> keptScrolls() {
        return SCROLLS;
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
        return Erebus.client().uiScale.floatValue();
    }

    @Override
    protected float frameScale() {
        return scale * (0.94f + 0.06f * open.get());
    }

    @Override
    protected float frameAlpha() {
        return Math.min(1f, open.get() * 1.25f);
    }

    @Override
    protected float frameOffsetY() {
        return (1f - Math.min(1f, open.get())) * 10f;
    }

    // ------------------------------------------------------------------ build

    @Override
    protected void build() {
        searchField = root.add(new TextField(120, 8, 230, 18, search, "Search modules", 40)
                .icon(dev.erebus.client.render.font.Icon.SEARCH)
                .onChange(s -> {
                    search = s;
                    rebuild();
                }));
        // window actions, as quiet icon buttons in the top right corner
        root.add(new Button(W - 32, 6, 22, 22, "", Button.Style.GHOST, this::onClose)
                .icon(dev.erebus.client.render.font.Icon.CLOSE).tooltip("Close"));
        root.add(new Button(W - 58, 6, 22, 22, "", Button.Style.GHOST, () -> show(themePage))
                .icon(dev.erebus.client.render.font.Icon.SLIDERS).tooltip("Theme"));
        root.add(new Button(W - 84, 6, 22, 22, "", Button.Style.GHOST, this::openMap)
                .icon(dev.erebus.client.render.font.Icon.MAP).tooltip("Open map"));

        // pages are listed as plain text, stepping a little closer together when they would not all fit
        int count = modulePages.size() + clientPages.size();
        int room = H - 24 - (TOP + 12) - 2 * 14 - 8;
        sidePitch = Math.max(12, Math.min(20, room / count));
        int sy = TOP + 12;
        sy = sideLabel("Modules", sy);
        for (Page p : modulePages) sy = sideItem(p, sy);
        sy += 8;
        sy = sideLabel("Client", sy);
        for (Page p : clientPages) sy = sideItem(p, sy);

        Page page = search.isBlank() ? current : searchPage;
        builtPage = page;
        page.clearEmptyContent();
        SlideIn content = root.add(new SlideIn());
        content.bounds(SIDE, TOP, W - SIDE, H - TOP);
        page.build(content, SIDE, TOP, W - SIDE, H - TOP);
    }

    private final Anim pageIn = new Anim(1f, 11f);

    /**
     * Page content, fading in and sliding over a few pixels when the page changes. Clipped to the window's content
     * area, so a page that is longer than the window can never draw over the sidebar or past the frame.
     */
    private final class SlideIn extends Container {
        @Override
        public void render(Ui ui, int mx, int my) {
            ui.g.enableScissor(x, y, x + width, y + height);
            try {
                float p = pageIn.update(ui.dt);
                float off = (1f - p) * 14f;
                if (off < 0.05f) {
                    super.render(ui, mx, my);
                    return;
                }
                float before = ui.alpha;
                ui.alpha *= p * p * (3 - 2 * p);
                ui.g.pose().pushMatrix();
                ui.g.pose().translate(off, 0);
                super.render(ui, mx - Math.round(off), my);
                ui.g.pose().popMatrix();
                ui.alpha = before;
            } finally {
                ui.g.disableScissor();
            }
        }
    }

    @Override
    public void rebuild() {
        boolean typing = searchField != null && ui.focused() == searchField;
        super.rebuild();
        if (typing) ui.focus(searchField);
    }

    private int sideLabel(String text, int y) {
        root.add(new Drawable(14, y, SIDE - 28, 12, (ui, self, mx, my) ->
                ui.textSpaced(text.toUpperCase(java.util.Locale.ROOT), self.x, self.y + 2,
                        Colors.mulAlpha(ui.theme.dim(), 0.6f), 1)));
        return y + 14;
    }

    /** How far apart the sidebar items are (20, or less when they wouldn't all fit). */
    private int sidePitch = 20;

    private int sideItem(Page page, int y) {
        root.add(new SideItem(6, y, SIDE - 12, sidePitch - 1, page));
        return y + sidePitch;
    }

    private final class SideItem extends Widget {
        private final Page page;
        private final Anim hover = new Anim(0f, 20f);

        SideItem(int x, int y, int w, int h, Page page) {
            bounds(x, y, w, h);
            this.page = page;
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            boolean hot = contains(mx, my);
            if (hot) ui.cursor(CursorTypes.POINTING_HAND);
            hover.target(hot ? 1f : 0f);
            float h = hover.update(ui.dt);
            boolean active = search.isBlank() && current == page;
            int color = active ? ui.theme.text() : Colors.lerp(ui.theme.dim(), ui.theme.text(), h * 0.75f);
            int tw = ui.text(page.label(), x + 8, Ui.centerY(y, height), color);
            // the page you are on is marked by an accent underline under its name, not a filled pill
            float mark = active ? 1f : h * 0.45f;
            if (mark > 0.01f) {
                Render2D.gradientH(ui.g, x + 8, y + height - 3, tw, 2,
                        ui.fade(Colors.mulAlpha(ui.theme.accent(), mark)),
                        ui.fade(Colors.mulAlpha(ui.theme.accent2(), mark)));
            }
            String badge = page.badge();
            if (badge != null) ui.textRight(badge, right() - 7, Ui.centerY(y, height) + 1, Colors.mulAlpha(ui.theme.dim(), 0.75f));
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (button != 0 || !contains(mx, my)) return false;
            show(page);
            return true;
        }
    }

    // ------------------------------------------------------------------ shared page helpers

    /** Opens a menu at a point of the page, kept inside the window. */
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
    public static int cardWidth() {
        return LIST - CARD_INSET * 2 - CARD_GUTTER;
    }

    /** The scrolling list of cards in the left column, starting at {@code y} and {@code h} tall. */
    public ScrollPanel cardList(Container root, int contentX, int y, int h, String key) {
        ScrollPanel list = root.add(new ScrollPanel(cardX(contentX), y, LIST - CARD_INSET * 2, h));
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

    public void emptyState(Container into, int x, int y, int w, int h, dev.erebus.client.render.font.Icon icon, String title, String body) {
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

    public int moduleCount() {
        return Erebus.modules().all().size();
    }

    public int enabledCount() {
        int n = 0;
        for (Module m : Erebus.modules().all()) if (m.isEnabled()) n++;
        return n;
    }

    // ------------------------------------------------------------------ frame

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        if (minecraft.level == null) {
            super.renderBackground(g, mouseX, mouseY, delta);
            return;
        }
        Theme t = Erebus.theme();
        if (t.blur && minecraft.options.getMenuBackgroundBlurriness() >= 1) {
            try {
                g.blurBeforeThisStratum();
            } catch (IllegalStateException ignored) {
                // another layer already blurred this frame
            }
        }
        float a = Math.max(0f, Math.min(1f, open.get()));
        g.fillGradient(0, 0, width, height, Colors.withAlpha(0x000000, Math.round(0x50 * a)), Colors.withAlpha(0x000000, Math.round(0x78 * a)));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        MenuBackdropRenderer.begin(Erebus.theme());
        open.update(ui.dt);
        super.render(g, mouseX, mouseY, delta);
        if (closing && (open.get() < 0.03f || !Anim.Animations.enabled())) {
            closing = false;
            super.onClose();
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        return closing || super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (closing) return true;
        return super.keyPressed(event);
    }

    @Override
    protected void renderFrame(Ui ui, int mx, int my) {
        Theme t = ui.theme;
        int r = t.radius;
        if (t.shadow) Render2D.shadow(ui.g, 0, 0, W, H, r, 10, ui.fade(0xA0000000));
        Render2D.roundRect(ui.g, 0, 0, W, H, r, ui.fade(t.background()));
        Render2D.roundRect(ui.g, 0, 0, W, TOP, r, ui.fade(Colors.mulAlpha(t.header(), 0.55f)), true, false);
        // animated theme light inside the window, under all of the content (faint, so the panels read flat)
        ui.g.enableScissor(0, 0, W, H);
        MenuBackdropRenderer.draw(ui.g, t, W, H, ui.alpha * (0.16f + 0.30f * Math.min(1f, open.get())));
        ui.g.disableScissor();
        ui.rect(0, TOP, W, 1, Colors.mulAlpha(t.divider(), 0.7f));
        // no line between the sidebar and the content: the spacing separates them, like a menu of plain labels
        boolean noList = builtPage != null && builtPage.emptyContent();
        if ((!search.isBlank() || !current.fullWidth()) && !noList) {
            ui.rect(SIDE + LIST, TOP + 1, 1, H - TOP - 1, Colors.mulAlpha(t.divider(), 0.45f));
        }
        Render2D.roundRectBorder(ui.g, 0, 0, W, H, r, ui.fade(t.border()));

        // brand: the drawn sigil and wordmark, not letterspaced text, so the header carries the real logo
        int by = Ui.centerY(0, TOP);
        ErebusLogo.lockup(ui.g, 14, TOP * 0.5f, 26, 11f,
                t.accent(), t.accent2(), t.accent(), t.accent2(), ui.alpha,
                Minecraft.getInstance().getWindow().getGuiScale() * frameScale());

        // and a quiet version stamp at the bottom of the sidebar (a caption, not a second logo)
        ui.textSpaced("v" + Erebus.VERSION, 14, H - 15, Colors.mulAlpha(t.dim(), 0.55f), 1);

        String meta = moduleCount() + " modules · " + enabledCount() + " on";
        ui.textRight(meta, W - 94, by, Colors.mulAlpha(t.dim(), 0.85f));
    }

    // ------------------------------------------------------------------ input

    @Override
    protected boolean onKey(int key, int modifiers) {
        if (key == GLFW.GLFW_KEY_F && (modifiers & InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER) != 0) {
            ui.focus(searchField);
            return true;
        }
        // only when nothing has focus: Right Shift is also how people type capitals in the search box
        if (ui.focused() == null && Erebus.client().menuKeyCloses.get() && Erebus.menuKey() != null
                && KeyBindingHelper.getBoundKeyOf(Erebus.menuKey()).getValue() == key) {
            onClose();
            return true;
        }
        return false;
    }

    @Override
    protected boolean onChar(String chars) {
        if (ui.focused() == null && searchField != null && !chars.isBlank()) {
            ui.focus(searchField);
            return searchField.charTyped(ui, chars);
        }
        return false;
    }

    /** Closing fades and shrinks the window away first (the game gets your mouse back once it's gone). */
    @Override
    public void onClose() {
        if (closing) return;
        Erebus.config().save();
        if (!Anim.Animations.enabled()) {
            super.onClose();
            return;
        }
        closing = true;
        open.target(0f);
    }
}
