package dev.erebus.client.gui.dropdown;

import com.mojang.blaze3d.platform.InputConstants;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.Erebus;
import dev.erebus.client.LegacyMode;
import dev.erebus.client.gui.MenuState;
import dev.erebus.client.gui.Menus;
import dev.erebus.client.gui.Touch;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.dashboard.ClientPage;
import dev.erebus.client.gui.dashboard.DashboardScreen;
import dev.erebus.client.gui.dashboard.HudPage;
import dev.erebus.client.gui.dashboard.MacroEditorPage;
import dev.erebus.client.gui.dashboard.ModuleSetsPage;
import dev.erebus.client.gui.dashboard.Page;
import dev.erebus.client.gui.dashboard.PageScreen;
import dev.erebus.client.gui.dashboard.ThemePage;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.gui.widget.SettingsBuilder;
import dev.erebus.client.gui.widget.TerminalView;
import dev.erebus.client.gui.widget.TextBlock;
import dev.erebus.client.gui.widget.TextField;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.hud.HudElement;
import dev.erebus.client.hud.HudManager;
import dev.erebus.client.macro.Macro;
import dev.erebus.client.macro.Macros;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.ModuleGroup;
import dev.erebus.client.module.combat.Friends;
import dev.erebus.client.module.world.MapModule;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.sets.ModuleSet;
import dev.erebus.client.sets.ModuleSets;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.theme.LegacyTheme;
import dev.erebus.client.theme.MenuTheme;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.theme.ThemePreset;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.InputQuirks;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The menu: a panel listing the categories, each of which opens as a panel of modules beside it, with a module's
 * settings under its row. Everything lies straight over the game. The Client pages open from the gear: the HUD, the
 * theme and the client settings as panels like the others, and the rest as one wide panel in place of the open ones.
 */
public final class DropdownScreen extends PageScreen {
    private static final int EDGE = 12, GAP = 10;
    /** Panels side by side the menu makes room for; a window too small for them makes the menu smaller. */
    private static final int COLUMNS = 4;
    /** The menu's size at a Menu scale of 1, against the largest that fits or the game's own GUI scale. */
    private static final float SIZE = 0.82f;
    /** Room for the whole main panel. */
    private static final int TALL = 336;
    /** What a panel under another one keeps at least when the one above it is long. */
    private static final int LEAST = 75;

    private static final String FAVORITES = "favorites", FRIENDS = "friends", SETS = "sets", MACROS = "macros",
            SETTINGS = "settings", SEARCH = "search";
    /** The Client pages that are made of settings alone, which open as a panel of rows. */
    private static final Set<String> AS_ROWS = Set.of(HudPage.ID, ThemePage.ID, ClientPage.ID);

    /** Kept until the game closes: open settings, the panel on top last, and scroll positions. */
    private static final Set<String> OPEN = new HashSet<>();
    private static final LinkedHashSet<String> STACK = new LinkedHashSet<>();
    private static final Map<String, Float> SCROLLS = new HashMap<>();

    private final Anim fade = new Anim(0f, 14f);
    private int areaW = 1, areaH = 1;
    private boolean searching;
    private String search = "";
    /** The wide page that is open, or null, and every page made so far, with what is picked in it. */
    private String page;
    private final Map<String, Page> pages = new HashMap<>();
    /** The search box while searching, or null. */
    private TextField searchField;

    public DropdownScreen() {
        super(Component.translatable("erebus.screen.dashboard"));
        fade.target(1f);
    }

    @Override
    protected int designWidth() {
        return areaW;
    }

    @Override
    protected int designHeight() {
        return areaH;
    }

    @Override
    protected void init() {
        int columns = Touch.size(COLUMNS, COLUMNS - 1);
        float size = Touch.on() ? 1f : SIZE;
        float fit = Math.min(width / (float) (columns * (DragPanel.WIDTH + GAP) - GAP + 2 * EDGE),
                height / (float) TALL);
        scale = Math.min(fit, Math.min(fit, 1) * size * Erebus.client().uiScale.floatValue());
        areaW = Math.round(width / scale);
        areaH = Math.round(height / scale);
        rebuild();
    }

