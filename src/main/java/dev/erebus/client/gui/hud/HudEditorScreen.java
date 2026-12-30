package dev.erebus.client.gui.hud;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorType;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.Erebus;
import dev.erebus.client.gui.Touch;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.UiScreen;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.hud.HudElement;
import dev.erebus.client.hud.HudManager;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Colors;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Drag HUD elements into place and resize them. Positions snap to a grid (hold Alt to move freely) and are stored
 * relative to the nearest screen edge. Dragging one of an element's corners resizes it with the opposite corner kept
 * in place, in 5% steps (Alt: freely); scrolling over an element, or + and - for the selected one, resizes it by 10%.
 */
public final class HudEditorScreen extends UiScreen {
    private static final int GRID = 4;
    private static final int EDGE_MARGIN = 2;
    /** How close to a corner (GUI pixels) a click grabs it for resizing. */
    private static final int HANDLE_REACH = 4;
    private static final double SCALE_SNAP = 0.05;
    private static final double SCALE_STEP = 0.1;
    private static CursorType diagonalDown, diagonalUp;

    private final Screen parent;
    private HudElement dragging;
    /** The element being resized by a corner, the corner held (right? bottom?) and the opposite corner, which stays put. */
    private HudElement resizing;
    private boolean gripRight, gripBottom;
    private int fixX, fixY;
    private HudElement selected;
    private int grabX;
    private int grabY;
    private int toolbarBottom;
    private boolean toolbarHidden;
    private final List<dev.erebus.client.gui.widget.Widget> toolbar = new ArrayList<>();

    public HudEditorScreen(Screen parent) {
        super(Component.translatable("erebus.screen.hud_editor"));
        this.parent = parent;
    }

    @Override
    protected boolean fullWindow() {
        return true;
    }

    @Override
    protected int designWidth() {
        return width;
    }

    @Override
    protected int designHeight() {
        return height;
    }

