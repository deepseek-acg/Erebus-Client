package dev.erebus.client.gui.dropdown;

import com.mojang.blaze3d.platform.InputConstants;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.Erebus;
import dev.erebus.client.LegacyMode;
import dev.erebus.client.gui.MenuState;
import dev.erebus.client.gui.Menus;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.UiScreen;
import dev.erebus.client.gui.dashboard.DashboardScreen;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.gui.widget.SettingsBuilder;
import dev.erebus.client.gui.widget.TextBlock;
import dev.erebus.client.gui.widget.TextField;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.ModuleGroup;
import dev.erebus.client.render.brand.ErebusLogo;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.theme.LegacyTheme;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.InputQuirks;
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
 * The other shape of the menu: a panel for each category over the whole screen, with a module's settings opening under
 * it. The Client panel leads to the pages of the {@link DashboardScreen}, which come back here when they are closed.
 */
public final class DropdownScreen extends UiScreen {
    private static final int TOP = 34, GAP = 8;
    /** Panels side by side at the menu's full size; a window too narrow for them makes the menu smaller. */
    private static final int COLUMNS = 7;
    /** What a panel under another one keeps at least when the one above it is long. */
    private static final int LEAST = 70;
    /** The order panels take their columns in: the long ones first, so the short ones end up under each other. */
    private static final List<Category> ORDER = List.of(Category.COMBAT, Category.MOVEMENT, Category.RENDER,
            Category.BASEFINDING, Category.PLAYER, Category.WORLD, Category.MISC, Category.BLATANT);

    /** Kept until the game closes: open settings, the panel on top last, and scroll positions. */
    private static final Set<String> OPEN = new HashSet<>();
    private static final LinkedHashSet<String> STACK = new LinkedHashSet<>();
    private static final Map<String, Float> SCROLLS = new HashMap<>();