    @Override
    protected Map<String, Float> keptScrolls() {
        return SCROLLS;
    }

    /** The menu's own colors, or null for the player's theme. */
    @Override
    protected Theme screenTheme() {
        if (Erebus.client().menuColors.is("Classic")) return MenuTheme.get();
        return LegacyMode.active() ? LegacyTheme.get() : null;
    }

    @Override
    protected boolean smoothFont() {
        return Erebus.client().menuColors.is("Classic");
    }

    @Override
    protected float frameAlpha() {
        return fade.get();
    }

    @Override
    protected float frameOffsetY() {
        return (fade.get() - 1f) * 8f;
    }

    // ------------------------------------------------------------------ build

    @Override
    public void rebuild() {
        boolean typing = searchField != null && ui.focused() == searchField;
        super.rebuild();
        if (typing && searchField != null) ui.focus(searchField);
    }

    @Override
    protected void build() {
        searchField = null;
        MainPanel main = mainPanel();
        List<DropPanel> panels = new ArrayList<>();
        if (searching) panels.add(searchPanel());
        else if (page == null) for (String id : MenuState.open()) panels.add(panel(id));
        panels.removeIf(p -> p == null);
        layOut(main, panels);
        List<DragPanel> all = new ArrayList<>(panels);
        all.add(main);
        if (page != null && !searching) all.add(widePanel(main));
        Stack stack = root.add(new Stack());
        STACK.forEach(id -> all.stream().filter(p -> p.id.equals(id)).forEach(stack::add));
        all.stream().filter(p -> !STACK.contains(p.id)).forEach(p -> stack.children().add(0, p));
    }

    private void toggle(String id) {
        // with a search or a page over the panels, a press on an open one's row brings it back instead of closing it
        boolean hidden = searching || page != null;
        if (!hidden || !MenuState.open().contains(id)) MenuState.toggleOpen(id);
        if (MenuState.open().contains(id) && MenuState.folded(id)) MenuState.toggleFolded(id);
        STACK.remove(id);
        STACK.add(id);
        searching = false;
        page = null;
        rebuild();
    }

    private boolean isOpen(String id) {
        return !searching && page == null && MenuState.open().contains(id);
    }

    private void search(boolean on) {
        searching = on;
        search = "";
        rebuild();
        if (on) ui.focus(searchField);
        else ui.focus(null);
    }

    private MainPanel mainPanel() {
        MainPanel main = new MainPanel(areaW, areaH, this::rebuild,
                () -> minecraft.getWindow().getGuiScale() * frameScale());
        main.corner(Icon.GEAR, "Settings", () -> isOpen(SETTINGS), () -> toggle(SETTINGS));
        for (Category c : Category.values()) {
            String id = c.name().toLowerCase(Locale.ROOT);
            main.row(opener(id, c.label).icon(c.icon));
        }
        main.band("Misc");
        main.row(opener(FRIENDS, "Friends"));
        main.row(opener(SETS, "Module Sets").chip(() -> {
            ModuleSet active = ModuleSets.active();
            return active == null ? null : active.name;
        }));
        main.row(opener(MACROS, "Macros"));
        main.foot();
        main.footButton(3, Icon.SEARCH, "Search (or just type)", () -> searching, () -> search(!searching));
        main.footButton(DragPanel.WIDTH - 42, Icon.STAR, "Favorites. " + howToStar(),
                () -> isOpen(FAVORITES), () -> toggle(FAVORITES));
        main.footButton(DragPanel.WIDTH - 21, Icon.PANELS, "HUD", () -> isOpen(HudPage.ID),
                () -> toggle(HudPage.ID));
        return main;
    }

    private static String howToStar() {
        return Touch.on() ? "Open a module's settings and turn on Favorite to add it."
                : "Middle click a module to add it.";
    }

    private DropItem opener(String id, String label) {
        return new DropItem(0, label, () -> toggle(id)).end(Icon.CHEVRON_RIGHT).lit(() -> isOpen(id));
    }