    @Override
    protected void build() {
        HudManager hud = Erebus.hud();
        List<String> presets = new ArrayList<>(HudManager.PRESETS.keySet());
        int bh = 16;
        int gap = 3;
        int margin = 6;
        // measured through Text, not font: the toolbar is drawn in Erebus Sans when the theme's font is on
        int titleW = dev.erebus.client.render.font.Text.width("HUD editor", true) + 16 <= width - 24
                ? dev.erebus.client.render.font.Text.width("HUD editor", true) + 16 : 0;
        int resetW = dev.erebus.client.render.font.Text.width("Reset") + 14;
        int doneW = dev.erebus.client.render.font.Text.width("Done") + 18;
        int maxRight = width - margin;
        // presets, reset and done wrap onto another row instead of running off a narrow window
        int count = presets.size() + 2;
        int[] widths = new int[count];
        int[] xs = new int[count];
        int[] ys = new int[count];
        for (int i = 0; i < presets.size(); i++) widths[i] = dev.erebus.client.render.font.Text.width(presets.get(i)) + 14;
        widths[count - 2] = resetW;
        widths[count - 1] = doneW;
        int row = 0;
        int contentRight = margin + titleW;
        int x = margin + titleW;
        for (int i = 0; i < count; i++) {
            int w = widths[i];
            if (x > margin + titleW && x + w > maxRight) {
                row++;
                x = margin + titleW;
            }
            w = Math.max(24, Math.min(w, maxRight - x));
            // even a button wider than the whole window stays inside it
            w = Math.min(w, Math.max(1, width));
            if (x + w > width) x = Math.max(0, width - w);
            xs[i] = x;
            ys[i] = 6 + row * (bh + gap);
            widths[i] = w;
            contentRight = Math.max(contentRight, x + w);
            x += w + gap;
        }
        // compact and centered when everything fits, wider only when the buttons had to wrap
        int barW = Math.min(width, Math.max(24, contentRight + margin));
        int barX = Math.max(0, (width - barW) / 2);
        for (int i = 0; i < count; i++) xs[i] += barX;
        int barY = 2;
        int barH = (row + 1) * (bh + gap) - gap + 8;
        toolbar.clear();
        toolbar.add(root.add(new Drawable(barX, barY, barW, barH, (ui, self, mx, my) -> {
            int r = ui.theme.radius;
            if (ui.theme.shadow) Render2D.shadow(ui.g, self.x, self.y, self.width, self.height, r, 6, 0x80000000);
            ui.round(self.x, self.y, self.width, self.height, r, ui.theme.background());
            ui.border(self.x, self.y, self.width, self.height, r, ui.theme.border());
            if (titleW > 0) ui.textBold("HUD editor", self.x + 8, Ui.centerY(self.y, self.height), ui.theme.text());
        })));
        for (int i = 0; i < presets.size(); i++) {
            String name = presets.get(i);
            toolbar.add(root.add(new Button(xs[i], ys[i], widths[i], bh, name, Button.Style.SECONDARY, () -> {
                hud.applyPreset(name);
                selected = null;
            }).active(() -> name.equals(hud.preset()))));
        }
        toolbar.add(root.add(new Button(xs[count - 2], ys[count - 2], widths[count - 2], bh, "Reset", Button.Style.GHOST, () -> {
            hud.resetLayout();
            Notifications.info("HUD", "Layout reset");
        })));
        toolbar.add(root.add(new Button(xs[count - 1], ys[count - 1], widths[count - 1], bh, "Done", Button.Style.PRIMARY, this::onClose)));
        toolbarBottom = barY + barH;

        toolbar.add(root.add(new Drawable(0, toolbarBottom + 4, width, 10, (ui, self, mx, my) ->
                ui.textCentered(ui.ellipsize(Touch.on() ? "Drag to move · Corners to resize · Hold to hide"
                        : "Drag to move · Scroll or corners to resize · Alt for free movement · "
                                + "Arrows nudge · Right-click hides · H toggles toolbar",
                        width - 16), width / 2, self.y, Colors.mulAlpha(ui.theme.text(), 0.85f)))));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY();
        float delta = g.partialTicks();
        // get the toolbar out of the way while dragging, so elements can be placed under it
        for (dev.erebus.client.gui.widget.Widget w : toolbar) w.visible = !toolbarHidden && dragging == null && resizing == null;
        super.extractRenderState(g);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY();
        float delta = g.partialTicks();
        if (minecraft.level == null) {
            super.extractBackground(g);
        }
        g.fill(0, 0, width, height, 0x38000000);
        int line = 0x0EFFFFFF;
        for (int x = 0; x < width; x += GRID * 4) g.fill(x, 0, x + 1, height, line);
        for (int y = 0; y < height; y += GRID * 4) g.fill(0, y, width, y + 1, line);
        int guide = 0x30FFFFFF;
        for (int y = 0; y < height; y += 6) g.fill(width / 2, y, width / 2 + 1, y + 3, guide);
        for (int x = 0; x < width; x += 6) g.fill(x, height / 2, x + 3, height / 2 + 1, guide);
    }

