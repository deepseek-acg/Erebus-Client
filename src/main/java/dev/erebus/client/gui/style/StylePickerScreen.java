package dev.erebus.client.gui.style;

import com.mojang.blaze3d.platform.InputConstants;
import dev.erebus.client.Erebus;
import dev.erebus.client.gui.Menus;
import dev.erebus.client.gui.Touch;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.UiScreen;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.render.font.Text;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import java.util.EnumMap;
import java.util.Map;

/**
 * Lets the player pick a menu by its looks: a panel for each, with the real menu in it, drawn small. It opens by itself
 * for somebody who never picked one ({@link StylePrompt}), and from every menu through Change menu.
 */
public final class StylePickerScreen extends UiScreen {
    private static final int COLUMNS = 3, GAP = 10, EDGE = 20, HEAD = 46, FOOT = 40, NAME = 18;
    /** How wide the window is that the Vape and Window menus think they are in, in their panel. */
    private static final int WINDOW_W = 660;

    private final Screen back;
    /** Whether the player is asked, and can put it off, instead of having come here to change it. */
    private final boolean asked;
    private final Map<MenuStyle, UiScreen> previews = new EnumMap<>(MenuStyle.class);
    private MenuStyle picked = MenuStyle.byLabel(Erebus.client().menuStyle.get());
    /** The one shown big, or null. */
    private MenuStyle big;
    private final Anim fade = new Anim(0f, 12f);
    private int areaW = 1, areaH = 1, cardW = 1, cardH = 1;
    /** How much wider than tall the pictures are. */
    private float aspect = 1;