    /** The open panel with this id, or null for one there is none of (a menu file edited by hand). */
    private DropPanel panel(String id) {
        switch (id) {
            case FAVORITES -> {
                return modulePanel(id, "Favorites", Icon.STAR, Erebus.modules().favorites(LegacyMode.active()),
                        howToStar());
            }
            case FRIENDS -> {
                return friendsPanel();
            }
            case SETS -> {
                return setsPanel();
            }
            case MACROS -> {
                return macrosPanel();
            }
            case SETTINGS -> {
                return settingsPanel();
            }
            case HudPage.ID -> {
                return hudPanel();
            }
            case ThemePage.ID -> {
                return LegacyMode.active() ? null : themePanel();
            }
            case ClientPage.ID -> {
                return clientPanel();
            }
            default -> {
                for (Category c : Category.values()) {
                    if (!c.name().toLowerCase(Locale.ROOT).equals(id)) continue;
                    return modulePanel(id, c.label, c.icon, Erebus.modules().byCategory(c, LegacyMode.active()),
                            "No modules here on the 1.8 side.");
                }
                return null;
            }
        }
    }

    private DropPanel empty(String id, String title, Icon icon) {
        return new DropPanel(id, title, icon, areaW, areaH, this::rebuild);
    }

    private DropPanel searchPanel() {
        DropPanel panel = empty(SEARCH, "Search", Icon.SEARCH);
        panel.close = () -> search(false);
        searchField = panel.body.add(new TextField(8, DragPanel.HEAD, DragPanel.WIDTH - 16, 18, search,
                "Search modules", 40).onChange(s -> {
                    search = s;
                    rebuild();
                }));
        int y = DragPanel.HEAD + 24;
        if (search.isBlank()) return panel;
        List<Module> found = Erebus.modules().search(search, LegacyMode.active());
        if (found.isEmpty()) note(panel, y, "Nothing matches “" + search.trim() + "”.");
        for (Module m : found) y = module(panel, SEARCH, m, y);
        return panel;
    }

    private DropPanel modulePanel(String id, String title, Icon icon, List<Module> mods, String none) {
        DropPanel panel = empty(id, title, icon);
        if (mods.isEmpty()) note(panel, DragPanel.HEAD, none);
        boolean grouped = !id.equals(FAVORITES) && mods.stream().map(Module::listGroup).distinct().count() > 1;
        int y = DragPanel.HEAD;
        // the Blatant panel opens with the warning in words, as the window menu's Blatant page does
        if (Category.BLATANT.name().toLowerCase(Locale.ROOT).equals(id)) {
            TextBlock warn = panel.body.add(new TextBlock(9, y + 2, DragPanel.WIDTH - 18,
                    dev.erebus.client.BlatantMode.panelNote(), TextBlock.Tone.DIM));
            y = warn.bottom() + 6;
        }
        ModuleGroup under = null;
        for (Module m : mods) {
            String group = grouped ? id + ":" + m.listGroup().name() : null;
            if (grouped && m.listGroup() != under) {
                under = m.listGroup();
                y = panel.body.add(new GroupRow(y, under.label, group)).bottom();
            }
            if (grouped && MenuState.folded(group)) continue;
            y = module(panel, id, m, y);
        }
        return panel;
    }

    /** A module's row, with its settings under it while they are open. Returns the y below. */
    private int module(DropPanel panel, String id, Module m, int y) {
        String key = id + ":" + m.name;
        boolean open = OPEN.contains(key);
        y = panel.body.add(DropRow.of(y, m, open, () -> expand(key), this::rebuild)).bottom();
        return open ? settings(panel.body, m, y) : y;
    }

    /** A module's settings, on a darker strip under its row. Returns the y below them. */
    private int settings(Container body, Module m, int top) {
        return strip(body, top, (into, x, y, w) -> moduleRows(into, m, x, y, w));
    }

    /** Rows on a darker strip, under the row that opened them. Returns the y below. */
    private int strip(Container body, int top, Page.Rows rows) {
        Drawable strip = body.add(new Drawable(0, top, DragPanel.WIDTH, 0, (ui, self, mx, my) ->
                ui.rect(self.x, self.y, self.width, self.height, ui.theme.header())));
        int bottom = rows.build(body, 8, top + 5, DragPanel.WIDTH - 16) + 3;
        strip.height = bottom - top;
        return bottom;
    }