    @Override
    protected void renderFrame(Ui ui, int mx, int my) {
        Theme t = ui.theme;
        Grip grip = resizing == null && dragging == null ? gripAt(mx, my) : null;
        HudElement hovered = dragging != null ? dragging : resizing != null ? resizing : grip != null ? grip.e : elementAt(mx, my);
        if (resizing != null) ui.cursor(diagonal(gripRight == gripBottom));
        else if (grip != null) ui.cursor(diagonal(grip.right == grip.bottom));
        else if (hovered != null) ui.cursor(dragging != null ? CursorTypes.RESIZE_ALL : CursorTypes.POINTING_HAND);
        for (HudElement e : Erebus.hud().all()) {
            if (!e.isEnabled() || e.isBroken()) continue; // a failed element has no frame to drag
            if (e != dragging && e != resizing) e.layout(ui, width, height, true);
            ui.rect(e.x - 2, e.y - 2, e.width + 4, e.height + 4, e == hovered || e == selected ? 0x1EFFFFFF : 0x0CFFFFFF);
            e.render(ui, true);
            boolean hot = e == hovered || e == selected;
            int outline = hot ? t.accent() : Colors.withAlpha(t.accent(), 0x90);
            Render2D.dashedOutline(ui.g, e.x - 2, e.y - 2, e.width + 4, e.height + 4, outline, 3);
            if (hot && dragging == null) handles(ui, e);
            if (e == dragging || e == resizing) {
                String text = e == resizing ? "size " + Math.round(e.scale.get() * 100) + "%"
                        : "anchored " + e.anchorLabel() + " · " + e.offX + ", " + e.offY;
                String info = ui.ellipsize(text, Math.max(24, width - 8));
                int iw = Math.min(width, ui.width(info) + 8);
                int iy = e.y + e.height + 4 + 11 <= height ? e.y + e.height + 4 : e.y - 30;
                iy = Math.max(0, Math.min(height - 11, iy));
                int ix = Math.max(0, Math.min(width - iw, e.x - 2));
                ui.round(ix, iy, iw, 11, 2, Colors.withAlpha(0x000000, 0xB0));
                ui.text(info, ix + 4, iy + 2, t.text());
            }
            if (hot) {
                String label = ui.ellipsize(e.name, Math.max(24, width - 8));
                int lw = Math.min(width, ui.width(label) + 8);
                int ly = e.y - 15 >= 0 ? e.y - 15 : e.y + e.height + 4;
                ly = Math.max(0, Math.min(height - 11, ly));
                int lx = Math.max(0, Math.min(width - lw, e.x - 2));
                ui.round(lx, ly, lw, 11, 2, t.accent());
                ui.text(label, lx + 4, ly + 2, t.onAccent());
            }
        }
    }

    /** Small squares on the four corners of the outline: grab one to resize. */
    private static void handles(Ui ui, HudElement e) {
        // the same size rule as gripAt: a tiny element is dragged, not resized by a corner, so it shows no handles
        if (e.width < HANDLE_REACH * 3 || e.height < HANDLE_REACH * 3) return;
        int x0 = e.x - 2, y0 = e.y - 2, x1 = e.x + e.width + 1, y1 = e.y + e.height + 1;
        int fill = ui.theme.accent();
        for (int[] c : new int[][]{{x0, y0}, {x1, y0}, {x0, y1}, {x1, y1}}) {
            ui.rect(c[0] - 2, c[1] - 2, 5, 5, 0xE0000000);
            ui.rect(c[0] - 1, c[1] - 1, 3, 3, fill);
        }
    }

    /** The diagonal resize cursor: top-left to bottom-right ({@code down}) or bottom-left to top-right. */
    private static CursorType diagonal(boolean down) {
        if (diagonalDown == null) {
            diagonalDown = CursorType.createStandardCursor(5 /* SDL_SYSTEM_CURSOR_NWSE_RESIZE */, "resize_nwse", CursorTypes.RESIZE_ALL);
            diagonalUp = CursorType.createStandardCursor(6 /* SDL_SYSTEM_CURSOR_NESW_RESIZE */, "resize_nesw", CursorTypes.RESIZE_ALL);
        }
        return down ? diagonalDown : diagonalUp;
    }

    private record Grip(HudElement e, boolean right, boolean bottom) {
    }

    /** The element corner under the cursor, topmost element first, or null. */
    private Grip gripAt(double mx, double my) {
        List<HudElement> all = Erebus.hud().all();
        for (int i = all.size() - 1; i >= 0; i--) {
            HudElement e = all.get(i);
            if (!e.isEnabled() || e.width <= 0 || e.height <= 0) continue;
            // too small to grab a corner without covering the whole element: drag it instead, or scroll / + and -
            if (e.width < HANDLE_REACH * 3 || e.height < HANDLE_REACH * 3) continue;
            int x0 = e.x - 2, y0 = e.y - 2, x1 = e.x + e.width + 1, y1 = e.y + e.height + 1;
            boolean nearL = Math.abs(mx - x0) <= HANDLE_REACH, nearR = Math.abs(mx - x1) <= HANDLE_REACH;
            boolean nearT = Math.abs(my - y0) <= HANDLE_REACH, nearB = Math.abs(my - y1) <= HANDLE_REACH;
            if ((nearL || nearR) && (nearT || nearB)) {
                // a small element's corners are close together: take the nearer one on each axis
                boolean right = nearR && (!nearL || Math.abs(mx - x1) < Math.abs(mx - x0));
                boolean bottom = nearB && (!nearT || Math.abs(my - y1) < Math.abs(my - y0));
                return new Grip(e, right, bottom);
            }
        }
        return null;
    }