    /** {@code back} is where closing it leads: the screen it came from, or null for the game. */
    public StylePickerScreen(Screen back, boolean asked) {
        super(Component.translatable("erebus.screen.menus"));
        this.back = back;
        this.asked = asked;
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
    protected Theme screenTheme() {
        return Looks.PICKER;
    }

    @Override
    protected Text.Face face() {
        return Text.Face.SANS;
    }

    @Override
    protected float frameAlpha() {
        return fade.get();
    }

    @Override
    protected void init() {
        scale = Math.min(1f, Math.min(width / 640f, height / 360f));
        areaW = Math.round(width / scale);
        areaH = Math.round(height / scale);
        previews.clear();
        rebuild();
    }

    @Override
    protected void build() {
        if (big != null) {
            big();
            return;
        }
        int count = MenuStyle.values().length, rows = (count + COLUMNS - 1) / COLUMNS;
        cardW = (areaW - 2 * EDGE - (COLUMNS - 1) * GAP) / COLUMNS;
        cardH = Math.min((areaH - HEAD - FOOT - (rows - 1) * GAP) / rows, cardW * 3 / 4 + NAME);
        aspect = (cardW - 8) / (float) (cardH - NAME - 4);
        int top = HEAD + (areaH - HEAD - FOOT - rows * cardH - (rows - 1) * GAP) / 2;
        for (MenuStyle s : MenuStyle.values()) {
            int i = s.ordinal(), row = i / COLUMNS, inRow = Math.min(COLUMNS, count - row * COLUMNS);
            int left = (areaW - inRow * cardW - (inRow - 1) * GAP) / 2; // a row that isn't full is in the middle
            root.add(new Spot(left + i % COLUMNS * (cardW + GAP), top + row * (cardH + GAP), cardW, cardH,
                    (ui, at, hover) -> card(ui, at, s, hover)).press(b -> {
                        if (b > 1) return false;
                        // a second press, or a right-click, looks closer
                        if (b == 1 || picked == s) big = s;
                        picked = s;
                        rebuild();
                        return true;
                    }).tip(null));
        }
        int y = areaH - FOOT + 10, x = areaW - EDGE;
        x = button(x, y, "Use " + picked.label, Button.Style.PRIMARY, this::use);
        x = button(x, y, "Look closer", Button.Style.SECONDARY, () -> {
            big = picked;
            rebuild();
        });
        button(x, y, asked ? "Decide later" : "Cancel", Button.Style.GHOST, this::onClose);
    }

    /** One menu nearly as big as it will be. */
    private void big() {
        int y = areaH - FOOT + 10, x = areaW - EDGE;
        x = button(x, y, "Use " + big.label, Button.Style.PRIMARY, this::use);
        x = button(x, y, "Next", Button.Style.SECONDARY, () -> turn(1));
        x = button(x, y, "Previous", Button.Style.SECONDARY, () -> turn(-1));
        button(x, y, "All menus", Button.Style.GHOST, () -> {
            big = null;
            rebuild();
        });
    }

    /** A button that ends at {@code right}. Returns where the next one to the left ends. */
    private int button(int right, int y, String label, Button.Style style, Runnable run) {
        int w = Text.width(label) + 24, h = Touch.size(20, 26);
        root.add(new Button(right - w, y, w, h, label, style, run));
        return right - w - 6;
    }

    private void turn(int by) {
        MenuStyle[] all = MenuStyle.values();
        picked = big = all[StyleScreen.step(big.ordinal(), by, all.length)];
        rebuild();
    }

    private void use() {
        Menus.use(picked);
        // from a menu it goes straight to the new one; from the title screen or the game, back to what you were doing
        if (asked) minecraft.gui.setScreen(back);
        else Menus.open();
    }

    // ------------------------------------------------------------------ drawing

    private void card(Ui ui, Spot at, MenuStyle s, float hover) {
        boolean on = s == picked;
        int r = 8, accent = ui.theme.accent();
        Render2D.shadow(ui.g, at.x, at.y, at.width, at.height, r, 6, ui.fade(on ? Colors.withAlpha(accent, 0xB0)
                : 0x80000000));
        ui.round(at.x, at.y, at.width, at.height, r, Colors.lerp(0xFF202024, 0xFF2D2D33, hover));
        preview(ui, s, at.x + 4, at.y + 4, at.width - 8, at.height - NAME - 4);
        ui.border(at.x, at.y, at.width, at.height, r, on ? accent : Colors.withAlpha(0xFFFFFF, 0x24
                + Math.round(0x40 * hover)));
        if (on) ui.border(at.x + 1, at.y + 1, at.width - 2, at.height - 2, r - 1, accent);
        ui.textBold(s.label, at.x + (at.width - ui.widthBold(s.label)) / 2, at.bottom() - NAME + 5,
                on ? 0xFFFFFFFF : ui.theme.text());
    }

    /** The menu itself in a place of this screen, over something like a landscape. */
    private void preview(Ui ui, MenuStyle s, int x, int y, int w, int h) {
        ui.g.enableScissor(x, y, x + w, y + h);
        Render2D.gradientV(ui.g, x, y, w, h * 6 / 10, ui.fade(0xFF5D86B8), ui.fade(0xFFA9C4DA));
        Render2D.gradientV(ui.g, x, y + h * 6 / 10, w, h - h * 6 / 10, ui.fade(0xFF5C7F43), ui.fade(0xFF3B562B));
        UiScreen menu = previews.computeIfAbsent(s, style -> {
            UiScreen made = style.preview();
            int wide = made instanceof StyleScreen own ? own.pictureW(aspect) : WINDOW_W;
            made.init(wide, Math.round(wide / aspect));
            return made;
        });
        float size = w / (float) menu.width;
        ui.g.pose().pushMatrix();
        ui.g.pose().translate(x, y);
        ui.g.pose().scale(size, size);
        menu.extractRenderState(ui.g);
        ui.g.pose().popMatrix();
        ui.g.disableScissor();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        if (minecraft.level == null) super.extractBackground(g);
        int a = Math.round(0xF4 * fade.get());
        g.fillGradient(0, 0, width, height, Colors.withAlpha(0x101013, a), Colors.withAlpha(0x08080A, a));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        fade.update(ui.dt);
        super.extractRenderState(g);
    }

    @Override
    protected void renderFrame(Ui ui, int mx, int my) {
        String title = asked ? "Pick your Erebus menu" : "Change menu";
        if (big != null) title = big.label;
        ui.g.pose().pushMatrix();
        ui.g.pose().translate(EDGE, 12);
        ui.g.pose().scale(1.6f, 1.6f);
        ui.textBold(title, 0, 0, 0xFFFFFFFF);
        ui.g.pose().popMatrix();
        String under = big != null ? big.description : "They all do the same and only look and work differently. "
                + "You can change it any time with Change menu.";
        ui.text(ui.ellipsize(under, areaW - 2 * EDGE), EDGE, 31, ui.theme.dim());
        if (big == null) {
            ui.text(ui.ellipsize(picked.description, areaW - 2 * EDGE - 270), EDGE, areaH - FOOT + 16,
                    ui.theme.text());
            return;
        }
        int h = areaH - HEAD - FOOT, w = Math.min(areaW - 2 * EDGE, Math.round(h * aspect));
        int x = (areaW - w) / 2;
        Render2D.shadow(ui.g, x, HEAD, w, h, 4, 10, ui.fade(0xA0000000));
        preview(ui, big, x, HEAD, w, h);
        Render2D.outline(ui.g, x, HEAD, w, h, ui.fade(0x40FFFFFF));
    }

    // ------------------------------------------------------------------ keys

    @Override
    public boolean keyPressed(KeyEvent event) {
        int by = switch (event.key()) {
            case InputConstants.KEY_RIGHT -> 1;
            case InputConstants.KEY_LEFT -> -1;
            case InputConstants.KEY_DOWN -> COLUMNS;
            case InputConstants.KEY_UP -> -COLUMNS;
            default -> 0;
        };
        MenuStyle[] all = MenuStyle.values();
        if (by != 0) {
            picked = all[Math.floorMod(picked.ordinal() + by, all.length)];
            if (big != null) big = picked;
            rebuild();
            return true;
        }
        if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
            use();
            return true;
        }
        if (event.key() == InputConstants.KEY_ESCAPE && big != null) {
            big = null;
            rebuild();
            return true;
        }
        return super.keyPressed(event);
    }

    /** Leaves without picking. Somebody who was asked is asked again the next time the game starts. */
    @Override
    public void onClose() {
        if (asked) StylePrompt.later();
        minecraft.gui.setScreen(back);
    }
}
