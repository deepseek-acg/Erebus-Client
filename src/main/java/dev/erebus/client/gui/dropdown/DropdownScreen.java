package dev.erebus.client.gui.dropdown;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.Erebus;
import dev.erebus.client.LegacyMode;
import dev.erebus.client.gui.MenuState;
import dev.erebus.client.gui.Menus;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.UiScreen;
import dev.erebus.client.gui.dashboard.DashboardScreen;
import dev.erebus.client.gui.dashboard.MacroEditorPage;
import dev.erebus.client.gui.dashboard.ModuleSetsPage;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.gui.widget.SettingsBuilder;
import dev.erebus.client.gui.widget.TextBlock;
import dev.erebus.client.gui.widget.TextField;
import dev.erebus.client.gui.widget.Widget;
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
import dev.erebus.client.theme.LegacyTheme;
import dev.erebus.client.theme.MenuTheme;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.InputQuirks;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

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
 * settings under its row. Everything lies straight over the game. The pages of the {@link DashboardScreen} open from
 * the gear, and come back here when they are closed.
 */
public final class DropdownScreen extends UiScreen {
    private static final int EDGE = 12, GAP = 10;
    /** Panels side by side the menu makes room for; a window too small for them makes the menu smaller. */
    private static final int COLUMNS = 4;
    /** Room for the whole main panel. */
    private static final int TALL = 336;
    /** What a panel under another one keeps at least when the one above it is long. */
    private static final int LEAST = 75;

    private static final String FAVORITES = "favorites", FRIENDS = "friends", SETS = "sets", MACROS = "macros",
            SETTINGS = "settings", SEARCH = "search";

    /** Kept until the game closes: open settings, the panel on top last, and scroll positions. */
    private static final Set<String> OPEN = new HashSet<>();
    private static final LinkedHashSet<String> STACK = new LinkedHashSet<>();
    private static final Map<String, Float> SCROLLS = new HashMap<>();