    /**
     * Resizes to follow a corner dragged to (mx, my), with the opposite corner kept where it is. The new scale is the
     * one whose box best matches the dragged rectangle (least squares over width and height), so dragging along
     * either edge works and neither axis jumps.
     */
    private void resizeTo(double mx, double my, boolean free) {
        HudElement e = resizing;
        double cw = Math.max(1, e.contentWidth()), ch = Math.max(1, e.contentHeight());
        double w = Math.max(1, gripRight ? mx - fixX : fixX - mx), h = Math.max(1, gripBottom ? my - fixY : fixY - my);
        double s = (w * cw + h * ch) / (cw * cw + ch * ch);
        if (!free) s = Math.round(s / SCALE_SNAP) * SCALE_SNAP;
        s = Math.min(s, Math.min(width / cw, height / ch)); // never bigger than the screen
        e.setScale(Math.max(HudElement.MIN_SCALE, Math.min(HudElement.MAX_SCALE, s)));
        int nx = gripRight ? fixX : fixX - e.width, ny = gripBottom ? fixY : fixY - e.height;
        nx = Math.max(0, Math.min(width - e.width, nx));
        ny = Math.max(0, Math.min(height - e.height, ny));
        e.moveTo(nx, ny, width, height);
    }

    /** Resizes by {@code steps} of 10%, keeping the element's place relative to its anchor. */
    private void stepScale(HudElement e, double steps) {
        double s = Math.round((e.scale.get() + steps * SCALE_STEP) / SCALE_SNAP) * SCALE_SNAP;
        e.setScale(Math.max(HudElement.MIN_SCALE, Math.min(HudElement.MAX_SCALE, s)));
    }

    private HudElement elementAt(double mx, double my) {
        List<HudElement> all = Erebus.hud().all();
        for (int i = all.size() - 1; i >= 0; i--) {
            HudElement e = all.get(i);
            if (e.isEnabled() && !e.isBroken() && mx >= e.x - 2 && mx < e.x + e.width + 2 && my >= e.y - 2
                    && my < e.y + e.height + 2) return e;
        }
        return null;
    }

    @Override
    protected boolean dragsAt(double x, double y, boolean sideways) {
        return super.dragsAt(x, y, sideways) || gripAt(x, y) != null || elementAt(x, y) != null;
    }

    @Override
    protected boolean onPress(MouseButtonEvent event, boolean doubleClick) {
        if (super.onPress(event, doubleClick)) return true;
        double mx = event.x();
        double my = event.y();
        int button = widgetButton(event.button());
        Grip grip = button == 0 ? gripAt(mx, my) : null;
        if (grip != null) {
            resizing = grip.e;
            selected = grip.e;
            gripRight = grip.right;
            gripBottom = grip.bottom;
            fixX = gripRight ? grip.e.x : grip.e.x + grip.e.width;
            fixY = gripBottom ? grip.e.y : grip.e.y + grip.e.height;
            return true;
        }
        HudElement e = elementAt(mx, my);
        if (e == null) {
            selected = null;
            return false;
        }
        if (button == 1) {
            Erebus.hud().setEnabled(e, false);
            if (selected == e) selected = null;
            Notifications.info(e.name, "Hidden. Turn it back on from the HUD page.");
            return true;
        }
        if (button == 0) {
            dragging = e;
            selected = e;
            grabX = (int) Math.round(mx) - e.x;
            grabY = (int) Math.round(my) - e.y;
            return true;
        }
        return false;
    }

