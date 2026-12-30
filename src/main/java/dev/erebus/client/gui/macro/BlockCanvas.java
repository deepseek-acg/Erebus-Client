package dev.erebus.client.gui.macro;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.macro.Macro;
import dev.erebus.client.macro.Step;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.util.Colors;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The ELI5 mode's middle: a macro as a stack of colorful blocks that snap together like a jigsaw. A green "when" block
 * on top says what starts it; under it each step is a block in its family's color, with its values in white bubbles; an
 * If or a Repeat is a C-shaped block that wraps the blocks it runs. A strip of families on the left picks which blocks
 * the palette shows. Drag a block from the palette into the stack to add it, drag a block in the stack to move it (with
 * whatever it wraps), drop it back on the palette to throw it away, and click one to edit it on the right.
 *
 * <p>Like the node graph, it's only a view of the macro's step tree, laid out afresh each frame: the macro it shows is the
 * one the normal editor shows and the one that runs.
 */
public final class BlockCanvas extends Widget {
    /** A one-line block's height, the C-block's left arm and foot, an empty mouth, and the jigsaw tab under a block. */
    private static final int BLOCK_H = 20, ARM = 12, FOOT = 11, MOUTH = 14, TAB_X = 10, TAB_W = 13, TAB_H = 3, PAD = 7;
    /** The "when" block's height, and the families strip on the far left. */
    private static final int HAT_H = 22, STRIP_W = 40;
    private static final int BUBBLE = 0xFFFFFFFF, BUBBLE_TEXT = 0xFF2C3350;
    /** Where each macro's canvas was panned to, so a rebuild (any edit) doesn't jump it back. */
    private static final Map<String, double[]> PAN = new HashMap<>();
    /** The family the palette shows, kept while the game runs. */
    private static Eli5.Family family = Eli5.Family.ACTIONS;

    private final Macro macro;
    private final Step selected;
    private final Consumer<Step> onSelect;
    /** Called after the tree changed (moved, added, deleted), with the step to pick; the editor rebuilds. */
    private final Consumer<Step> onChanged;
    private final Function<List<Step>, Integer> depthOf;

    private final List<Block> blocks = new ArrayList<>();
    private final List<Slot> slots = new ArrayList<>();
    private final List<int[]> tabs = new ArrayList<>(); // x, y, color: drawn after every block, over the one under it
    private double panX, panY;
    /** The "when" block's width as last drawn, for clicks on it. */
    private int hatW = 110;

    // dragging state
    private int mode; // 0 none, 1 pressing a block, 2 dragging a block, 3 panning, 4 dragging a new block from the palette
    private Step dragStep;
    private Step.Kind dragKind;
    private double pressX, pressY, lastX, lastY, curX, curY, grabX, grabY;

    /** A step's block: (x, y) its top left, w its top bar's width, h everything it covers (with its mouth). */
    private record Block(Step step, int x, int y, int w, int h, List<Step> owner) {
        boolean hit(double mx, double my) {
            if (mx >= x && mx < x + w && my >= y && my < y + BLOCK_H) return true; // the top bar
            if (!step.hasBody()) return false;
            return (mx >= x && mx < x + ARM && my >= y && my < y + h) // the arm
                    || (mx >= x && mx < x + w && my >= y + h - FOOT && my < y + h); // the foot
        }
    }

    /** A place a block can snap to: the list and the index it would go in at, its top left at (x, y). */
    private record Slot(List<Step> list, int index, int x, int y) {
    }

    public BlockCanvas(int x, int y, int w, int h, Macro macro, Step selected, Consumer<Step> onSelect, Consumer<Step> onChanged,
                       Function<List<Step>, Integer> depthOf) {
        bounds(x, y, w, h);
        this.macro = macro;
        this.selected = selected;
        this.onSelect = onSelect;
        this.onChanged = onChanged;
        this.depthOf = depthOf;
        double[] pan = PAN.get(macro.name);
        if (pan != null) {
            panX = pan[0];
            panY = pan[1];
        }
        clampPan();
    }

