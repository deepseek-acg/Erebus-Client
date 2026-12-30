package dev.erebus.client.gui.macro;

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
 * A macro as a node graph: a start node for its trigger, then one node per step, wired top to bottom in the order they
 * run, with an If's or a Repeat's own steps branching off to the right (and a Repeat's wire looping back). Everything is
 * drag and drop: drag a node between two others, or into a body, to move it there; drag a kind from the palette on the
 * left to add one; drop a node on the bin to delete it. Dragging empty canvas pans it, the wheel scrolls it. Clicking a
 * node picks it for the properties column, the same as in the list view.
 *
 * <p>The graph is a view of the macro's step tree, laid out afresh each frame, so it can never disagree with the list
 * view or with how the macro runs.
 */
public final class MacroGraph extends Widget {
    private static final int NODE_W = 124, NODE_H = 24, ROW = 34, INDENT = 150, LABEL_W = 96, ICON_W = 16;
    /** Where each macro's canvas was panned to, so a rebuild (any edit) doesn't jump it back. */
    private static final Map<String, double[]> PAN = new HashMap<>();

    private final Macro macro;
    private final Step selected;
    private final Consumer<Step> onSelect;
    /** Called after the tree changed (moved, added, deleted), with the step to pick; the editor rebuilds. */
    private final Consumer<Step> onChanged;
    /** Whether a list may take a body step (an If or Repeat) without nesting too deep. */
    private final Function<List<Step>, Integer> depthOf;

    private final List<Node> nodes = new ArrayList<>();
    private final List<Slot> slots = new ArrayList<>();
    private double panX, panY;

    // dragging state
    private int mode; // 0 none, 1 pressing a node, 2 dragging a node, 3 panning, 4 dragging a palette kind
    private Step dragStep;
    private Step.Kind dragKind;
    private double pressX, pressY, lastX, lastY, curX, curY;

    private record Node(Step step, int x, int y, List<Step> owner) {
    }

    /** A place a step can be dropped: the list and the index it would go in at, drawn at (x, y). */
    private record Slot(List<Step> list, int index, int x, int y) {
    }

    public MacroGraph(int x, int y, int w, int h, Macro macro, Step selected, Consumer<Step> onSelect, Consumer<Step> onChanged,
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

    /** Keeps at least half the start node on the canvas: the view can be panned around, never lost off it. */
    private void clampPan() {
        int baseX = x + paletteW() + 16, baseY = y + 12;
        double minX = x + paletteW() + 4 - NODE_W / 2.0 - baseX;
        double maxX = x + width - 4 - NODE_W / 2.0 - baseX;
        double minY = y - NODE_H / 2.0 - baseY;
        double maxY = y + height - NODE_H / 2.0 - baseY;
        if (maxX < minX) maxX = minX;
        if (maxY < minY) maxY = minY;
        panX = Math.max(minX, Math.min(maxX, panX));
        panY = Math.max(minY, Math.min(maxY, panY));
    }

    // =====================================================================================================
    // Layout
    // =====================================================================================================

    private int canvasX() {
        return x + paletteW() + 16 + (int) panX;
    }

    private int canvasY() {
        return y + 12 + (int) panY;
    }

    private void layout() {
        nodes.clear();
        slots.clear();
        int cx = canvasX(), cy = canvasY() + ROW; // the start node sits on the first row
        layoutList(macro.steps, cx, cy);
    }

    /** Lays out a list from (x, y); returns the y below it. */
    private int layoutList(List<Step> list, int lx, int ly) {
        int yy = ly;
        slots.add(new Slot(list, 0, lx, yy - 5));
        if (list.isEmpty()) return yy + ROW; // an empty body: the slot is its drop target
        for (int i = 0; i < list.size(); i++) {
            Step s = list.get(i);
            nodes.add(new Node(s, lx, yy, list));
            int next = yy + ROW;
            if (s.hasBody()) next = Math.max(next, layoutList(s.steps, lx + INDENT, yy + ROW));
            yy = next;
            slots.add(new Slot(list, i + 1, lx, yy - 5));
        }
        return yy;
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    @Override
    public void render(Ui ui, int mx, int my) {
        layout();
        ui.round(x, y, width, height, ui.theme.radius, Colors.withAlpha(ui.theme.background(), 0xF0));
        ui.border(x, y, width, height, ui.theme.radius, ui.theme.border());
        // clip to the canvas only: a panned node must not draw under the palette on the left
        ui.g.enableScissor(x + paletteW() + 2, y + 1, x + width - 2, y + height - 2);
        // a dot grid that pans with the canvas, so moving it reads as moving
        int dot = Colors.withAlpha(ui.theme.dim(), 0x30);
        int ox = Math.floorMod((int) panX, 16), oy = Math.floorMod((int) panY, 16);
        for (int gx = x + paletteW() + ox; gx < x + width; gx += 16) {
            for (int gy = y + oy; gy < y + height; gy += 16) ui.rect(gx, gy, 1, 1, dot);
        }
        drawWires(ui);
        drawStart(ui);
        for (Node n : nodes) drawNode(ui, n, n.step == selected, mode == 2 && n.step == dragStep);
        if (mode == 2 || mode == 4) {
            Slot s = nearestSlot(curX, curY);
            if (s != null) {
                ui.rect(s.x - 4, s.y - 1, NODE_W + 8, 2, ui.theme.accent());
                ui.round(s.x - 6, s.y - 3, 6, 6, 3, ui.theme.accent());
            }
        }
        if (macro.steps.isEmpty() && mode == 0) {
            ui.text(ui.ellipsize("Drag a step from the left onto the canvas to start.", width - paletteW() - 30),
                    canvasX(), canvasY() + ROW + 6, ui.theme.dim());
        }
        ui.g.disableScissor();
        drawPalette(ui, mx, my);
        drawBin(ui, mx, my);
        if (mode == 2 && dragStep != null) ghost(ui, dragStep.kind, (int) curX, (int) curY);
        if (mode == 4 && dragKind != null) ghost(ui, dragKind, (int) curX, (int) curY);
    }

    private void drawStart(Ui ui) {
        int sx = canvasX(), sy = canvasY();
        int accent = ui.theme.accent();
        ui.round(sx, sy, NODE_W, NODE_H - 4, 10, Colors.withAlpha(accent, 0x50));
        ui.border(sx, sy, NODE_W, NODE_H - 4, 10, accent);
        String when = macro.trigger == Macro.Trigger.KEY
                ? (macro.key >= 0 ? "Key " + dev.erebus.client.setting.KeybindSetting.keyName(macro.key) : "Key (none)")
                : macro.trigger.label;
        // the font has no ▶ glyph: the start node uses the client's own chevron icon
        ui.icon(dev.erebus.client.render.font.Icon.CHEVRON_RIGHT, sx + 7, sy + 6, 8, accent);
        ui.text(ui.ellipsize(when, NODE_W - 26), sx + 19, sy + 6, ui.theme.text());
        ui.rect(sx + NODE_W / 2, sy + NODE_H - 4, 1, ROW - NODE_H + 4, ui.theme.dim());
    }

    private void drawWires(Ui ui) {
        int wire = Colors.withAlpha(ui.theme.dim(), 0xC0);
        for (int i = 0; i < nodes.size(); i++) {
            Node n = nodes.get(i);
            int midX = n.x + NODE_W / 2;
            // down to the next step in the same list (past this one's body)
            int idx = n.owner.indexOf(n.step);
            if (idx >= 0 && idx + 1 < n.owner.size()) {
                Node next = find(n.owner.get(idx + 1));
                if (next != null) ui.rect(midX, n.y + NODE_H, 1, next.y - n.y - NODE_H, wire);
            }
            if (n.step.hasBody()) {
                int bx = n.x + INDENT;
                int by = n.y + ROW;
                // out of the right side, along, and down into the body's first step (or its empty slot)
                ui.rect(n.x + NODE_W, n.y + NODE_H / 2, bx + NODE_W / 2 - n.x - NODE_W, 1, wire);
                ui.rect(bx + NODE_W / 2, n.y + NODE_H / 2, 1, by - n.y - NODE_H / 2, wire);
                if (n.step.steps.isEmpty()) {
                    ui.border(bx, by, NODE_W, NODE_H, 4, Colors.withAlpha(ui.theme.dim(), 0x80));
                    ui.text(ui.ellipsize("Drop steps here", NODE_W - 10), bx + 6, by + 8, ui.theme.dim());
                } else if (n.step.kind == Step.Kind.LOOP) {
                    // a Repeat loops: from its last step back up the left edge to the Repeat
                    Node last = find(n.step.steps.get(n.step.steps.size() - 1));
                    if (last != null) {
                        int lx = bx - 8;
                        ui.rect(lx, n.y + NODE_H / 2 + 4, 1, last.y + NODE_H / 2 - n.y - NODE_H / 2 - 4, ui.theme.accent());
                        ui.rect(lx, last.y + NODE_H / 2, 8, 1, ui.theme.accent());
                        ui.rect(n.x + NODE_W, n.y + NODE_H / 2 + 4, lx - n.x - NODE_W + 1, 1, ui.theme.accent());
                    }
                }
            }
        }
        // the start node into the first step
    }

    private Node find(Step s) {
        for (Node n : nodes) if (n.step == s) return n;
        return null;
    }

    private void drawNode(Ui ui, Node n, boolean picked, boolean dragged) {
        int alpha = dragged ? 0x50 : 0xFF;
        int bg = Colors.withAlpha(Colors.lerp(ui.theme.background(), ui.theme.text(), 0.08f), alpha);
        int edge = picked ? ui.theme.accent() : Colors.withAlpha(ui.theme.border(), alpha);
        ui.round(n.x, n.y, NODE_W, NODE_H, 5, bg);
        ui.border(n.x, n.y, NODE_W, NODE_H, 5, edge);
        int kindColor = color(ui, n.step.kind);
        ui.rect(n.x + 1, n.y + 4, 2, NODE_H - 8, Colors.withAlpha(kindColor, alpha));
        ui.icon(icon(n.step.kind), n.x + 7, n.y + 8, 8, Colors.withAlpha(kindColor, alpha));
        String label = n.step.kind.label;
        String sum = n.step.summary();
        int textX = n.x + 19;
        int room = NODE_W - 24;
        if (sum != null) {
            int sw = Math.min(room / 2, ui.width(sum));
            ui.textRight(ui.ellipsize(sum, sw), n.x + NODE_W - 5, n.y + 8, Colors.withAlpha(ui.theme.dim(), alpha));
            room -= sw + 4;
        }
        ui.text(ui.ellipsize(label, room), textX, n.y + 8, Colors.withAlpha(ui.theme.text(), alpha));
    }

    private void ghost(Ui ui, Step.Kind kind, int gx, int gy) {
        int px = gx - NODE_W / 2, py = gy - NODE_H / 2;
        ui.round(px, py, NODE_W, NODE_H, 5, Colors.withAlpha(ui.theme.background(), 0xE0));
        ui.border(px, py, NODE_W, NODE_H, 5, ui.theme.accent());
        ui.icon(icon(kind), px + 7, py + 8, 8, color(ui, kind));
        ui.text(ui.ellipsize(kind.label, NODE_W - 24), px + 19, py + 8, ui.theme.text());
    }

    /** Palette entries per column: as many as fit under the heading. */
    private int paletteRows() {
        return Math.max(1, (height - 25) / 15);
    }

    private int paletteCols() {
        return (Step.KINDS.length + paletteRows() - 1) / paletteRows();
    }

    /** Whether the palette has room for labels; on a small window it shows only icons (the label shows on hover). */
    private boolean paletteLabels() {
        return paletteCols() * LABEL_W <= Math.max(LABEL_W, width * 2 / 5);
    }

    private int cellW() {
        return paletteLabels() ? LABEL_W : ICON_W;
    }

    /** The palette's width: every kind always has a place, in as many columns as the height asks for. */
    private int paletteW() {
        return Math.max(paletteLabels() ? LABEL_W : 34, paletteCols() * cellW());
    }

    private void drawPalette(Ui ui, int mx, int my) {
        int px = x + 6, top = y + 21;
        boolean labels = paletteLabels();
        ui.rect(x + paletteW() + 8, y + 6, 1, height - 12, ui.theme.divider());
        ui.text(labels ? "DRAG TO ADD" : "ADD", px, y + 8, ui.theme.dim());
        Step.Kind hovered = null;
        int hx = 0, hy = 0;
        for (int i = 0; i < Step.KINDS.length; i++) {
            Step.Kind k = Step.KINDS[i];
            int cx = px + (i / paletteRows()) * cellW(), cy = top + (i % paletteRows()) * 15;
            boolean hot = mx >= cx - 2 && mx < cx - 2 + cellW() && my >= cy - 1 && my < cy + 14;
            if (hot) {
                ui.round(cx - 2, cy - 1, cellW() - (labels ? 0 : 2), 14, 3, Colors.withAlpha(ui.theme.accent(), 0x30));
                hovered = k;
                hx = cx;
                hy = cy;
            }
            ui.icon(icon(k), cx, cy + 2, 8, color(ui, k));
            if (labels) ui.text(ui.ellipsize(k.label, LABEL_W - 14), cx + 12, cy + 2, ui.theme.text());
        }
        if (hovered != null && !labels && mode == 0) { // icons only: the name shows beside the one under the cursor
            int tw = ui.width(hovered.label) + 10;
            int tx = Math.min(hx + 14, x + width - tw - 4);
            ui.round(tx, hy - 1, tw, 14, 3, Colors.withAlpha(ui.theme.background(), 0xF0));
            ui.border(tx, hy - 1, tw, 14, 3, ui.theme.divider());
            ui.text(hovered.label, tx + 5, hy + 2, ui.theme.text());
        }
    }

    private Step.Kind paletteAt(double mx, double my) {
        int px = x + 6, top = y + 21;
        if (mx < px - 2 || my < top - 1) return null;
        int col = (int) ((mx - px + 2) / cellW()), row = (int) ((my - top + 1) / 15);
        if (col >= paletteCols() || row >= paletteRows()) return null;
        int i = col * paletteRows() + row;
        return i < Step.KINDS.length ? Step.KINDS[i] : null;
    }

    private int binX() {
        return x + width - 34;
    }

    private int binY() {
        return y + height - 34;
    }

    private boolean overBin(double mx, double my) {
        return mx >= binX() && mx < binX() + 28 && my >= binY() && my < binY() + 28;
    }

    private void drawBin(Ui ui, int mx, int my) {
        if (mode != 2) return; // only while a node is being dragged
        boolean hot = overBin(curX, curY);
        ui.round(binX(), binY(), 28, 28, 6, Colors.withAlpha(hot ? dev.erebus.client.theme.Theme.BAD : ui.theme.background(), hot ? 0xC0 : 0xE0));
        ui.border(binX(), binY(), 28, 28, 6, dev.erebus.client.theme.Theme.BAD);
        ui.icon(Icon.TRASH, binX() + 9, binY() + 9, 10, hot ? 0xFFFFFFFF : dev.erebus.client.theme.Theme.BAD);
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
        layout();
        pressX = lastX = curX = mx;
        pressY = lastY = curY = my;
        ui.capture(this);
        if (button == 1) {
            mode = 3; // right drag always pans
            return true;
        }
        Step.Kind k = paletteAt(mx, my);
        if (k != null) {
            mode = 4;
            dragKind = k;
            return true;
        }
        for (int i = nodes.size() - 1; i >= 0; i--) {
            Node n = nodes.get(i);
            if (mx >= n.x && mx < n.x + NODE_W && my >= n.y && my < n.y + NODE_H) {
                mode = 1;
                dragStep = n.step;
                return true;
            }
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
        int was = mode;
        mode = 0;
        curX = mx;
        curY = my;
        layout();
        if (was == 1 && dragStep != null) {
            onSelect.accept(dragStep); // a click: pick it
        } else if (was == 2 && dragStep != null) {
            if (overBin(mx, my)) {
                List<Step> owner = ownerOf(macro.steps, dragStep);
                if (owner != null) owner.remove(dragStep);
                onChanged.accept(null);
            } else {
                Slot s = nearestSlot(mx, my);
                if (s != null && move(dragStep, s)) onChanged.accept(dragStep);
            }
        } else if (was == 4 && dragKind != null) {
            Slot s = nearestSlot(mx, my);
            if (s != null && macro.count() < Macro.STEPS_MAX && fits(dragKind, s.list)) {
                Step st = new Step();
                st.kind = dragKind;
                s.list.add(Math.min(s.index, s.list.size()), st);
                onChanged.accept(st);
            }
        }
        dragStep = null;
        dragKind = null;
    }

    @Override
    public boolean mouseScrolled(Ui ui, double mx, double my, double amount) {
        if (!contains(mx, my)) return false;
        panY += amount * 20;
        clampPan();
        PAN.put(macro.name, new double[]{panX, panY});
        return true;
    }

    /** The drop slot nearest the cursor, within reach, or null. */
    private Slot nearestSlot(double mx, double my) {
        if (mx < x + paletteW() + 8) return null;
        Slot best = null;
        double bd = 28 * 28;
        for (Slot s : slots) {
            if (mode == 2 && dragStep != null && dragStep.hasBody() && inside(s.list, dragStep)) continue; // not into itself
            double dx = Math.max(0, Math.max(s.x - mx, mx - (s.x + NODE_W)));
            double dy = s.y - my;
            double d = dx * dx + dy * dy;
            if (d < bd) {
                bd = d;
                best = s;
            }
        }
        return best;
    }

    /** Moves a step to a slot (any list, any depth it may nest at); false when it can't go there. */
    private boolean move(Step step, Slot to) {
        if (step.hasBody() && inside(to.list, step)) return false;
        if (!fits(step, to.list)) return false;
        List<Step> from = ownerOf(macro.steps, step);
        if (from == null) return false;
        int at = to.index;
        int old = from.indexOf(step);
        if (from == to.list && old >= 0 && old < at) at--; // the list shifts once the step leaves it
        if (from == to.list && old == at) return false;
        from.remove(step);
        to.list.add(Math.max(0, Math.min(at, to.list.size())), step);
        return true;
    }

    /** Whether a step of this kind (with its body, if moving one) may sit in {@code list} without nesting too deep. */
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

    /** Whether {@code list} is {@code step}'s body or lies anywhere inside it. */
    private static boolean inside(List<Step> list, Step step) {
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
    // Look
    // =====================================================================================================

    private static int color(Ui ui, Step.Kind k) {
        return switch (k) {
            case ATTACK, USE, SLOT -> dev.erebus.client.theme.Theme.BAD;
            case JUMP, SNEAK, RELEASE -> dev.erebus.client.theme.Theme.WARN;
            case WAIT, WAIT_UNTIL -> ui.theme.dim();
            case IF, LOOP, STOP -> ui.theme.accent();
            case SET, NOTIFY -> dev.erebus.client.theme.Theme.GOOD;
            case MODULE, SETTING, CALL -> Colors.lerp(ui.theme.accent(), dev.erebus.client.theme.Theme.GOOD, 0.5f);
        };
    }

    static Icon icon(Step.Kind kind) {
        return switch (kind) {
            case ATTACK -> Icon.CROSSHAIR;
            case USE -> Icon.EYE;
            case JUMP -> Icon.MOVEMENT;
            case SNEAK -> Icon.PLAYER;
            case RELEASE -> Icon.CLOSE;
            case SLOT -> Icon.GRID;
            case WAIT -> Icon.DOTS;
            case IF -> Icon.SLIDERS;
            case LOOP -> Icon.CHEVRON_UP;
            case WAIT_UNTIL -> Icon.FLAG;
            case SET -> Icon.PIN;
            case MODULE -> Icon.CHECK;
            case SETTING -> Icon.SLIDERS;
            case CALL -> Icon.CHEVRON_RIGHT;
            case NOTIFY -> Icon.INFO;
            case STOP -> Icon.CLOSE;
        };
    }
}
