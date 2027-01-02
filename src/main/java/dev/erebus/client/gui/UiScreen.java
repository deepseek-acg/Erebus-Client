package dev.erebus.client.gui;

import com.mojang.blaze3d.platform.InputConstants;

import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.render.font.Text;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;

/**
 * Base screen for Erebus UIs. Widgets live in a fixed-size design space that is scaled and
 * centered to fit the window, so layouts work at every GUI scale.
 */
public abstract class UiScreen extends net.minecraft.client.gui.screens.Screen {
    protected final Ui ui = new Ui();
    protected final Container root = new Container();
    protected float scale = 1f;
    protected float originX;
    protected float originY;

    protected UiScreen(Component title) {
        super(title);
    }

    /** Width of the design space. */
    protected abstract int designWidth();

    /** Height of the design space. */
    protected abstract int designHeight();

    /** Creates the widget tree. Called on open and whenever the window is resized. */
    protected abstract void build();

    /** Extra multiplier on top of fit-to-window scaling (1 = native GUI scale). */
    protected float userScale() {
        return 1f;
    }

    /** Scale applied this frame; subclasses may animate it. */
    protected float frameScale() {
        return scale;
    }

    /** Draws everything under the widgets (window frame etc.), in design space. */
    protected void renderFrame(Ui ui, int mx, int my) {
    }

    /** Draws above widgets but below the popover, in design space. */
    protected void renderOverlay(Ui ui, int mx, int my) {
    }

    /** Whether something {@link #renderOverlay} drew lies over a place, so the widgets there don't see the mouse. */
    protected boolean covered(int mx, int my) {
        return false;
    }

    /**
     * A theme this screen draws with instead of the client's own, or null for the client's. Applied every frame, so
     * clicks between frames see the same colors the widgets were drawn with.
     */
    protected dev.erebus.client.theme.Theme screenTheme() {
        return null;
    }

    /** The font this screen is drawn in, whatever the theme's font option says. */
    protected Text.Face face() {
        return Text.Face.THEME;
    }

    private boolean preview;

    /**
     * Makes this screen a picture of itself, drawn inside another screen with {@link #extractRenderState} at the size
     * it was initialized with: it never sees the mouse.
     */
    public void asPreview() {
        preview = true;
    }

    public boolean isPreview() {
        return preview;
    }

    private boolean inFont(java.util.function.BooleanSupplier run) {
        return Text.in(face(), run::getAsBoolean);
    }

    /** True for screens whose design space is the whole window at GUI scale (no fitting). */
    protected boolean fullWindow() {
        return false;
    }

    @Override
    protected void init() {
        if (fullWindow()) {
            scale = 1f;
        } else {
            float fit = Math.min((width - 16f) / designWidth(), (height - 16f) / designHeight());
            scale = Math.min(fit, userScale());
        }
        rebuild();
    }

    /**
     * Scroll positions this screen keeps after it's closed, so reopening it puts every panel back where it was (null =
     * forget them).
     */
    protected java.util.Map<String, Float> keptScrolls() {
        return null;
    }

    /**
     * Asks the game for typed text while this screen is open: 26.4 sends none otherwise, and typing searches the menus
     * without a text field being picked first. The game stops it by itself when the screen goes.
     */
    @Override
    public void added() {
        super.added();
        minecraft.textInputManager().startTextInput(this);
    }

    @Override
    public void removed() {
        java.util.Map<String, Float> kept = keptScrolls();
        if (kept != null) collectScrolls(root, kept);
        super.removed();
    }

    public void rebuild() {
        inFont(() -> {
            rebuildNow();
            return true;
        });
    }

    private void rebuildNow() {
        Widget focused = ui.focused();
        if (focused != null) ui.focus(null);
        ui.release();
        java.util.Map<String, Float> scrolls = new java.util.HashMap<>();
        boolean first = root.children().isEmpty();
        if (first && keptScrolls() != null) scrolls.putAll(keptScrolls());
        collectScrolls(root, scrolls);
        root.clear();
        root.bounds(0, 0, designWidth(), designHeight());
        ui.areaW = designWidth();
        ui.areaH = designHeight();
        build();
        if (!scrolls.isEmpty()) restoreScrolls(root, scrolls);
    }

    /** Where each keyed scroll panel is scrolled to. */
    private static void collectScrolls(dev.erebus.client.gui.widget.Container c, java.util.Map<String, Float> out) {
        for (Widget w : c.children()) {
            if (w instanceof dev.erebus.client.gui.widget.ScrollPanel p && p.key != null) out.put(p.key, p.targetScroll());
            if (w instanceof dev.erebus.client.gui.widget.Container inner) collectScrolls(inner, out);
        }
    }

