package dev.erebus.client.gui.dashboard;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.Erebus;
import dev.erebus.client.LegacyMode;
import dev.erebus.client.gui.MenuBackdropRenderer;
import dev.erebus.client.gui.Menus;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.UiScreen;
import dev.erebus.client.gui.dropdown.DropdownScreen;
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
import dev.erebus.client.module.ModuleManager;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.render.brand.ErebusLogo;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.theme.LegacyTheme;
import dev.erebus.client.theme.MenuTheme;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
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
    /** The Client pages without the Theme page: the legacy side's look is fixed, so it has nothing to edit there. */
    private final List<Page> legacyClientPages = new ArrayList<>();
    private final ModulesPage searchPage;
    private final ThemePage themePage;
    /** Whether the dashboard is showing the legacy (1.8) side of the client. */
    private boolean legacy;
    /** The shot that carries the window from one side to the other. */
    private final LegacyTransition transition = new LegacyTransition();
    /** Clock for the legacy side's slow backdrop sweep. */
    private double legacyTime;
    private Page current;
    private String search = "";
    private TextField searchField;
    /** 0 closed, 1 open; a spring, so the window lands with a little give. */
    private final dev.erebus.client.util.Spring open = new dev.erebus.client.util.Spring(0f, 300f, 26f);
    private boolean closing;
    /** The screen to go back to, or null for the game. */
    private Screen parent;
    /** The page built this frame, so the frame knows whether it had anything to list. */
    private Page builtPage;

    public DashboardScreen() {
        super(Component.translatable("erebus.screen.dashboard"));
        modulePages.add(new ModulesPage(this, ModulesPage.FAVORITES));
        for (Category c : Category.values()) modulePages.add(new ModulesPage(this, c));
        clientPages.add(new MessagesPage(this));
        clientPages.add(new HudPage(this));
        themePage = new ThemePage(this);
        clientPages.add(themePage);
        clientPages.add(new ClientPage(this));
        clientPages.add(new ModuleSetsPage(this));
        clientPages.add(new MacroEditorPage(this));
        clientPages.add(new SharePage(this));
        clientPages.add(new TerminalPage(this));
        legacyClientPages.addAll(clientPages);
        legacyClientPages.remove(themePage);
        legacy = LegacyMode.active();
        searchPage = new ModulesPage(this, ModulesPage.SEARCH);
        current = page(Erebus.client().rememberPage.get() ? lastPageId : "combat");
        open.target(1f);
    }

    /** The window on one page, opened from another screen that comes back when it is closed. */
    public DashboardScreen(String pageId, Screen parent) {
        this();
        current = page(pageId);
        this.parent = parent;
    }

    /** A Client page as another menu lists it. */
    public record Entry(String id, String label, Icon icon) {
    }

    /** The Client pages of a side, for a menu that leads to them. The legacy side has a look of its own, so no Theme. */
    public static List<Entry> clientEntries(boolean legacy) {
        List<Entry> all = new ArrayList<>(List.of(new Entry("messages", "Messages", Icon.INFO),
                new Entry("hud", "HUD", Icon.GRID), new Entry("theme", "Theme", Icon.DROP),
                new Entry("client", "Client settings", Icon.SLIDERS),
                new Entry(ModuleSetsPage.ID, "Module Sets", Icon.FLAG),
                new Entry(MacroEditorPage.ID, "Macro Editor", Icon.RESET),
                new Entry("share", "Share settings", Icon.COPY),
                new Entry("terminal", "Terminal", Icon.CHEVRON_RIGHT)));
        if (legacy) all.removeIf(e -> e.id().equals("theme"));
        return all;
    }

    /** The page with this id on the side that is open, or Combat. */
    private Page page(String id) {
        for (Page p : allPages()) if (p.id().equals(id)) return p;
        return modulePages.get(1);
    }

    /**
     * The same window is shown again when the map or the HUD editor hands control back to it (a module action asks for a
     * close, then opens the map with this screen as its parent). A close started before it went away would finish here
     * and shut the menu again on its first frame, so a re-shown window starts open, with no shot left playing.
     */
    @Override
    protected void init() {
        super.init();
        if (closing) {
            closing = false;
            transition.cancel();
            open.snap(0f);
            open.target(1f);
        }
    }

    /** The Client pages the current side has. */
    private List<Page> clientSidePages() {
        return legacy ? legacyClientPages : clientPages;
    }

    private List<Page> allPages() {
        List<Page> all = new ArrayList<>(modulePages);
        all.addAll(clientSidePages());
        return all;
    }

    /** Whether the dashboard is on the legacy (1.8) side: its own look, and only the combat modules that work there. */
    public boolean legacy() {
        return legacy;
    }

    /** The legacy side draws with its own theme; the modern side uses the player's. */
    @Override
    protected Theme screenTheme() {
        if (legacy) return LegacyTheme.get();
        // the Theme page shows the theme being edited, wherever it was opened from
        return parent instanceof DropdownScreen d && current != themePage ? d.look() : null;
    }

    @Override
    protected boolean smoothFont() {
        return screenTheme() == MenuTheme.get();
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
        float s = scale * (0.94f + 0.06f * open.get());
        return transition.active() ? s * (1f - 0.012f * transition.close()) : s;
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
        searchField = root.add(new TextField(120, 8, 230, 18, search, legacy ? "Search the 1.8 side" : "Search modules", 40)
                .icon(Icon.SEARCH)
                .onChange(s -> {
                    search = s;
                    rebuild();
                }));
        // window actions, as quiet icon buttons in the top right corner
        root.add(new Button(W - 32, 6, 22, 22, "", Button.Style.GHOST, this::onClose)
                .icon(Icon.CLOSE).tooltip("Close"));
        if (!legacy) { // the legacy side has a fixed look: there is no theme to edit there
            root.add(new Button(W - 58, 6, 22, 22, "", Button.Style.GHOST, () -> show(themePage))
                    .icon(Icon.SLIDERS).tooltip("Theme"));
        }
        root.add(new Button(W - 84, 6, 22, 22, "", Button.Style.GHOST, this::openMap)
                .icon(Icon.MAP).tooltip("Open map"));
        root.add(new Button(W - 110, 6, 22, 22, "", Button.Style.GHOST, () -> Menus.use("Dropdown"))
                .icon(Icon.PANELS).tooltip("Switch to the dropdown menu"));

        // pages are listed as plain text, stepping a little closer together when they would not all fit; the side
        // switch keeps its own strip at the bottom, under Client
        int count = modulePages.size() + clientSidePages().size();
        int room = H - 24 - (TOP + 12) - 2 * 14 - 8 - 34;
        sidePitch = Math.max(11, Math.min(19, room / count));
        int sy = TOP + 12;
        sy = sideLabel(legacy ? "1.8 modules" : "Modules", sy);
        for (Page p : modulePages) sy = sideItem(p, sy);
        sy += 8;
        sy = sideLabel("Client", sy);
        for (Page p : clientSidePages()) sy = sideItem(p, sy);
        root.add(new SideSwitch(6, H - 50, SIDE - 12, 30));

        Page page = search.isBlank() ? current : searchPage;
        builtPage = page;
        page.clearEmptyContent();
        // the legacy side has a status strip along the bottom: its content stops above it
        int contentH = legacy ? H - TOP - 16 : H - TOP;
        SlideIn content = root.add(new SlideIn());
        content.bounds(SIDE, TOP, W - SIDE, contentH);
        page.build(content, SIDE, TOP, W - SIDE, contentH);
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
        // a share import can open the other side while the dashboard is open; the button switches at its cut
        legacy = LegacyMode.active();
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
            String badge = page.badge();
            int badgeX = right() - 7;
            int badgeW = badge == null ? 0 : ui.width(badge);
            if (legacy) { // uppercase, a marker in front, and a side bar: the menu of an old client
                String label = page.label().toUpperCase(java.util.Locale.ROOT);
                int lc = active ? ui.theme.accent2() : Colors.lerp(ui.theme.dim(), ui.theme.text(), h * 0.8f);
                if (active) ui.rect(x + 2, y + 2, 2, height - 4, ui.fade(ui.theme.accent2()));
                else if (h > 0.02f) ui.rect(x + 2, y + 2, 1, height - 4, ui.fade(Colors.mulAlpha(ui.theme.accent(), h * 0.5f)));
                int tx = x + 10;
                if (active) tx += ui.text(">", tx, Ui.centerY(y, height), ui.theme.accent2()) + 3;
                int room = badgeX - (badge == null ? 0 : badgeW + 6) - tx;
                ui.textSpacedIn(label, tx, Ui.centerY(y, height), lc, 1, room);
                if (badge != null) ui.textRight(badge, badgeX, Ui.centerY(y, height) + 1, Colors.mulAlpha(ui.theme.dim(), 0.8f));
                return;
            }
            int color = active ? ui.theme.text() : Colors.lerp(ui.theme.dim(), ui.theme.text(), h * 0.75f);
            int room = badgeX - (badge == null ? 0 : badgeW + 6) - (x + 8);
            int tw = ui.text(ui.ellipsize(page.label(), Math.max(0, room)), x + 8, Ui.centerY(y, height), color);
            // the page you are on is marked by an accent underline under its name, not a filled pill
            float mark = active ? 1f : h * 0.45f;
            if (mark > 0.01f) {
                Render2D.gradientH(ui.g, x + 8, y + height - 3, tw, 2,
                        ui.fade(Colors.mulAlpha(ui.theme.accent(), mark)),
                        ui.fade(Colors.mulAlpha(ui.theme.accent2(), mark)));
            }
            if (badge != null) ui.textRight(badge, badgeX, Ui.centerY(y, height) + 1, Colors.mulAlpha(ui.theme.dim(), 0.75f));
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

    public int moduleCount() {
        int n = 0;
        for (Module m : Erebus.modules().all()) if (ModuleManager.onSide(m, legacy)) n++;
        return n;
    }

    public int enabledCount() {
        int n = 0;
        for (Module m : Erebus.modules().all()) {
            if (m.isEnabled() && ModuleManager.onSide(m, legacy)) n++;
        }
        return n;
    }

    // ------------------------------------------------------------------ frame

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        if (minecraft.level == null) {
            super.renderBackground(g, mouseX, mouseY, delta);
            return;
        }
        Theme t = legacy ? LegacyTheme.get() : Erebus.theme(); // the legacy side is flat: its theme has blur off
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
        if (!legacy) MenuBackdropRenderer.begin(Erebus.theme()); // the legacy side draws its own backdrop
        legacyTime += Math.min(0.1f, ui.dt);
        open.update(ui.dt);
        if (!transition.active() && !closing && legacy != LegacyMode.active()) {
            rebuild(); // a config or a share opened the other side while the menu is open: follow it now, not at the next rebuild
        }
        if (transition.step(ui.dt)) {
            // the cut: switch the side under the closed picture, so the change is never seen half-done
            LegacyMode.set(transition.toLegacy(), true);
            legacy = LegacyMode.active();
            if (!allPages().contains(current)) current = page("combat");
            rebuild();
        }
        super.render(g, mouseX, mouseY, delta);
        EggShow.render(g, Erebus.theme(), minecraft.getWindow().getGuiScale());
        if (closing && (open.get() < 0.03f || !Anim.Animations.enabled())) {
            closing = false;
            leave();
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        return closing || transition.active() || super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (closing || transition.active()) return true; // the shot takes no input until it arrives
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
        return transition.active() || super.charTyped(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        return transition.active() || super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    protected void renderFrame(Ui ui, int mx, int my) {
        Theme t = ui.theme;
        if (legacy) {
            renderLegacyFrame(ui);
            return;
        }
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
        ui.textRight(meta, W - 120, by, Colors.mulAlpha(t.dim(), 0.85f));
    }

    @Override
    protected void renderOverlay(Ui ui, int mx, int my) {
        if (legacy) legacyOverlay(ui);
        transition.render(ui, W, H, Minecraft.getInstance().getWindow().getGuiScale() * frameScale());
    }

    /** No description bubbles over the shot: the mouse stays where the side switch was while the picture is shut. */
    @Override
    protected void drawTooltip(String text, int mx, int my) {
        if (transition.active()) return;
        super.drawTooltip(text, mx, my);
    }

    /** Starts the shot to the other side. The side itself changes at the cut, not on the click. */
    private void beginSideSwitch() {
        if (closing || transition.active()) return;
        transition.start(!legacy);
    }

    /**
     * The legacy side's window: a hard, square frame with a visible bevel, a recessed sidebar, its own grid and sheen
     * behind the content, a stamped LEGACY tag beside the same sigil and wordmark, and a status strip along the bottom.
     * Everything is drawn in the theme {@link #screenTheme()} picks, so widgets square themselves off inside it.
     */
    private void renderLegacyFrame(Ui ui) {
        Theme t = ui.theme;
        int ink = 0xFF030208;
        ui.rect(2, 3, W, H, 0x8A000000); // a hard offset shadow, not a soft one
        ui.rect(0, 0, W, H, ink);
        ui.rect(1, 1, W - 2, H - 2, t.background());

        // a fine grid and a slow sheen behind the content, like a terminal's backdrop
        int accent = t.accent();
        ui.g.enableScissor(1, TOP, W - 1, H - 16);
        for (int gx = SIDE; gx < W; gx += 24) ui.rect(gx, TOP, 1, H - TOP - 16, Colors.withAlpha(accent, 0x07));
        for (int gy = TOP + 12; gy < H - 16; gy += 24) ui.rect(SIDE, gy, W - SIDE, 1, Colors.withAlpha(accent, 0x07));
        int sx = Math.round((float) ((legacyTime * 0.11) % 1.6 - 0.3) * W);
        Render2D.gradientH(ui.g, sx - 90, TOP, 90, H - TOP - 16, Colors.withAlpha(accent, 0), Colors.withAlpha(accent, 0x10));
        Render2D.gradientH(ui.g, sx, TOP, 90, H - TOP - 16, Colors.withAlpha(accent, 0x10), Colors.withAlpha(accent, 0));
        ui.g.disableScissor();

        // recessed sidebar and the rules between the columns
        ui.rect(1, TOP + 1, SIDE - 1, H - TOP - 17, 0x3A000000);
        ui.rect(SIDE - 1, TOP + 1, 1, H - TOP - 17, Colors.withAlpha(t.border(), 0x88));
        boolean noList = builtPage != null && builtPage.emptyContent();
        if ((!search.isBlank() || !current.fullWidth()) && !noList) {
            ui.rect(SIDE + LIST, TOP + 1, 1, H - TOP - 17, Colors.withAlpha(t.border(), 0x66));
        }

        // header and footer chrome, with a row of notches along the header's lower edge
        ui.rect(1, 1, W - 2, TOP - 1, t.header());
        for (int hx = 3; hx < W - 3; hx += 8) ui.rect(hx, TOP - 5, 4, 2, Colors.withAlpha(t.accent2(), 0x14));
        ui.rect(1, TOP, W - 2, 1, ink);
        ui.rect(1, TOP + 1, W - 2, 1, Colors.withAlpha(t.accent(), 0x22));
        ui.rect(1, H - 16, W - 2, 15, t.header());
        ui.rect(1, H - 16, W - 2, 1, Colors.withAlpha(t.border(), 0xA0));

        // bevel: black edge, the visible frame, a lit top and a shaded bottom, and corner brackets
        Render2D.outline(ui.g, 0, 0, W, H, 0xFF000000);
        Render2D.outline(ui.g, 1, 1, W - 2, H - 2, t.border());
        ui.rect(2, 2, W - 4, 1, Colors.mulAlpha(Colors.lighten(t.border(), 0.30f), 0.6f));
        ui.rect(2, H - 3, W - 4, 1, 0x90000000);
        int bracket = t.accent2();
        int len = 9;
        for (int[] c : new int[][]{{1, 1, 1, 1}, {W - 2, 1, -1, 1}, {1, H - 2, 1, -1}, {W - 2, H - 2, -1, -1}}) {
            int bx = c[0], by = c[1], dx = c[2], dy = c[3];
            ui.rect(dx > 0 ? bx : bx - len, by, len, 2, bracket);
            ui.rect(bx, dy > 0 ? by : by - len, 2, len, bracket);
        }

        // the same sigil and wordmark as the modern side, with this side's name stamped by the window buttons
        int by = Ui.centerY(0, TOP);
        ErebusLogo.lockup(ui.g, 14, TOP * 0.5f, 26, 11f,
                t.accent(), t.accent2(), t.accent(), t.accent2(), ui.alpha,
                Minecraft.getInstance().getWindow().getGuiScale() * frameScale());
        int tagW = ui.widthSpaced("LEGACY", 1) + 12, tagX = W - 134 - tagW;
        ui.rect(tagX, by - 6, tagW, 12, Colors.withAlpha(t.accent2(), 0x1C));
        ui.border(tagX, by - 6, tagW, 12, 0, Colors.withAlpha(t.accent2(), 0x88));
        ui.textSpaced("LEGACY", tagX + 6, by - 4, t.accent2(), 1);

        // the status strip: what side this is and what is running on it
        String status = "EREBUS v" + Erebus.VERSION + "   //   LEGACY 1.8";
        String counts = "1.8  ·  " + moduleCount() + " MODULES  ·  " + enabledCount() + " ON";
        int statusRoom = W - 10 - ui.width(counts) - 12 - 8 - (status.length() - 1);
        ui.textSpaced(ui.ellipsize(status, statusRoom), 8, H - 13, Colors.mulAlpha(t.dim(), 0.75f), 1);
        ui.textRight(counts, W - 10, H - 13, Colors.mulAlpha(t.dim(), 0.75f));
    }

    /** Soft top and bottom vignette over the legacy side's content; no pixel scanlines. */
    private void legacyOverlay(Ui ui) {
        Render2D.gradientV(ui.g, 0, TOP, W, 72, Colors.withAlpha(0xFF000000, 0x20), Colors.withAlpha(0xFF000000, 0));
        Render2D.gradientV(ui.g, 0, H - 96, W, 80, Colors.withAlpha(0xFF000000, 0), Colors.withAlpha(0xFF000000, 0x2C));
    }

    /** The side switch at the bottom of the sidebar, under Client: Legacy mode, and back to Modern mode. */
    private final class SideSwitch extends Widget {
        private final Anim hover = new Anim(0f, 18f);

        SideSwitch(int x, int y, int w, int h) {
            bounds(x, y, w, h);
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            boolean hot = contains(mx, my);
            if (hot) ui.cursor(CursorTypes.POINTING_HAND);
            if (hot) {
                ui.tooltip(this, legacy
                        ? "Switch to the modern side: 1.9+ combat modules and your own theme."
                        : "Switch to the legacy side: a square 1.8-style dashboard and only combat modules that work in 1.8.");
            }
            hover.target(hot ? 1f : 0f);
            float hv = hover.update(ui.dt);
            int accent = legacy ? ui.theme.accent2() : ui.theme.accent();
            ui.rect(x, y, width, height, Colors.lerp(ui.theme.tile(), Colors.withAlpha(accent, 0x24), hv));
            ui.border(x, y, width, height, 0, Colors.lerp(ui.theme.surfaceBorder(), accent, 0.5f + hv * 0.4f));
            ui.rect(x, y, 3, height, accent);
            ui.textSpacedIn(legacy ? "MODERN MODE" : "LEGACY MODE", x + 9, y + 6, ui.theme.text(), 1,
                    width - 15 - 9 - 4);
            ui.text(legacy ? "back to 1.9+ combat" : "1.8 combat side", x + 9, y + 17,
                    Colors.mulAlpha(ui.theme.dim(), 0.9f));
            // on the title line, clear of the subtitle that runs under it
            ui.icon(legacy ? Icon.CHEVRON_LEFT
                    : Icon.CHEVRON_RIGHT, x + width - 15, y + 5, 8, ui.fade(accent));
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (button != 0 || !contains(mx, my)) return false;
            if (Erebus.client().clickSounds.get()) {
                ui.mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                        net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 1.6f, 0.18f));
            }
            beginSideSwitch();
            return true;
        }
    }

    // ------------------------------------------------------------------ input

    @Override
    protected boolean onKey(int key, int modifiers) {
        if (key == GLFW.GLFW_KEY_F && (modifiers & InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER) != 0) {
            ui.focus(searchField);
            return true;
        }
        // only when nothing has focus: Right Shift is also how people type capitals in the search box
        if (ui.focused() == null && Menus.closes(key)) {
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

    private void leave() {
        minecraft.setScreen(parent);
    }

    /** Closing fades and shrinks the window away first (the game gets your mouse back once it's gone). */
    @Override
    public void onClose() {
        if (closing) return;
        transition.cancel(); // a shot in progress must not switch the side while the window is closing
        Erebus.config().save();
        if (!Anim.Animations.enabled()) {
            leave();
            return;
        }
        closing = true;
        open.target(0f);
    }
}