    private int moduleRows(Container body, Module m, int x, int y, int w) {
        if (m.shownWarning() != null) {
            TextBlock note = body.add(new TextBlock(x, y, w, m.shownWarning(), TextBlock.Tone.DIM));
            y = note.bottom() + 6;
        }
        for (Module.Action a : m.actions()) {
            body.add(new Button(x, y, w, 16, a.label(), Button.Style.SECONDARY, () -> {
                onClose();
                a.run().run();
            }));
            y += 20;
        }
        if (Touch.on()) { // a finger has no middle button to star it with
            y = SettingsBuilder.toggle(body, "Favorite", x, y, w, () -> MenuState.favorite(m.name), on -> {
                MenuState.toggleFavorite(m.name);
                rebuild();
            });
        }
        y = SettingsBuilder.build(body, m.settings(), x, y, w, areaW, areaH, this::rebuild);
        return SettingsBuilder.row(body, m.keybind, x, y, w, areaW, areaH, this::rebuild);
    }

    private DropPanel friendsPanel() {
        DropPanel panel = empty(FRIENDS, "Friends", Icon.PLAYER);
        TextField field = new TextField(8, DragPanel.HEAD, DragPanel.WIDTH - 16, 18, "", "Add a name, then Enter", 256);
        panel.body.add(field.onSubmit(name -> {
            if (!Friends.add(Erebus.client().friends, name)) return;
            field.setText("");
            rebuild();
        }));
        int y = DragPanel.HEAD + 24;
        List<String> names = Friends.all();
        if (names.isEmpty()) note(panel, y, "No module attacks a player on this list.");
        for (String name : names) {
            y = panel.body.add(new DropItem(y, name, () -> {
                Friends.remove(name);
                rebuild();
            }).end(Icon.CLOSE).tip("Click to remove")).bottom();
        }
        return panel;
    }

    private DropPanel setsPanel() {
        DropPanel panel = empty(SETS, "Module Sets", Icon.FLAG);
        int y = DragPanel.HEAD;
        for (ModuleSet s : ModuleSets.all()) {
            y = panel.body.add(new DropItem(y, s.name, () -> {
                ModuleSets.apply(s, null);
                rebuild();
            }).filled(() -> ModuleSets.active() == s).tip("Switch to this set")).bottom();
        }
        panel.body.add(pageItem(y, "Edit sets", ModuleSetsPage.ID));
        return panel;
    }

    private DropPanel macrosPanel() {
        DropPanel panel = empty(MACROS, "Macros", Icon.RESET);
        int y = DragPanel.HEAD;
        for (Macro m : Macros.all()) {
            y = panel.body.add(new DropItem(y, m.name, () -> Macros.toggle(m)).filled(() -> m.enabled)
                    .tip("Turn this macro on or off")).bottom();
        }
        panel.body.add(pageItem(y, "Edit macros", MacroEditorPage.ID));
        return panel;
    }

    /** Every HUD element, on or off like a module, with its settings under it. */
    private DropPanel hudPanel() {
        DropPanel panel = empty(HudPage.ID, "HUD", Icon.PANELS);
        int y = panel.body.add(new DropItem(DragPanel.HEAD, "Move and resize", this::openHudEditor)
                .end(Icon.CHEVRON_RIGHT).tip("Opens the HUD editor.")).bottom();
        y = opening(panel, y, HudPage.ID + ":presets", "Layout presets", null, this::hudPresets);
        for (HudElement e : Erebus.hud().all()) {
            String key = HudPage.ID + ":" + e.name;
            boolean open = OPEN.contains(key);
            y = panel.body.add(DropRow.of(y, e, open, () -> expand(key))).bottom();
            if (open) {
                y = strip(panel.body, y, (into, x, top, w) -> HudPage.settings(this, into, e, x, top, w));
            }
        }
        return panel;
    }

    private int hudPresets(Container into, int x, int y, int w) {
        HudManager hud = Erebus.hud();
        int i = 0, bw = (w - 4) / 2;
        for (String name : HudManager.PRESETS.keySet()) {
            into.add(new Button(x + i % 2 * (bw + 4), y + i / 2 * 21, bw, 18, name, Button.Style.SECONDARY,
                    () -> hud.applyPreset(name)).active(() -> name.equals(hud.preset())));
            i++;
        }
        return y + (i + 1) / 2 * 21;
    }