    /** Puts rebuilt panels back where the ones with the same key were (after their content is laid out). */
    private static void restoreScrolls(dev.erebus.client.gui.widget.Container c, java.util.Map<String, Float> saved) {
        for (Widget w : c.children()) {
            if (w instanceof dev.erebus.client.gui.widget.ScrollPanel p && p.key != null && saved.containsKey(p.key)) p.setScroll(saved.get(p.key));
            if (w instanceof dev.erebus.client.gui.widget.Container inner) restoreScrolls(inner, saved);
        }
    }

    private void updateOrigin() {
        float s = frameScale();
        originX = (width - designWidth() * s) / 2f;
        originY = (height - designHeight() * s) / 2f + frameOffsetY();
    }

    /** Opacity of the whole window (fading in and out). */
    protected float frameAlpha() {
        return 1f;
    }

    /** How far down the window is drawn from its place (sliding in and out), in screen units. */
    protected float frameOffsetY() {
        return 0f;
    }

    protected double toLocalX(double x) {
        return (x - originX) / frameScale();
    }

    protected double toLocalY(double y) {
        return (y - originY) / frameScale();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        inFont(() -> {
            draw(g);
            return true;
        });
    }

    private void draw(GuiGraphicsExtractor g) {
        longPress();
        int mouseX = preview ? -10000 : g.mouseX(), mouseY = preview ? -10000 : g.mouseY();
        ui.begin(g);
        dev.erebus.client.theme.Theme own = screenTheme();
        if (own != null) ui.theme = own;
        updateOrigin();
        int mx = (int) Math.floor(toLocalX(mouseX));
        int my = (int) Math.floor(toLocalY(mouseY));
        ui.mouseX = mx;
        ui.mouseY = my;
        Widget pop = ui.popover();
        boolean overPopover = pop != null && pop.contains(mx, my);
        int wmx = overPopover ? -10000 : mx;
        int wmy = overPopover ? -10000 : my;

        g.pose().pushMatrix();
        g.pose().translate(originX, originY);
        g.pose().scale(frameScale(), frameScale());
        ui.alpha = Math.max(0f, Math.min(1f, frameAlpha()));
        try {
            renderFrame(ui, wmx, wmy);
            boolean under = covered(wmx, wmy);
            root.render(ui, under ? -10000 : wmx, under ? -10000 : wmy);
            renderOverlay(ui, wmx, wmy);
            if (pop != null) pop.render(ui, mx, my);
            String tip = ui.takeTooltip();
            if (tip != null) drawTooltip(tip, mx, my);
        } finally {
            ui.alpha = 1f;
        }
        g.pose().popMatrix();
    }

    /** A wrapped description bubble near the mouse, kept inside the design space. */
    protected void drawTooltip(String text, int mx, int my) {
        java.util.List<String> lines = ui.wrap(text, 190);
        int w = 0;
        for (String l : lines) w = Math.max(w, ui.width(l));
        w += 14;
        int h = lines.size() * 11 + 9;
        int x = mx + 10;
        int y = my + 12;
        if (x + w > designWidth() - 2) x = mx - w - 6;
        if (y + h > designHeight() - 2) y = my - h - 6;
        x = Math.max(2, x);
        y = Math.max(2, y);
        int r = ui.smallRadius();
        dev.erebus.client.render.Render2D.shadow(ui.g, x, y, w, h, r, 4, 0x70000000);
        ui.round(x, y, w, h, r, dev.erebus.client.util.Colors.withAlpha(ui.theme.get(dev.erebus.client.theme.ThemeColor.BACKGROUND), 0xF7));
        ui.border(x, y, w, h, r, ui.theme.border());
        int ly = y + 5;
        for (String l : lines) {
            ui.text(l, x + 7, ly, ui.theme.text());
            ly += 11;
        }
    }

    /**
     * A mouse button from a game event in the numbering the widgets use: 0 left, 1 right, 2 middle. The game reports SDL
     * buttons (1 left, 2 middle, 3 right), so every screen entry point converts with this first.
     */
    public static int widgetButton(int sdlButton) {
        return switch (sdlButton) {
            case 1 -> 0;
            case 3 -> 1;
            case 2 -> 2;
            case 4 -> 3;
            case 5 -> 4;
            default -> sdlButton;
        };
    }

    /** The finger on the screen, in Touch mode. */
    private final TouchPress touch = new TouchPress();
    private MouseButtonEvent touched;
    private boolean touchedTwice;

