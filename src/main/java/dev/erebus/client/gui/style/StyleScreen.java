package dev.erebus.client.gui.style;

import com.mojang.blaze3d.platform.InputConstants;
import dev.erebus.client.BlatantMode;
import dev.erebus.client.Erebus;
import dev.erebus.client.LegacyMode;
import dev.erebus.client.gui.MenuState;
import dev.erebus.client.gui.Menus;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.dashboard.DashboardScreen;
import dev.erebus.client.gui.dashboard.Page;
import dev.erebus.client.gui.dashboard.PageScreen;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.TerminalView;
import dev.erebus.client.gui.widget.TextField;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.ModuleManager;
import dev.erebus.client.module.world.MapModule;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.render.font.Text;
import dev.erebus.client.theme.LegacyTheme;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Anim;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.InputQuirks;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A menu that covers the whole window and draws everything its own way. Here is what those menus have in common: what
 * there is to list, which module or page is open, searching, and the keys. A menu lays that out in {@link #build}.
 */
abstract class StyleScreen extends PageScreen {
    static final String FAVORITES = "favorites", MORE = "more";
    /** The room a page needs at least to look right. */
    protected static final int PAGE_W = 560, PAGE_H = 344;

    /** A list of modules, or of the things in the menu that aren't modules. */
    record Section(String id, String label, Icon icon, List<Tile> tiles) {
        /** How many of them are on. */
        long on() {
            return tiles.stream().filter(t -> t.on().getAsBoolean()).count();
        }
    }

    /** What a menu looked like when it was last closed, until the game closes. */
    private static final class Kept {
        String section;
        final Map<String, Float> scrolls = new HashMap<>();
        final Set<String> expanded = new HashSet<>();
    }

    private static final Map<MenuStyle, Kept> KEPT = new EnumMap<>(MenuStyle.class);

    private final Theme own;
    private final Anim fade = new Anim(0f, 14f);
    private final Kept kept;
    private String section;
    protected int areaW = 1, areaH = 1;
    /** What is typed in the search box. */
    protected String search = "";
    /** The search box, or null while there is none. */
    protected TextField searchField;
    /** The module whose settings are open, or null. */
    protected Module opened;
    /** The Client page that is open, or null, and every page made so far with what is picked in it. */
    protected String page;
    private final Map<String, Page> pages = new HashMap<>();
    private int pageWidth = PAGE_W;

    protected StyleScreen(MenuStyle style, Theme own) {
        super(Component.translatable("erebus.screen.dashboard"));
        this.own = own;
        kept = KEPT.computeIfAbsent(style, s -> new Kept());
        section = kept.section;
        fade.target(1f);
    }

    // ------------------------------------------------------------------ size and look

    /** The smallest window this menu is laid out for; in a smaller one all of it gets smaller. */
    protected abstract int minW();

    protected abstract int minH();

    /** The font it has while it keeps its own look. */
    protected Text.Face ownFace() {
        return Text.Face.SANS;
    }

    /** Opens what shows the menu best, for a picture of it. Nothing is built yet when this is called. */
    protected void pose() {
        section = id(Category.COMBAT);
    }

    /** How wide the window in a picture of it has to be, for a picture this much wider than it is tall. */
    int pictureW(float aspect) {
        return Math.round(Math.max(minW(), minH() * aspect));
    }

    private void fit() {
        float fit = Math.min(width / (float) minW(), height / (float) minH());
        // a picture shows the whole menu whatever size the player likes it
        scale = Math.min(fit, Math.min(fit, 1) * (isPreview() ? 1 : Erebus.client().uiScale.floatValue()));
        areaW = Math.round(width / scale);
        areaH = Math.round(height / scale);
    }

    @Override
    protected void init() {
        rebuild();
    }

    @Override
    public void rebuild() {
        boolean typing = searchField != null && ui.focused() == searchField;
        fit();
        searchField = null;
        super.rebuild();
        if (typing && searchField != null) ui.focus(searchField);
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
    protected Map<String, Float> keptScrolls() {
        return isPreview() ? null : kept.scrolls;
    }

    protected static boolean ownLook() {
        return Erebus.client().menuColors.is("Own");
    }

    /** The menu's own colors, or null for the player's theme. */
    @Override
    protected Theme screenTheme() {
        if (ownLook()) return own;
        return LegacyMode.active() ? LegacyTheme.get() : null;
    }

    @Override
    protected Text.Face face() {
        return ownLook() ? ownFace() : Text.Face.THEME;
    }

    @Override
    protected float frameAlpha() {
        return fade.get();
    }

    /** From 0 to 1 while the menu opens. */
    protected float shown() {
        return fade.get();
    }

    /** Nothing between the menu and the game, unless a menu wants it. */
    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        if (minecraft.level == null) super.extractBackground(g);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        fade.update(ui.dt);
        super.extractRenderState(g);
    }

    // ------------------------------------------------------------------ what there is to list

    protected static boolean legacy() {
        return LegacyMode.active();
    }

    protected Tile tile(Module m) {
        return new Tile(m.name, m.label(), m.description, m.icon(), m::isEnabled, m::toggle, m);
    }

    protected List<Tile> tiles(List<Module> modules) {
        return modules.stream().map(this::tile).toList();
    }

    /** The favorites, if there are any, and every category that has modules on this side. */
    protected List<Section> sections() {
        List<Section> all = new ArrayList<>();
        List<Module> starred = Erebus.modules().favorites(legacy());
        if (!starred.isEmpty()) all.add(new Section(FAVORITES, "Favorites", Icon.STAR, tiles(starred)));
        for (Category c : Category.values()) {
            List<Module> mods = Erebus.modules().byCategory(c, legacy());
            if (!mods.isEmpty()) all.add(new Section(id(c), c.label, c.icon, tiles(mods)));
        }
        return all;
    }

    protected static String id(Category c) {
        return c.name().toLowerCase(Locale.ROOT);
    }

    /** Everything that isn't a module: the Client pages, the map, Legacy mode and the other menus. */
    protected Section more() {
        List<Tile> all = new ArrayList<>();
        for (Entry e : clientEntries(legacy())) {
            all.add(new Tile(e.id(), e.label(), null, e.icon(), () -> e.id().equals(page), () -> page(e.id()), null));
        }
        all.add(new Tile("map", "Map", "Opens the world map.", Icon.MAP, () -> false, () -> {
            onClose();
            MapModule.openFullMap();
        }, null));
        all.add(new Tile("legacy", "Legacy mode", "The 1.8 side: only combat modules that work in 1.8.", Icon.SWORDS,
                LegacyMode::active, () -> {
                    LegacyMode.set(!legacy(), true);
                    opened = null;
                    rebuild();
                }, null));
        all.add(new Tile("menus", "Change menu", "Pick another menu. Nothing but the looks changes.", Icon.PANELS,
                () -> false, () -> minecraft.gui.setScreen(new StylePickerScreen(this, false)), null));
        return new Section(MORE, "More", Icon.GEAR, all);
    }

    /** The picked section of {@code all}: the one picked last, or Combat to begin with. */
    protected Section picked(List<Section> all) {
        for (Section s : all) if (s.id().equals(section)) return s;
        for (Section s : all) if (s.id().equals(id(Category.COMBAT))) return s;
        return all.getFirst();
    }

    /** What was picked last, or null. */
    protected String sectionId() {
        return section;
    }

    protected void pick(String id) {
        section = id;
        if (!isPreview()) kept.section = id;
        opened = null;
        page = null;
        search = "";
        rebuild();
    }

    protected boolean searching() {
        return !search.isBlank();
    }

    protected List<Tile> found() {
        return tiles(Erebus.modules().search(search, legacy()));
    }

    protected static int modulesOn() {
        return (int) Erebus.modules().all().stream().filter(m -> here(m) && m.isEnabled()).count();
    }

    protected static int modules() {
        return (int) Erebus.modules().all().stream().filter(StyleScreen::here).count();
    }

    private static boolean here(Module m) {
        return m.isAvailable() && ModuleManager.onSide(m, legacy());
    }

    /** What has to be said above a section, or null: the Blatant one comes with a warning. */
    protected static String note(Section s) {
        return s.id().equals(id(Category.BLATANT)) ? BlatantMode.panelNote() : null;
    }

    // ------------------------------------------------------------------ what a press does

    /** A press on something listed: left switches it, right opens its settings, middle makes it a favorite. */
    protected boolean press(Tile t, int button) {
        if (button > 2) return false;
        click();
        Module m = t.module();
        if (m == null || button == 0) {
            if (button == 0) t.press().run();
            return button == 0;
        }
        if (button == 1) {
            open(m);
            return true;
        }
        MenuState.toggleFavorite(m.name);
        rebuild();
        return true;
    }

    protected void click() {
        if (!Erebus.client().clickSounds.get()) return;
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.6f, 0.18f));
    }

    /** Opens a module's settings, or closes them with null. */
    protected void open(Module m) {
        opened = m;
        page = null;
        rebuild();
    }

    /** Opens a Client page, or closes the one there is with null. */
    protected void page(String id) {
        page = id;
        ui.focus(null);
        if (id != null) client(id).onShown();
        rebuild();
    }

    /** Whether something is open that lists more under it, kept until the game closes. */
    protected boolean expanded(String key) {
        return kept.expanded.contains(key);
    }

    protected void expand(String key) {
        if (!kept.expanded.remove(key)) kept.expanded.add(key);
        rebuild();
    }

    // ------------------------------------------------------------------ pages

    protected Entry entry(String id) {
        return clientEntries(false).stream().filter(e -> e.id().equals(id)).findFirst().orElseThrow();
    }

    private Page client(String id) {
        return pages.computeIfAbsent(id, key -> entry(key).open().apply(this));
    }

    /** Puts a Client page into {@code into}, cut off at the edges of its place. */
    protected void addPage(Container into, String id, int x, int y, int w, int h) {
        pageWidth = w;
        Page shown = client(id);
        shown.clearEmptyContent();
        Clip clip = into.add(new Clip());
        clip.bounds(x, y, w, h);
        shown.build(clip, x, y, w, h);
        clip.divider = !shown.fullWidth() && !shown.emptyContent() ? listWidth() : 0;
    }

    @Override
    public int listWidth() {
        return Math.min(DashboardScreen.LIST, Math.round(pageWidth * 0.42f));
    }

    /** Things cut off at the edges of their place, with a line between a page's list and its settings. */
    protected static class Clip extends Container {
        private int divider;

        @Override
        public void render(Ui ui, int mx, int my) {
            ui.g.enableScissor(x, y, right(), bottom());
            try {
                if (divider > 0) ui.rect(x + divider, y, 1, height, ui.theme.divider());
                super.render(ui, mx, my);
            } finally {
                ui.g.disableScissor();
            }
        }
    }

    // ------------------------------------------------------------------ keys

    /** Goes back one step. Returns false when there is nothing to go back from, and the menu closes. */
    protected boolean back() {
        if (page != null) page(null);
        else if (opened != null) open(null);
        else if (!search.isEmpty()) {
            search = "";
            rebuild();
        } else return false;
        return true;
    }

    /** The next place in a list: one step goes round at the ends, a longer one stops there. */
    static int step(int at, int by, int count) {
        if (count <= 0) return 0;
        return Math.abs(by) == 1 ? Math.floorMod(at + by, count) : Math.clamp(at + by, 0, count - 1);
    }

    protected TextField searchField(int x, int y, int w, int h, String placeholder) {
        searchField = new TextField(x, y, w, h, search, placeholder, 40).onChange(s -> {
            search = s;
            searched();
            rebuild();
        });
        return searchField;
    }

    /** Whether the search box is in use all the time, so the menu key has to close the menu from inside it too. */
    protected boolean alwaysTyping() {
        return false;
    }

    /** Called when what is searched for has changed. */
    protected void searched() {
    }

    /** Escape goes back a step instead of closing everything, also from inside the search box. */
    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE && ui.popover() == null && (ui.focused() == null
                || ui.focused() == searchField || ui.focused() instanceof TerminalView)) {
            if (back()) return true;
            ui.focus(null);
        }
        return super.keyPressed(event);
    }

    @Override
    protected boolean onKey(int key, int modifiers) {
        if (key == InputConstants.KEY_F && (modifiers & InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER) != 0
                && searchField != null) {
            ui.focus(searchField);
            return true;
        }
        boolean free = ui.focused() == null || alwaysTyping() && ui.focused() == searchField && search.isEmpty();
        if (free && Menus.closes(key)) {
            onClose();
            return true;
        }
        return false;
    }

    /** Typing anywhere searches. */
    @Override
    protected boolean onChar(String chars) {
        if (ui.focused() != null || searchField == null || chars.isBlank()) return false;
        ui.focus(searchField);
        return searchField.charTyped(ui, chars);
    }

    @Override
    public void onClose() {
        Erebus.config().save();
        super.onClose();
    }
}