    private DropPanel themePanel() {
        DropPanel panel = empty(ThemePage.ID, "Theme", Icon.DROP);
        Theme theme = Erebus.theme();
        ModeSetting colors = Erebus.client().menuColors;
        int y = panel.body.add(new DropItem(DragPanel.HEAD, "Use in this menu", () -> {
            colors.set(colors.is("Theme") ? "Classic" : "Theme");
            rebuild();
        }).filled(() -> colors.is("Theme")).tip("Give this menu the colors, corners and font of the theme. "
                + "Off: it keeps its own dark gray and green.")).bottom();
        y = panel.body.add(new GroupRow(y, "Presets", ThemePage.ID + ":presets")).bottom();
        if (!MenuState.folded(ThemePage.ID + ":presets")) {
            for (ThemePreset p : ThemePreset.values()) {
                y = panel.body.add(new DropItem(y, p.label, () -> {
                    ThemePage.apply(p);
                    rebuild();
                }).filled(() -> theme.base() == p).chip(() -> theme.base() == p && theme.modified() ? "edited" : null)
                        .tip("Click to put it on, or to undo your changes to it.")).bottom();
            }
        }
        y = panel.body.add(new GroupRow(y, "Edit", ThemePage.ID + ":edit")).bottom();
        if (!MenuState.folded(ThemePage.ID + ":edit")) sections(panel, ThemePage.ID, y);
        return panel;
    }

    private DropPanel clientPanel() {
        DropPanel panel = empty(ClientPage.ID, "Client settings", Icon.SLIDERS);
        int y = sections(panel, ClientPage.ID, DragPanel.HEAD);
        y = panel.body.add(new DropItem(y, "Open config folder", ClientPage::openFolder).end(Icon.CHEVRON_RIGHT)
                .tip("Everything is saved in config/erebus.")).bottom();
        y = panel.body.add(new DropItem(y, "Save settings now", ClientPage::save)).bottom();
        note(panel, y + 4, "Erebus " + Erebus.VERSION + " for Minecraft " + SharedConstants.getCurrentVersion().name());
        return panel;
    }

    /** The parts of a page's settings, each opening under a row of its own. Returns the y below. */
    private int sections(DropPanel panel, String id, int y) {
        for (Page.Section s : client(id).sections()) {
            y = opening(panel, y, id + ":" + s.title(), s.title(), s.note(), s.rows());
        }
        return y;
    }

    /** A row that opens {@code rows} under it. Returns the y below. */
    private int opening(DropPanel panel, int y, String key, String title, String tip, Page.Rows rows) {
        boolean open = OPEN.contains(key);
        y = panel.body.add(new DropItem(y, title, () -> expand(key)).end(open ? Icon.CHEVRON_UP : Icon.CHEVRON_DOWN)
                .tip(tip).lit(() -> open)).bottom();
        return open ? strip(panel.body, y, rows) : y;
    }

    private void expand(String key) {
        if (!OPEN.remove(key)) OPEN.add(key);
        rebuild();
    }

    private DropPanel settingsPanel() {
        DropPanel panel = empty(SETTINGS, "Settings", Icon.GEAR);
        boolean legacy = LegacyMode.active();
        int y = DragPanel.HEAD;
        for (Entry e : clientEntries(legacy)) {
            // these two have a panel of their own that leads to the page
            if (e.id().equals(ModuleSetsPage.ID) || e.id().equals(MacroEditorPage.ID)) continue;
            y = panel.body.add(AS_ROWS.contains(e.id()) ? opener(e.id(), e.label()).at(y)
                    : pageItem(y, e.label(), e.id())).bottom();
        }
        y = panel.body.add(new DropItem(y, "Map", () -> {
            onClose();
            MapModule.openFullMap();
        }).end(Icon.CHEVRON_RIGHT)).bottom();
        y = panel.body.add(new DropItem(y, "Legacy mode", () -> {
            LegacyMode.set(!legacy, true);
            rebuild();
        }).filled(LegacyMode::active).tip("The 1.8 side: only combat modules that work in 1.8.")).bottom();
        y = panel.body.add(new DropItem(y, "Window menu", () -> Menus.use("Window")).end(Icon.CHEVRON_RIGHT)
                .tip("Use the menu as one window instead. Menu style on the Client page brings this one back."))
                .bottom();
        if (MenuState.moved()) {
            panel.body.add(new DropItem(y, "Tidy panels", () -> {
                MenuState.tidy();
                rebuild();
            }).tip("Put every panel you moved back in its place."));
        }
        return panel;
    }