    /** With Touch mode on a left press waits until it is a tap, a long press (right-click), a drag or a scroll. */
    @Override
    public final boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!Touch.on() || widgetButton(event.button()) != 0) return onPress(event, doubleClick);
        touch.down(event.x(), event.y(), System.currentTimeMillis());
        touched = event;
        touchedTwice = doubleClick;
        return true;
    }

    @Override
    public final boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (!touch.active() || widgetButton(event.button()) != 0) return onDrag(event, dx, dy);
        switch (touch.move(event.x(), event.y(), this::dragsAt)) {
            case GRAB -> {
                onPress(touched, touchedTwice);
                onDrag(event, event.x() - touch.x(), event.y() - touch.y());
            }
            case DRAG -> onDrag(event, dx, dy);
            case SCROLL -> mouseScrolled(touch.x(), touch.y(), 0,
                    touch.scrolled(event.y()) / frameScale() / dev.erebus.client.gui.widget.ScrollPanel.STEP);
            default -> {
            }
        }
        return true;
    }

    @Override
    public final boolean mouseReleased(MouseButtonEvent event) {
        if (!touch.active() || widgetButton(event.button()) != 0) return onRelease(event);
        TouchPress.Up up = touch.up();
        if (up == TouchPress.Up.TAP) onPress(touched, touchedTwice);
        if (up != TouchPress.Up.NOTHING) onRelease(event);
        return true;
    }

    /** A finger that has rested long enough is a right-click where it is. */
    private void longPress() {
        if (!touch.longPress(System.currentTimeMillis())) return;
        MouseButtonEvent right = new MouseButtonEvent(touch.x(), touch.y(),
                new MouseButtonInfo(InputConstants.MOUSE_BUTTON_RIGHT, 0));
        onPress(right, false);
        onRelease(right);
    }

    /**
     * Whether a finger at a place of the window drags what is there, going mostly {@code sideways} or not. Everywhere
     * else it scrolls.
     */
    protected boolean dragsAt(double x, double y, boolean sideways) {
        double mx = toLocalX(x), my = toLocalY(y);
        Widget pop = ui.popover();
        return pop != null ? pop.contains(mx, my) && pop.drags(mx, my, sideways) : root.drags(mx, my, sideways);
    }

    /** A press of a mouse button, or what a finger did that counts as one. */
    protected boolean onPress(MouseButtonEvent event, boolean doubleClick) {
        double mx = toLocalX(event.x());
        double my = toLocalY(event.y());
        int button = widgetButton(event.button());
        ui.offsetY = 0;
        Widget pop = ui.popover();
        if (pop != null) {
            if (pop.contains(mx, my)) {
                return inFont(() -> pop.mouseClicked(ui, mx, my, button) || true);
            }
            ui.closePopover();
            return true;
        }
        Widget focused = ui.focused();
        if (focused != null && !focused.contains(mx, my + ui.focusedOffsetY())) ui.focus(null);
        return inFont(() -> root.mouseClicked(ui, mx, my, button)) || super.mouseClicked(event, doubleClick);
    }

    protected boolean onDrag(MouseButtonEvent event, double dx, double dy) {
        Widget c = ui.captured();
        if (c != null) {
            c.mouseDragged(ui, toLocalX(event.x()), toLocalY(event.y()) + ui.capturedOffsetY(), widgetButton(event.button()));
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    protected boolean onRelease(MouseButtonEvent event) {
        Widget c = ui.captured();
        if (c != null) {
            c.mouseReleased(ui, toLocalX(event.x()), toLocalY(event.y()) + ui.capturedOffsetY(), widgetButton(event.button()));
            ui.release();
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        double mx = toLocalX(x);
        double my = toLocalY(y);
        ui.offsetY = 0;
        Widget pop = ui.popover();
        if (pop != null && pop.contains(mx, my)) return pop.mouseScrolled(ui, mx, my, scrollY);
        return root.mouseScrolled(ui, mx, my, scrollY) || super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        ui.takeSwallowChar();
        Widget focused = ui.focused();
        if (focused != null && inFont(() -> focused.keyPressed(ui, event.key(), event.modifiers()))) return true;
        if (ui.popover() != null && event.key() == InputConstants.KEY_ESCAPE) {
            ui.closePopover();
            return true;
        }
        if (onKey(event.key(), event.modifiers())) return true;
        return super.keyPressed(event);
    }

    /** Screen-level shortcuts, called when no focused widget consumed the key. */
    protected boolean onKey(int key, int modifiers) {
        return false;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (ui.takeSwallowChar()) return true;
        Widget focused = ui.focused();
        if (focused != null && inFont(() -> focused.charTyped(ui, event.codepointAsString()))) return true;
        return onChar(event.codepointAsString()) || super.charTyped(event);
    }

    /** Typed characters that no focused widget consumed. */
    protected boolean onChar(String chars) {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