    @Override
    protected boolean onDrag(MouseButtonEvent event, double dx, double dy) {
        // a failed element is not on screen, so it can't be dragged or resized while it's off
        if (dragging != null && dragging.isBroken()) dragging = null;
        if (resizing != null && resizing.isBroken()) resizing = null;
        boolean free = InputConstants.isKeyDown(InputConstants.KEY_LALT)
                || InputConstants.isKeyDown(InputConstants.KEY_RALT);
        if (resizing != null) {
            resizeTo(event.x(), event.y(), free);
            return true;
        }
        if (dragging == null) return super.onDrag(event, dx, dy);
        int nx = (int) Math.round(event.x()) - grabX;
        int ny = (int) Math.round(event.y()) - grabY;
        if (!free) {
            nx = Math.round(nx / (float) GRID) * GRID;
            ny = Math.round(ny / (float) GRID) * GRID;
            if (nx < GRID * 2) nx = EDGE_MARGIN;
            if (ny < GRID * 2) ny = EDGE_MARGIN;
            if (nx + dragging.width > width - GRID * 2) nx = width - dragging.width - EDGE_MARGIN;
            if (ny + dragging.height > height - GRID * 2) ny = height - dragging.height - EDGE_MARGIN;
            int cx = (width - dragging.width) / 2;
            if (Math.abs(nx - cx) <= GRID) nx = cx;
        }
        nx = Math.max(0, Math.min(width - dragging.width, nx));
        ny = Math.max(0, Math.min(height - dragging.height, ny));
        dragging.moveTo(nx, ny, width, height);
        return true;
    }

    @Override
    protected boolean onRelease(MouseButtonEvent event) {
        if (dragging != null || resizing != null) {
            dragging = null;
            resizing = null;
            return true;
        }
        return super.onRelease(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (dragging == null && resizing == null && scrollY != 0) {
            // the toolbar floats over the elements: scrolling on it shouldn't resize what's underneath
            if (!toolbarHidden && !toolbar.isEmpty()) {
                var bar = toolbar.get(0);
                if (x >= bar.x && x < bar.x + bar.width && y >= bar.y && y < bar.y + bar.height) return false;
            }
            Grip grip = gripAt(x, y);
            HudElement e = grip != null ? grip.e : elementAt(x, y);
            if (e != null) {
                stepScale(e, Math.signum(scrollY));
                selected = e;
                return true;
            }
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    protected boolean onKey(int key, int modifiers) {
        if (key == InputConstants.KEY_H) {
            toolbarHidden = !toolbarHidden;
            return true;
        }
        if (selected == null || selected.isBroken()) {
            selected = null; // a failed element has nothing on screen to nudge, scale or hide
            return false;
        }
        int step = (modifiers & InputConstants.MOD_SHIFT) != 0 ? GRID * 2 : 1;
        int dx = 0;
        int dy = 0;
        switch (key) {
            case InputConstants.KEY_LEFT -> dx = -step;
            case InputConstants.KEY_RIGHT -> dx = step;
            case InputConstants.KEY_UP -> dy = -step;
            case InputConstants.KEY_DOWN -> dy = step;
            case InputConstants.KEY_EQUALS, InputConstants.KEY_ADD -> {
                stepScale(selected, 1);
                return true;
            }
            case InputConstants.KEY_MINUS, org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_KP_MINUS -> {
                stepScale(selected, -1);
                return true;
            }
            case InputConstants.KEY_DELETE, InputConstants.KEY_BACKSPACE -> {
                Erebus.hud().setEnabled(selected, false);
                Notifications.info(selected.name, "Hidden");
                selected = null;
                return true;
            }
            default -> {
                return false;
            }
        }
        int nx = Math.max(0, Math.min(width - selected.width, selected.x + dx));
        int ny = Math.max(0, Math.min(height - selected.height, selected.y + dy));
        selected.moveTo(nx, ny, width, height);
        return true;
    }

    @Override
    public void onClose() {
        Erebus.config().save();
        minecraft.gui.setScreen(parent);
    }
}