    /** Keeps at least half the "when" block on the canvas: the stack can be panned around, never lost off it. */
    private void clampPan() {
        int baseX = x + paletteW() + 18, baseY = y + 22;
        double minX = x + paletteW() + 4 - hatW / 2.0 - baseX;
        double maxX = x + width - 4 - hatW / 2.0 - baseX;
        double minY = y - HAT_H / 2.0 - baseY;
        double maxY = y + height - HAT_H / 2.0 - baseY;
        if (maxX < minX) maxX = minX;
        if (maxY < minY) maxY = minY;
        panX = Math.max(minX, Math.min(maxX, panX));
        panY = Math.max(minY, Math.min(maxY, panY));
    }

    // =====================================================================================================
    // Layout
    // =====================================================================================================

    private int canvasX() {
        return x + paletteW() + 18 + (int) panX;
    }

    private int canvasY() {
        return y + 22 + (int) panY;
    }

    private void layout(Ui ui) {
        sizePalette(ui);
        blocks.clear();
        slots.clear();
        layoutList(ui, macro.steps, canvasX(), canvasY() + HAT_H);
    }

    /**
     * Lays a list out from (lx, ly) and returns the y under it. While a block is dragged it's left out, so the stack
     * closes up behind it the way a real one would, and the slots count the list without it (where it lands once
     * it's taken out).
     */
    private int layoutList(Ui ui, List<Step> list, int lx, int ly) {
        slots.add(new Slot(list, 0, lx, ly));
        int k = 0;
        for (Step s : list) {
            if (mode == 2 && s == dragStep) continue;
            int at = blocks.size();
            blocks.add(null); // a C-block is drawn before the blocks in its mouth: hold its place
            int w = width(ui, s);
            int h = BLOCK_H;
            if (s.hasBody()) {
                int inside = ly + BLOCK_H;
                int under = layoutList(ui, s.steps, lx + ARM, inside);
                h = BLOCK_H + Math.max(MOUTH, under - inside) + FOOT;
            }
            blocks.set(at, new Block(s, lx, ly, w, h, list));
            ly += h;
            k++;
            slots.add(new Slot(list, k, lx, ly));
        }
        return ly;
    }

    /** A block's top bar: its words and bubbles with some room either side. */
    private static int width(Ui ui, Step s) {
        int w = textWidth(ui, Eli5.parts(s)) + PAD * 2;
        return Math.max(s.hasBody() ? 96 : 44, w);
    }