    private DropItem pageItem(int y, String label, String page) {
        return new DropItem(y, label, () -> page(page)).end(Icon.CHEVRON_RIGHT);
    }

    /** Opens a wide page in place of the open panels, or closes the one there is with null. */
    private void page(String id) {
        page = id;
        searching = false;
        ui.focus(null);
        if (id != null) {
            client(id).onShown();
            STACK.remove(WidePanel.ID);
            STACK.add(WidePanel.ID);
        }
        rebuild();
    }

    private Entry entry(String id) {
        return clientEntries(false).stream().filter(e -> e.id().equals(id)).findFirst().orElseThrow();
    }

    /** A Client page. It is kept while the menu is open, with what is picked in it. */
    private Page client(String id) {
        return pages.computeIfAbsent(id, key -> entry(key).open().apply(this));
    }

    /** The page beside the main panel, or where it was dragged to. */
    private WidePanel widePanel(MainPanel main) {
        int left = MenuState.spot(MainPanel.ID) == null ? main.right() + GAP : EDGE;
        int w = pageWidth(), h = Math.min(WidePanel.TALL, areaH - 2 * EDGE);
        MenuState.Spot spot = MenuState.spot(WidePanel.ID);
        int x = spot == null ? left : Math.max(0, Math.min(areaW - w, spot.x()));
        int y = spot == null ? EDGE : Math.max(0, Math.min(areaH - h, spot.y()));
        Page shown = client(page);
        shown.clearEmptyContent();
        return new WidePanel(shown, entry(page).icon(), listWidth(), x, y, w, h, areaW, areaH, this::rebuild,
                () -> page(null));
    }

    /** A page fits beside the main panel, also in a small window. */
    private int pageWidth() {
        return Math.min(WidePanel.WIDE, areaW - 2 * EDGE - DragPanel.WIDTH - GAP);
    }

    @Override
    public int listWidth() {
        return Math.min(DashboardScreen.LIST, Math.round(pageWidth() * 0.42f));
    }

    private void note(DropPanel panel, int y, String text) {
        TextBlock block = panel.body.add(new TextBlock(9, y + 2, DragPanel.WIDTH - 18, text, TextBlock.Tone.DIM));
        block.height += 8;
    }

    /** Puts dragged panels where they were left, and the others in columns beside the main one. */
    private void layOut(MainPanel main, List<DropPanel> panels) {
        int left = EDGE, room = areaH - 2 * EDGE;
        if (!placeSaved(main, main.wanted())) {
            main.place(EDGE, EDGE, main.wanted());
            left += DragPanel.WIDTH + GAP;
        }
        List<DropPanel> own = new ArrayList<>(panels);
        own.removeIf(p -> placeSaved(p, LEAST));
        // a panel keeps its column whatever is open in it: they are shared out by the number of rows alone
        int columns = Math.max(1, (areaW - EDGE - left + GAP) / (DragPanel.WIDTH + GAP));
        int[] column = DropLayout.columns(own.stream().mapToInt(p -> p.body.children().size() + 2).toArray(), columns);
        for (int c = 0; c < Math.min(columns, own.size()); c++) {
            List<DropPanel> stacked = new ArrayList<>();
            for (int i = 0; i < own.size(); i++) if (column[i] == c) stacked.add(own.get(i));
            int[] tall = DropLayout.heights(stacked.stream().mapToInt(DropPanel::wanted).toArray(), room, GAP, LEAST);
            int y = EDGE;
            for (int i = 0; i < tall.length; i++) {
                stacked.get(i).place(left + c * (DragPanel.WIDTH + GAP), y, tall[i]);
                y += tall[i] + GAP;
            }
        }
    }