    private final Anim fade = new Anim(0f, 14f);
    private int areaW = 1, areaH = 1;
    private String search = "";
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
        float fit = width / (float) (COLUMNS * (DropPanel.WIDTH + GAP) + GAP);
        scale = Math.min(fit, Erebus.client().uiScale.floatValue());
        areaW = Math.round(width / scale);
        areaH = Math.round(height / scale);
        rebuild();
    }

    @Override
    protected Map<String, Float> keptScrolls() {
        return SCROLLS;
    }

    @Override
    protected Theme screenTheme() {
        return LegacyMode.active() ? LegacyTheme.get() : null;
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
        if (typing) ui.focus(searchField);
    }

    @Override
    protected void build() {
        topBar();
        boolean legacy = LegacyMode.active();
        List<DropPanel> panels = new ArrayList<>();
        modules(panels, "favorites", "Favorites", Icon.STAR, Erebus.modules().favorites(legacy));
        for (Category c : ORDER) {
            modules(panels, c.name().toLowerCase(Locale.ROOT), c.label, c.icon, Erebus.modules().byCategory(c, legacy));
        }
        if (search.isBlank()) panels.add(clientPanel());
        layOut(panels);
        Stack stack = root.add(new Stack());
        STACK.forEach(id -> panels.stream().filter(p -> p.id.equals(id)).forEach(stack::add));
        panels.stream().filter(p -> !STACK.contains(p.id)).forEach(p -> stack.children().add(0, p));
        if (panels.isEmpty()) {
            root.add(new Drawable(0, TOP + 30, areaW, 12, (ui, self, mx, my) -> ui.textCentered(
                    "Nothing matches “" + search.trim() + "”.", areaW / 2, self.y, ui.theme.text())));
        }
    }

    private void topBar() {
        searchField = root.add(new TextField(areaW / 2 - 105, 8, 210, 18, search,
                LegacyMode.active() ? "Search the 1.8 side" : "Search modules", 40).icon(Icon.SEARCH).onChange(s -> {
                    search = s;
                    rebuild();
                }));
        int x = areaW - GAP - 22;
        x = tool(x, Icon.CLOSE, "Close", this::onClose);
        x = tool(x, Icon.WINDOW, "Switch to the window menu", () -> Menus.use("Window"));
        x = tool(x, Icon.MAP, "Open map", () -> {
            onClose();
            dev.erebus.client.module.world.MapModule.openFullMap();
        });
        if (MenuState.moved()) x = tool(x, Icon.GRID, "Put the panels back in place", () -> {
            MenuState.tidy();
            rebuild();
        });
        boolean legacy = LegacyMode.active();
        root.add(new Button(x - 62, 6, 84, 22, legacy ? "Modern mode" : "Legacy mode", Button.Style.SECONDARY, () -> {
            LegacyMode.set(!legacy, true);
            rebuild();
        }).tooltip(legacy ? "Switch to the modern side: 1.9+ combat modules and your own theme."
                : "Switch to the legacy side: only combat modules that work in 1.8."));
    }

    private int tool(int x, Icon icon, String tip, Runnable run) {
        root.add(new Button(x, 6, 22, 22, "", Button.Style.SECONDARY, run).icon(icon).tooltip(tip));
        return x - 26;
    }

    /** Adds a panel listing {@code mods}, unless there is nothing to list in it. */
    private void modules(List<DropPanel> panels, String id, String title, Icon icon, List<Module> mods) {
        boolean searching = !search.isBlank();
        List<Module> shown = searching // in the search's own order, best match first
                ? Erebus.modules().search(search, LegacyMode.active()).stream().filter(mods::contains).toList() : mods;
        if (shown.isEmpty()) return;
        DropPanel panel = new DropPanel(id, title, icon,
                () -> mods.stream().filter(Module::isEnabled).count() + "/" + mods.size(), areaW, areaH, this::rebuild);
        panel.showAll = searching;
        boolean grouped = !searching && !id.equals("favorites")
                && mods.stream().map(Module::listGroup).distinct().count() > 1;
        int y = DropPanel.HEAD + 1;
        ModuleGroup under = null;
        for (Module m : shown) {
            String group = grouped ? id + ":" + m.listGroup().name() : null;
            if (grouped && m.listGroup() != under) {
                under = m.listGroup();
                y = panel.body.add(new GroupRow(y, under, group)).bottom();
            }
            if (grouped && MenuState.folded(group)) continue;
            String key = id + ":" + m.name;
            boolean open = OPEN.contains(key);
            y = panel.body.add(new DropRow(y, m, open, () -> {
                if (!OPEN.remove(key)) OPEN.add(key);
                rebuild();
            }, this::rebuild)).bottom();
            if (open) y = settings(panel.body, m, y);
        }
        panels.add(panel);
    }

    /** A module's settings, on a darker strip under its row. Returns the y below them. */
    private int settings(Container body, Module m, int top) {
        int x = 8, w = DropPanel.WIDTH - 16;
        Drawable strip = body.add(new Drawable(1, top, DropPanel.WIDTH - 2, 0, (ui, self, mx, my) -> {
            ui.rect(self.x, self.y, self.width, self.height, ui.fade(0x38000000));
            ui.rect(self.x, self.y, 1, self.height, ui.fade(Colors.mulAlpha(ui.theme.accent(), 0.6f)));
        }));
        int y = top + 4;
        if (m.shownWarning() != null) {
            TextBlock note = body.add(new TextBlock(x, y, w, m.shownWarning(), TextBlock.Tone.DIM));
            y = note.bottom() + 6;
        }
        for (Module.Action a : m.actions()) {
            body.add(new Button(x, y, w, 16, a.label(), Button.Style.PRIMARY, () -> {
                onClose();
                a.run().run();
            }));
            y += 20;
        }
        y = SettingsBuilder.build(body, m.settings(), x, y, w, areaW, areaH, this::rebuild);
        y = SettingsBuilder.row(body, m.keybind, x, y, w, areaW, areaH, this::rebuild) + 2;
        strip.height = y - top;
        return y;
    }

    private DropPanel clientPanel() {
        DropPanel panel = new DropPanel("client", "Client", Icon.SLIDERS, null, areaW, areaH, this::rebuild);
        int y = DropPanel.HEAD + 1;
        for (DashboardScreen.Entry e : DashboardScreen.clientEntries(LegacyMode.active())) {
            y = panel.body.add(new LinkRow(y, e)).bottom();
        }
        return panel;
    }

    /** Puts dragged panels where they were left, and the others in columns. */
    private void layOut(List<DropPanel> panels) {
        int room = areaH - TOP - GAP;
        List<DropPanel> own = new ArrayList<>();
        for (DropPanel p : panels) {
            MenuState.Spot spot = MenuState.spot(p.id);
            if (spot == null) {
                own.add(p);
                continue;
            }
            // saved in a window of another size, maybe: keep it on the screen, with some of its list in view
            int x = Math.max(0, Math.min(areaW - DropPanel.WIDTH, spot.x()));
            int y = Math.max(0, Math.min(areaH - Math.min(p.wanted(), LEAST), spot.y()));
            p.place(x, y, Math.min(p.wanted(), areaH - y));
        }
        // a panel keeps its column whatever is open in it: they are shared out by the number of modules alone
        int columns = Math.max(1, (areaW - GAP) / (DropPanel.WIDTH + GAP));
        int[] column = DropLayout.columns(own.stream().mapToInt(p -> p.body.children().size() + 2).toArray(), columns);
        int used = Math.min(columns, own.size());
        int left = Math.max(GAP, (areaW - used * (DropPanel.WIDTH + GAP) + GAP) / 2);
        for (int c = 0; c < used; c++) {
            int at = c;
            List<DropPanel> stacked = new ArrayList<>();
            for (int i = 0; i < own.size(); i++) if (column[i] == at) stacked.add(own.get(i));
            int[] tall = DropLayout.heights(stacked.stream().mapToInt(DropPanel::wanted).toArray(), room, GAP, LEAST);
            int y = TOP;
            for (int i = 0; i < tall.length; i++) {
                stacked.get(i).place(left + c * (DropPanel.WIDTH + GAP), y, tall[i]);
                y += tall[i] + GAP;
            }
        }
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
                if (!(children.get(i) instanceof DropPanel p) || !p.contains(mx, my)) continue;
                STACK.remove(p.id);
                STACK.add(p.id);
                children.remove(i);
                children.add(p);
                return p.mouseClicked(ui, mx, my, button);
            }
            return false;
        }
    }

    /** A group's name inside a panel; pressing it folds the group. */
    private final class GroupRow extends Widget {
        private final ModuleGroup group;
        private final String id;

        GroupRow(int y, ModuleGroup group, String id) {
            bounds(1, y, DropPanel.WIDTH - 2, 14);
            this.group = group;
            this.id = id;
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            boolean hot = contains(mx, my);
            if (hot) ui.cursor(CursorTypes.POINTING_HAND);
            int color = hot ? ui.theme.text() : Colors.mulAlpha(ui.theme.accent(), 0.85f);
            int tw = ui.text(group.label, x + 6, Ui.centerY(y, height) + 1, color);
            ui.rect(x + 10 + tw, y + height / 2 + 1, Math.max(0, width - tw - 26), 1, ui.fade(ui.theme.divider()));
            ui.icon(MenuState.folded(id) ? Icon.CHEVRON_RIGHT : Icon.CHEVRON_DOWN, right() - 10, y + 5, 6, color);
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (!contains(mx, my) || button > 1) return false;
            MenuState.toggleFolded(id);
            rebuild();
            return true;
        }
    }

    /** A row of the Client panel: opens a page of the window menu. */
    private final class LinkRow extends Widget {
        private final DashboardScreen.Entry entry;

        LinkRow(int y, DashboardScreen.Entry entry) {
            bounds(1, y, DropPanel.WIDTH - 2, DropRow.HEIGHT);
            this.entry = entry;
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            boolean hot = contains(mx, my);
            if (hot) {
                ui.cursor(CursorTypes.POINTING_HAND);
                ui.rect(x, y, width, height, ui.fade(ui.theme.hover()));
            }
            ui.icon(entry.icon(), x + 7, y + (height - 9) / 2f, 9, hot ? ui.theme.accent() : ui.theme.dim());
            ui.text(entry.label(), x + 21, Ui.centerY(y, height),
                    Colors.lerp(ui.theme.dim(), ui.theme.text(), hot ? 1f : 0.45f));
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (button != 0 || !contains(mx, my)) return false;
            minecraft.gui.setScreen(new DashboardScreen(entry.id(), DropdownScreen.this));
            return true;
        }
    }

    // ------------------------------------------------------------------ frame and input

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY();
        float delta = g.partialTicks();
        if (minecraft.level == null) super.extractBackground(g);
        else g.fill(0, 0, width, height, Colors.withAlpha(0x000000, Math.round(0x78 * fade.get())));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY();
        float delta = g.partialTicks();
        fade.update(ui.dt);
        super.extractRenderState(g);
    }

    @Override
    protected void renderFrame(Ui ui, int mx, int my) {
        Theme t = ui.theme;
        ui.rect(0, 0, areaW, TOP - 4, ui.fade(Colors.withAlpha(t.background(), 0xE0)));
        ui.rect(0, TOP - 4, areaW, 1, ui.fade(t.border()));
        ErebusLogo.lockup(ui.g, GAP + 2, TOP * 0.5f, 26, 11f, t.accent(), t.accent2(), t.accent(), t.accent2(),
                ui.alpha, minecraft.getWindow().getGuiScale() * frameScale());
    }

    @Override
    protected boolean onKey(int key, int modifiers) {
        if (key == InputConstants.KEY_F && (modifiers & InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER) != 0) {
            ui.focus(searchField);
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
        ui.focus(searchField);
        return searchField.charTyped(ui, chars);
    }

    @Override
    public void onClose() {
        Erebus.config().save();
        super.onClose();
    }
}