    private static int textWidth(Ui ui, List<Eli5.Part> parts) {
        int w = 0;
        for (Eli5.Part p : parts) w += (p.bubble() ? ui.width(p.text()) + 10 : ui.width(p.text())) + 4;
        return Math.max(0, w - 4);
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    @Override
    public void render(Ui ui, int mx, int my) {
        layout(ui);
        tabs.clear();
        int r = ui.theme.radius;
        ui.round(x, y, width, height, r, Eli5.CANVAS);
        ui.border(x, y, width, height, r, ui.theme.border());
        ui.g.enableScissor(x + 1, y + 1, x + width - 1, y + height - 1);
        // soft dots that pan with the canvas, so dragging it reads as moving it
        int dot = 0x1A2C3350;
        int ox = Math.floorMod((int) panX, 18), oy = Math.floorMod((int) panY, 18);
        for (int gx = x + paletteW() + ox; gx < x + width; gx += 18) {
            for (int gy = y + oy; gy < y + height; gy += 18) ui.rect(gx, gy, 2, 2, dot);
        }
        drawHat(ui);
        Block picked = null;
        for (Block b : blocks) {
            drawBlock(ui, b.step, b.x, b.y, b.w, b.h, 0xFF);
            if (b.step == selected) picked = b;
        }
        for (int[] t : tabs) tab(ui, t[0], t[1], t[2]);
        tabs.clear();
        if (picked != null) { // a thick dark outline round the block being edited on the right (an If's or Repeat's top)
            int ph = picked.step.hasBody() ? BLOCK_H : BLOCK_H - 1;
            ui.border(picked.x - 1, picked.y - 1, picked.w + 2, ph + 2, 5, 0xFF2C3350);
            ui.border(picked.x - 2, picked.y - 2, picked.w + 4, ph + 4, 6, 0xFF2C3350);
        }
        if (mode == 2 || mode == 4) {
            Slot s = target();
            if (s != null) { // a grey shadow where it would snap in
                int w = dragStep != null ? width(ui, dragStep) : 60;
                ui.round(s.x, s.y, w, BLOCK_H, 4, 0x402C3350);
            }
        }
        if (macro.steps.isEmpty() && mode == 0) {
            int tx = canvasX(), ty = canvasY() + HAT_H + 10;
            for (String line : ui.wrap("Drag a block from the left and snap it under the green block. "
                    + "Blocks run from top to bottom.", Math.max(60, x + width - tx - 10))) {
                ui.text(line, tx, ty, ui.theme.dim());
                ty += 11;
            }
        }
        ui.g.disableScissor();
        drawPalette(ui, mx, my);
        if (mode == 2 && dragStep != null) ghost(ui, dragStep);
        if (mode == 4 && dragKind != null) ghost(ui, sample(dragKind));
        tabs.clear();
        if (mode == 0) {
            for (Block b : blocks) {
                if (b.hit(mx, my) && contains(mx, my) && mx > x + paletteW()) ui.cursor(CursorTypes.POINTING_HAND);
            }
        }
    }

    /** The "when" block every script starts with: a dome on top, then what starts the macro. */
    private void drawHat(Ui ui) {
        int hx = canvasX(), hy = canvasY();
        List<Eli5.Part> parts = Eli5.when(macro);
        int w = hatW = Math.max(110, textWidth(ui, parts) + PAD * 2);
        int dark = darker(Eli5.WHEN);
        ui.round(hx, hy - 6, 64, 16, 8, dark);
        ui.round(hx, hy - 6, 64, 15, 8, Eli5.WHEN);
        ui.round(hx, hy, w, HAT_H, 4, dark);
        ui.round(hx, hy, w, HAT_H - 1, 4, Eli5.WHEN);
        ui.icon(Icon.FLAG, hx + 6, hy - 3, 7, 0xC0FFFFFF);
        words(ui, parts, hx + PAD, hy, HAT_H - 1, 0xFFFFFFFF);
        tab(ui, hx, hy + HAT_H - 1, Eli5.WHEN);
    }

    /** One block (and, for an If or Repeat, the C that wraps its mouth), queuing its jigsaw tabs. */
    private void drawBlock(Ui ui, Step s, int bx, int by, int w, int h, int alpha) {
        int color = Colors.withAlpha(Eli5.color(s.kind), alpha);
        int dark = Colors.withAlpha(darker(Eli5.color(s.kind)), alpha);
        int fg = Colors.withAlpha(textOn(Eli5.color(s.kind)), alpha);
        if (s.hasBody()) {
            ui.round(bx, by, ARM, h, 4, dark);
            ui.round(bx, by, ARM, h - 1, 4, color);
            ui.round(bx, by, w, BLOCK_H, 4, color);
            ui.round(bx, by + h - FOOT, w, FOOT, 4, dark);
            ui.round(bx, by + h - FOOT, w, FOOT - 1, 4, color);
            if (s.kind == Step.Kind.LOOP) { // a curly arrow on a Repeat's foot: it goes round again
                ui.icon(Icon.CHEVRON_UP, bx + w - 13, by + h - FOOT + 2, 6, Colors.withAlpha(fg, Math.min(alpha, 0xC0)));
            }
            tabs.add(new int[]{bx + ARM, by + BLOCK_H - 1, color}); // into the mouth
            if (s.steps.isEmpty()) {
                int mouth = h - BLOCK_H - FOOT;
                if (mouth > 6) ui.round(bx + ARM + 4, by + BLOCK_H + 2, Math.max(20, w - ARM - 8), mouth - 4, 3, 0x10000000);
            }
        } else {
            ui.round(bx, by, w, BLOCK_H, 4, dark);
            ui.round(bx, by, w, BLOCK_H - 1, 4, color);
        }
        words(ui, Eli5.parts(s), bx + PAD, by, BLOCK_H - 1, fg, alpha);
        // a Stop ends the macro: like a cap, nothing hangs under it
        if (s.kind != Step.Kind.STOP) tabs.add(new int[]{bx, by + h - 1, color});
    }

    /** The little tab under a block that sits in the one below, like a jigsaw piece. */
    private static void tab(Ui ui, int bx, int by, int color) {
        ui.round(bx + TAB_X, by, TAB_W, TAB_H + 1, 1, darker(color | 0xFF000000) & 0x00FFFFFF | (color & 0xFF000000));
        ui.rect(bx + TAB_X, by, TAB_W, TAB_H, color);
    }

    private static void words(Ui ui, List<Eli5.Part> parts, int tx, int ty, int h, int fg) {
        words(ui, parts, tx, ty, h, fg, 0xFF);
    }

    private static void words(Ui ui, List<Eli5.Part> parts, int tx, int ty, int h, int fg, int alpha) {
        int cy = Ui.centerY(ty, h);
        for (Eli5.Part p : parts) {
            if (p.bubble()) {
                int bw = ui.width(p.text()) + 10;
                ui.round(tx, ty + (h - 13) / 2, bw, 13, 6, Colors.withAlpha(BUBBLE, alpha));
                ui.text(p.text(), tx + 5, cy, Colors.withAlpha(BUBBLE_TEXT, alpha));
                tx += bw + 4;
            } else {
                tx += ui.width(p.text()) + 4;
                ui.text(p.text(), tx - ui.width(p.text()) - 4, cy, fg);
            }
        }
    }

    /** The block being dragged, under the cursor where it was picked up. */
    private void ghost(Ui ui, Step s) {
        int gx = (int) (curX - grabX), gy = (int) (curY - grabY);
        int w = width(ui, s);
        int h = s.hasBody() ? BLOCK_H + MOUTH + FOOT : BLOCK_H;
        ui.round(gx + 3, gy + 4, w, h, 4, 0x302C3350); // a shadow: it's lifted off the canvas
        drawBlock(ui, ghostBody(s), gx, gy, w, h, 0xF0);
        for (int[] t : tabs) tab(ui, t[0], t[1], t[2]);
        tabs.clear();
    }

    /** A dragged If or Repeat is drawn with an empty mouth, whatever it holds: the blocks inside travel along. */
    private static Step ghostBody(Step s) {
        if (!s.hasBody() || s.steps.isEmpty()) return s;
        Step shown = s.copy();
        shown.steps.clear();
        return shown;
    }

    // =====================================================================================================
    // Palette: the families strip and the blocks of the picked family
    // =====================================================================================================

    private static final Map<Step.Kind, Step> SAMPLES = new HashMap<>();

    /** What a new block of a kind looks like in the palette (and when it's dropped). */
    private static Step sample(Step.Kind k) {
        return SAMPLES.computeIfAbsent(k, kind -> {
            Step s = fresh(kind);
            // a palette block shows what goes in its bubbles; a dropped one starts blank, for the editor to fill in
            if (kind == Step.Kind.MODULE || kind == Step.Kind.SETTING) s.module = "module";
            if (kind == Step.Kind.SETTING) {
                s.module = "mod";
                s.setting = "what";
                s.expr = "1";
            }
            if (kind == Step.Kind.CALL) s.module = "macro";
            return s;
        });
    }

    /** A new step of a kind, with values that read well in its block. */
    private static Step fresh(Step.Kind k) {
        Step s = new Step();
        s.kind = k;
        if (k == Step.Kind.NOTIFY) s.text = "Hello";
        if (k == Step.Kind.LOOP) s.expr = "3";
        if (k == Step.Kind.WAIT) s.ticks = 4;
        return s;
    }

    private static List<Step.Kind> kinds(Eli5.Family f) {
        List<Step.Kind> l = new ArrayList<>();
        for (Step.Kind k : Step.KINDS) if (Eli5.family(k) == f) l.add(k);
        return l;
    }

    /** The palette's width (strip and blocks) and how much its blocks are shrunk to fit it, as of the last layout. */
    private int palW = STRIP_W + 90;
    private float palScale = 1f;

    private int paletteW() {
        return palW;
    }

    /**
     * Sizes the palette to the widest block of any family, up to 45% of the canvas, so the stack doesn't jump sideways
     * when another family is picked. A family whose blocks are too wide for that on a narrow window has them drawn
     * smaller (down to 45%) rather than cut off, and the palette is never wider than leaves a block on the canvas.
     */
    private void sizePalette(Ui ui) {
        int widest = 0, family = 0;
        for (Step.Kind k : Step.KINDS) {
            int w = width(ui, sample(k));
            widest = Math.max(widest, w);
            if (Eli5.family(k) == BlockCanvas.family) family = Math.max(family, w);
        }
        // leave at least a block's width on the canvas: a narrow window gets a smaller palette, not one that covers it
        int room = Math.max(44, Math.min(width - 150 - STRIP_W - 16, width * 45 / 100 - STRIP_W - 16));
        palScale = Math.max(0.45f, Math.min(1f, room / (float) family));
        int wanted = STRIP_W + 16 + Math.max(44, Math.max(Math.round(widest * palScale), Math.min(widest, room)));
        palW = Math.min(wanted, Math.max(STRIP_W + 30, width - 96)); // never wider than leaves a block on the canvas
    }

    /** The palette's blocks top to bottom, as (kind, y) pairs for drawing and hit tests. */
    private List<Object[]> paletteBlocks() {
        List<Object[]> out = new ArrayList<>();
        float py = y + 24;
        for (Step.Kind k : kinds(family)) {
            out.add(new Object[]{k, Math.round(py)});
            py += ((k == Step.Kind.IF || k == Step.Kind.LOOP ? BLOCK_H + 8 + FOOT : BLOCK_H) + 7) * palScale;
        }
        return out;
    }

    private void drawPalette(Ui ui, int mx, int my) {
        int pw = paletteW();
        int r = ui.theme.radius;
        // the strip of families, a colored dot and its name each
        ui.round(x, y, STRIP_W, height, r, 0xFFFFFFFF);
        ui.rect(x + STRIP_W - 1, y + 4, 1, height - 8, ui.theme.border());
        int fy = y + 6;
        for (Eli5.Family f : Eli5.Family.values()) {
            boolean on = f == family;
            boolean hot = mode == 0 && mx >= x && mx < x + STRIP_W && my >= fy && my < fy + 30;
            if (hot) ui.cursor(CursorTypes.POINTING_HAND);
            if (on) ui.round(x + 2, fy - 2, STRIP_W - 5, 32, 4, Colors.withAlpha(f.color, 0x26));
            int cx = x + STRIP_W / 2 - 7;
            ui.round(cx, fy + 1, 14, 14, 7, darker(f.color));
            ui.round(cx, fy, 14, 14, 7, hot && !on ? Colors.lighten(f.color, 0.15f) : f.color);
            String name = ui.ellipsize(f.label, STRIP_W - 4);
            ui.textCentered(name, x + STRIP_W / 2 - 1, fy + 18, on ? ui.theme.text() : ui.theme.dim());
            fy += 34;
        }
        // the picked family's blocks
        int px = x + STRIP_W;
        ui.rect(px, y + 1, pw - STRIP_W, height - 2, 0xFFF0F2F8);
        ui.rect(x + pw, y + 4, 1, height - 8, ui.theme.border());
        ui.textBold(family.label.toUpperCase(java.util.Locale.ROOT), px + 8, y + 8, family.color);
        ui.g.enableScissor(px, y + 1, x + pw, y + height - 1);
        for (Object[] e : paletteBlocks()) {
            Step.Kind k = (Step.Kind) e[0];
            int by = (int) e[1];
            Step s = sample(k);
            int w = width(ui, s);
            int h = s.hasBody() ? BLOCK_H + 8 + FOOT : BLOCK_H;
            boolean hot = mode == 0 && mx >= px + 8 && mx < px + 8 + w * palScale && my >= by && my < by + BLOCK_H * palScale;
            if (hot) {
                ui.cursor(CursorTypes.POINTING_HAND);
                ui.tooltip("eli5-palette", Eli5.hint(k) + " Drag it into your stack.");
            }
            ui.g.pose().pushMatrix();
            ui.g.pose().translate(px + 8, by);
            ui.g.pose().scale(palScale, palScale);
            drawBlock(ui, s, 0, 0, w, h, 0xFF);
            for (int[] t : tabs) tab(ui, t[0], t[1], t[2]);
            tabs.clear();
            ui.g.pose().popMatrix();
        }
        ui.g.disableScissor();
        // dragging a block over the palette: dropping it there throws it away
        if (mode == 2 && curX < x + pw && contains(curX, curY)) {
            ui.round(px + 2, y + 2, pw - STRIP_W - 3, height - 4, r, 0xD0FFFFFF);
            ui.icon(Icon.TRASH, px + (pw - STRIP_W) / 2f - 7, y + height / 2f - 16, 14, dev.erebus.client.theme.Theme.BAD);
            int ly = y + height / 2 + 4;
            for (String line : ui.wrap("Drop here to delete", pw - STRIP_W - 8)) {
                ui.textCentered(line, px + (pw - STRIP_W) / 2, ly, dev.erebus.client.theme.Theme.BAD);
                ly += 11;
            }
        }
    }

    private Eli5.Family familyAt(double mx, double my) {
        if (mx < x || mx >= x + STRIP_W) return null;
        int i = (int) Math.floor((my - (y + 6)) / 34); // the family items start at y + 6
        Eli5.Family[] all = Eli5.Family.values();
        return i >= 0 && i < all.length ? all[i] : null;
    }

    /** The palette block under the cursor, with where it was grabbed, or null. */
    private Step.Kind paletteAt(Ui ui, double mx, double my) {
        int px = x + STRIP_W + 8;
        for (Object[] e : paletteBlocks()) {
            Step.Kind k = (Step.Kind) e[0];
            int by = (int) e[1];
            int w = width(ui, sample(k));
            if (mx >= px && mx < px + w * palScale && my >= by && my < by + BLOCK_H * palScale) {
                grabX = (mx - px) / palScale; // the dragged block is full size: hold it at the same spot
                grabY = (my - by) / palScale;
                return k;
            }
        }
        return null;
    }

    // =====================================================================================================
    // Mouse
    // =====================================================================================================

    @Override
    public boolean drags(double mx, double my, boolean sideways) {
        return contains(mx, my);
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        if (!contains(mx, my)) return false;
        layout(ui);
        pressX = lastX = curX = mx;
        pressY = lastY = curY = my;
        ui.capture(this);
        if (button == 1) {
            mode = 3; // a right drag always moves the canvas
            return true;
        }
        Eli5.Family f = familyAt(mx, my);
        if (f != null) {
            family = f;
            mode = 0;
            return true;
        }
        if (mx < x + paletteW()) {
            Step.Kind k = paletteAt(ui, mx, my);
            if (k != null) {
                mode = 4;
                dragKind = k;
            } else {
                mode = 0;
            }
            return true;
        }
        for (int i = blocks.size() - 1; i >= 0; i--) { // the innermost first: a block in a mouth is over its C
            Block b = blocks.get(i);
            if (b.hit(mx, my)) {
                mode = 1;
                dragStep = b.step;
                grabX = mx - b.x;
                grabY = my - b.y;
                return true;
            }
        }
        int hx = canvasX(), hy = canvasY();
        if (mx >= hx && mx < hx + hatW && my >= hy - 6 && my < hy + HAT_H) {
            onSelect.accept(null); // the "when" block: what starts the macro, on the right
            mode = 0;
            return true;
        }
        mode = 3;
        return true;
    }

    @Override
    public void mouseDragged(Ui ui, double mx, double my, int button) {
        curX = mx;
        curY = my;
        if (mode == 1 && Math.hypot(mx - pressX, my - pressY) > 4) mode = 2; // a press that moves is a drag, not a click
        if (mode == 3) {
            panX += mx - lastX;
            panY += my - lastY;
            clampPan();
            PAN.put(macro.name, new double[]{panX, panY});
        }
        lastX = mx;
        lastY = my;
    }

    @Override
    public void mouseReleased(Ui ui, double mx, double my, int button) {
        curX = mx;
        curY = my;
        int was = mode;
        if (was == 2 || was == 4) layout(ui); // the slots as they are with the dragged block out of the stack
        Slot s = was == 2 || was == 4 ? target() : null;
        mode = 0;
        boolean overPalette = contains(mx, my) && mx < x + paletteW(); // outside the canvas is not a throw-away
        if (was == 1 && dragStep != null) {
            onSelect.accept(dragStep); // a click: edit it
        } else if (was == 2 && dragStep != null) {
            List<Step> from = ownerOf(macro.steps, dragStep);
            if (overPalette && from != null) {
                from.remove(dragStep);
                onChanged.accept(null);
            } else if (s != null && from != null && fits(dragStep, s.list) && !inside(s.list, dragStep)) {
                from.remove(dragStep); // the slot counted the list without it
                s.list.add(Math.max(0, Math.min(s.index, s.list.size())), dragStep);
                onChanged.accept(dragStep);
            }
        } else if (was == 4 && dragKind != null && s != null && !overPalette) {
            if (macro.count() >= Macro.STEPS_MAX) {
                dev.erebus.client.notify.Notifications.info("Macro Editor", "A macro can hold up to " + Macro.STEPS_MAX + " blocks.");
            } else if (!fits(dragKind, s.list)) {
                dev.erebus.client.notify.Notifications.info("Macro Editor", "If and Repeat blocks can nest up to "
                        + Macro.DEPTH_MAX + " deep.");
            } else {
                Step st = fresh(dragKind);
                s.list.add(Math.min(s.index, s.list.size()), st);
                onChanged.accept(st);
            }
        }
        dragStep = null;
        dragKind = null;
    }

    @Override
    public boolean mouseScrolled(Ui ui, double mx, double my, double amount) {
        if (!contains(mx, my) || mx < x + paletteW()) return false;
        panY += amount * 20;
        clampPan();
        PAN.put(macro.name, new double[]{panX, panY});
        return true;
    }

    /** The slot the dragged block would snap to: the nearest to its top left, within a short reach, or null. */
    private Slot target() {
        if (curX < x + paletteW()) return null;
        double gx = curX - grabX, gy = curY - grabY;
        Slot best = null;
        double bd = 30 * 30;
        for (Slot s : slots) {
            if (mode == 2 && dragStep != null && dragStep.hasBody() && inside(s.list, dragStep)) continue; // not into itself
            if (mode == 2 && dragStep != null && !fits(dragStep, s.list)) continue;
            if (mode == 4 && dragKind != null && !fits(dragKind, s.list)) continue;
            double dx = gx - s.x, dy = gy - s.y;
            double d = dx * dx + dy * dy;
            if (d < bd) {
                bd = d;
                best = s;
            }
        }
        return best;
    }

    private boolean fits(Step.Kind kind, List<Step> list) {
        return !(kind == Step.Kind.IF || kind == Step.Kind.LOOP) || depthOf.apply(list) < Macro.DEPTH_MAX;
    }

    private boolean fits(Step step, List<Step> list) {
        if (!step.hasBody()) return true;
        return depthOf.apply(list) + 1 + bodyDepth(step.steps) <= Macro.DEPTH_MAX;
    }

    private static int bodyDepth(List<Step> list) {
        int d = 0;
        for (Step s : list) if (s.hasBody()) d = Math.max(d, 1 + bodyDepth(s.steps));
        return d;
    }

    /** Whether {@code list} is {@code step}'s mouth or lies anywhere inside it. */
    private static boolean inside(List<Step> list, Step step) {
        if (!step.hasBody()) return false;
        if (step.steps == list) return true;
        for (Step s : step.steps) if (s.hasBody() && inside(list, s)) return true;
        return false;
    }

    private static List<Step> ownerOf(List<Step> list, Step want) {
        if (list.contains(want)) return list;
        for (Step s : list) {
            if (!s.hasBody()) continue;
            List<Step> deeper = ownerOf(s.steps, want);
            if (deeper != null) return deeper;
        }
        return null;
    }

    // =====================================================================================================
    // Colors
    // =====================================================================================================

    /** The block's shaded edge. */
    static int darker(int c) {
        return Colors.lerp(c, 0xFF000000, 0.22f);
    }

    /** White words on a block, or dark ones on a block too light for white to read. */
    static int textOn(int c) {
        return Colors.luminance(c) > 0.62f ? 0xFF2C3350 : 0xFFFFFFFF;
    }
}