    private final Anim fade = new Anim(0f, 14f);
    private int areaW = 1, areaH = 1;
    private boolean searching;
    private String search = "";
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
        float fit = Math.min(width / (float) (COLUMNS * (DragPanel.WIDTH + GAP) - GAP + 2 * EDGE),
                height / (float) TALL);
        scale = Math.min(fit, Erebus.client().uiScale.floatValue());
        areaW = Math.round(width / scale);
        areaH = Math.round(height / scale);
        rebuild();
    }

    @Override
    protected Map<String, Float> keptScrolls() {
        return SCROLLS;
    }

    /** The theme of this menu and of the pages opened from it, or null for the player's own. */
    public Theme look() {
        if (Erebus.client().menuColors.is("Classic")) return MenuTheme.get();
        return LegacyMode.active() ? LegacyTheme.get() : null;
    }

    @Override
    protected Theme screenTheme() {
        return look();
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
        else for (String id : MenuState.open()) panels.add(panel(id));
        panels.removeIf(p -> p == null);
        layOut(main, panels);
        List<DragPanel> all = new ArrayList<>(panels);
        all.add(main);
        Stack stack = root.add(new Stack());
        STACK.forEach(id -> all.stream().filter(p -> p.id.equals(id)).forEach(stack::add));
        all.stream().filter(p -> !STACK.contains(p.id)).forEach(p -> stack.children().add(0, p));
    }

    private void toggle(String id) {
        MenuState.toggleOpen(id);
        if (MenuState.open().contains(id) && MenuState.folded(id)) MenuState.toggleFolded(id);
        STACK.remove(id);
        STACK.add(id);
        searching = false;
        rebuild();
    }

    private boolean isOpen(String id) {
        return !searching && MenuState.open().contains(id);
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
        main.footButton(DragPanel.WIDTH - 42, Icon.STAR, "Favorites. Middle click a module to add it.",
                () -> isOpen(FAVORITES), () -> toggle(FAVORITES));
        main.footButton(DragPanel.WIDTH - 21, Icon.PANELS, "HUD", () -> false, () -> page("hud"));
        return main;
    }

    private DropItem opener(String id, String label) {
        return new DropItem(0, label, () -> toggle(id)).end(Icon.CHEVRON_RIGHT).lit(() -> isOpen(id));
    }

    /** The open panel with this id, or null for one there is none of (a menu file edited by hand). */
    private DropPanel panel(String id) {
        switch (id) {
            case FAVORITES -> {
                return modulePanel(id, "Favorites", Icon.STAR, Erebus.modules().favorites(LegacyMode.active()),
                        "Middle click a module to put it here.");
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
        ModuleGroup under = null;
        for (Module m : mods) {
            String group = grouped ? id + ":" + m.listGroup().name() : null;
            if (grouped && m.listGroup() != under) {
                under = m.listGroup();
                y = panel.body.add(new GroupRow(y, under, group)).bottom();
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
        y = panel.body.add(new DropRow(y, m, open, () -> {
            if (!OPEN.remove(key)) OPEN.add(key);
            rebuild();
        }, this::rebuild)).bottom();
        return open ? settings(panel.body, m, y) : y;
    }

    /** A module's settings, on a darker strip under its row. Returns the y below them. */
    private int settings(Container body, Module m, int top) {
        int x = 8, w = DragPanel.WIDTH - 16;
        Drawable strip = body.add(new Drawable(0, top, DragPanel.WIDTH, 0, (ui, self, mx, my) ->
                ui.rect(self.x, self.y, self.width, self.height, ui.theme.header())));
        int y = top + 5;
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
        y = SettingsBuilder.build(body, m.settings(), x, y, w, areaW, areaH, this::rebuild);
        y = SettingsBuilder.row(body, m.keybind, x, y, w, areaW, areaH, this::rebuild) + 3;
        strip.height = y - top;
        return y;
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

    private DropPanel settingsPanel() {
        DropPanel panel = empty(SETTINGS, "Settings", Icon.GEAR);
        boolean legacy = LegacyMode.active();
        int y = DragPanel.HEAD;
        for (DashboardScreen.Entry e : DashboardScreen.clientEntries(legacy)) {
            // these two have a panel of their own that leads to the page
            if (e.id().equals(ModuleSetsPage.ID) || e.id().equals(MacroEditorPage.ID)) continue;
            y = panel.body.add(pageItem(y, e.label(), e.id())).bottom();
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

    /** Opens a page of the window, which comes back here when it is closed. */
    private void page(String id) {
        minecraft.setScreen(new DashboardScreen(id, this));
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

    /** A group's name on a dark band inside a panel; pressing it folds the group. */
    private final class GroupRow extends Widget {
        private final ModuleGroup group;
        private final String id;

        GroupRow(int y, ModuleGroup group, String id) {
            bounds(0, y, DragPanel.WIDTH, 16);
            this.group = group;
            this.id = id;
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            boolean hot = contains(mx, my);
            if (hot) ui.cursor(CursorTypes.POINTING_HAND);
            int color = Colors.mulAlpha(ui.theme.dim(), hot ? 0.9f : 0.5f);
            ui.rect(x, y, width, height, ui.theme.header());
            MainPanel.small(ui, group.label.toUpperCase(Locale.ROOT), x + 8, y + 5, color);
            ui.icon(MenuState.folded(id) ? Icon.CHEVRON_DOWN : Icon.CHEVRON_UP, right() - 14, y + 5, 6, color);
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
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        if (minecraft.level == null) super.renderBackground(g, mouseX, mouseY, delta);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        fade.update(ui.dt);
        super.render(g, mouseX, mouseY, delta);
    }

    /** Escape in the search box leaves the search, not only the box. */
    @Override
    public boolean keyPressed(KeyEvent event) {
        if (searching && event.key() == GLFW.GLFW_KEY_ESCAPE && ui.popover() == null
                && (ui.focused() == null || ui.focused() == searchField)) {
            search(false);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    protected boolean onKey(int key, int modifiers) {
        if (key == GLFW.GLFW_KEY_F && (modifiers & InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER) != 0) {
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