    /**
     * Puts a panel where it was dragged to, or returns false if it never was. It may have been saved in a window of
     * another size: it stays on the screen, with {@code least} of it in view.
     */
    private boolean placeSaved(DragPanel p, int least) {
        MenuState.Spot spot = MenuState.spot(p.id);
        if (spot == null) return false;
        int x = Math.max(0, Math.min(areaW - DragPanel.WIDTH, spot.x()));
        int y = Math.max(0, Math.min(areaH - Math.min(p.wanted(), least), spot.y()));
        p.place(x, y, Math.min(p.wanted(), areaH - y));
        return true;
    }

    /** The panels, which can lie over each other: only the top one under the mouse sees it, and a press lifts it up. */
    private static final class Stack extends Container {
        @Override
        public void render(Ui ui, int mx, int my) {
            Widget top = null;
            for (Widget w : children) if (w.contains(mx, my)) top = w;
            for (Widget w : children) w.render(ui, w == top ? mx : -10000, w == top ? my : -10000);
        }

        @Override
        public boolean drags(double mx, double my, boolean sideways) {
            for (int i = children.size() - 1; i >= 0; i--) {
                Widget w = children.get(i);
                if (w.contains(mx, my)) return w.drags(mx, my, sideways);
            }
            return false;
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            for (int i = children.size() - 1; i >= 0; i--) {
                if (!(children.get(i) instanceof DragPanel p) || !p.contains(mx, my)) continue;
                STACK.remove(p.id);
                STACK.add(p.id);
                children.remove(i);
                children.add(p);
                return p.mouseClicked(ui, mx, my, button);
            }
            return false;
        }
    }

    /** A group's title on a dark band inside a panel; pressing it folds the group. */
    private final class GroupRow extends Widget {
        private final String label;
        private final String id;

        GroupRow(int y, String label, String id) {
            bounds(0, y, DragPanel.WIDTH, Touch.size(16, 21));
            this.label = label;
            this.id = id;
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            boolean hot = contains(mx, my);
            if (hot) ui.cursor(CursorTypes.POINTING_HAND);
            int color = Colors.mulAlpha(ui.theme.dim(), hot ? 0.9f : 0.5f);
            ui.rect(x, y, width, height, ui.theme.header());
            MainPanel.small(ui, label.toUpperCase(Locale.ROOT), x + 8, y + (height - 6) / 2, color);
            ui.icon(MenuState.folded(id) ? Icon.CHEVRON_DOWN : Icon.CHEVRON_UP, right() - 14,
                    y + (height - 6) / 2f, 6, color);
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (!contains(mx, my) || button > 1) return false;
            MenuState.toggleFolded(id);
            rebuild();
            return true;
        }
    }

    // ------------------------------------------------------------------ frame and input

    /** Nothing between the panels and the game. */
    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        if (minecraft.level == null) super.extractBackground(g);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY();
        float delta = g.partialTicks();
        fade.update(ui.dt);
        super.extractRenderState(g);
    }

    /** Escape in the search box leaves the search, not only the box, and Escape on a page goes back to the panels. */
    @Override
    public boolean keyPressed(KeyEvent event) {
        if (page != null && !searching && event.key() == InputConstants.KEY_ESCAPE && ui.popover() == null
                && (ui.focused() == null || ui.focused() instanceof TerminalView)) {
            page(null);
            return true;
        }
        if (searching && event.key() == InputConstants.KEY_ESCAPE && ui.popover() == null
                && (ui.focused() == null || ui.focused() == searchField)) {
            search(false);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    protected boolean onKey(int key, int modifiers) {
        if (key == InputConstants.KEY_F && (modifiers & InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER) != 0) {
            if (searching) ui.focus(searchField);
            else search(true);
            return true;
        }
        if (ui.focused() == null && Menus.closes(key)) {
            onClose();
            return true;
        }
        return false;
    }

    @Override
    protected boolean onChar(String chars) {
        if (ui.focused() != null || chars.isBlank()) return false;
        if (searching) ui.focus(searchField);
        else search(true);
        return searchField.charTyped(ui, chars);
    }

    @Override
    public void onClose() {
        Erebus.config().save();
        super.onClose();
    }
}
