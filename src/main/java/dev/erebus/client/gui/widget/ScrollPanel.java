package dev.erebus.client.gui.widget;

import dev.erebus.client.gui.Ui;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;

/** A clipped, vertically scrolling container. Children are laid out in unscrolled coordinates. */
public class ScrollPanel extends Container {
    /** How far one step of the wheel scrolls. */
    public static final float STEP = 22f;

    private final Anim scroll = new Anim(0f, 20f);
    private float target;
    public int paddingBottom = 6;
    /**
     * How far past its right and bottom edge it may draw. The clipped area is rounded down to whole GUI pixels, so in a
     * menu that isn't drawn at full size, rows as wide as the panel would lose their last sliver.
     */
    public int bleed;
    /**
     * What this panel shows (a module's settings, a page...). When the screen is rebuilt, a new panel with the same
     * key takes over the old one's scroll position, so changing a setting doesn't jump back to the top.
     */
    public String key;
    private boolean draggingBar;
    private double dragStartY;
    private float dragStartScroll;

    public ScrollPanel(int x, int y, int w, int h) {
        bounds(x, y, w, h);
    }

    public int maxScroll() {
        return Math.max(0, contentBottom() + paddingBottom - (y + height));
    }

    private long revealStart = -1;
    private int ensureTop = Integer.MIN_VALUE;
    private int ensureHeight;

    /** Scrolls just enough to bring this content row into view, once (after the panel is laid out). */
    public ScrollPanel ensureVisible(int contentY, int contentHeight) {
        this.ensureTop = contentY;
        this.ensureHeight = Math.max(1, contentHeight);
        return this;
    }

    /** Cascade the content in from the top, row by row (a newly picked module's settings). */
    public ScrollPanel reveal() {
        revealStart = System.currentTimeMillis();
        return this;
    }

    public ScrollPanel key(String key) {
        this.key = key;
        return this;
    }

    public float scroll() {
        return scroll.get();
    }

    /** Where it's scrolling to (the same as {@link #scroll()} once it settles). */
    public float targetScroll() {
        return target;
    }

    public void setScroll(float value) {
        target = Math.max(0, Math.min(maxScroll(), value));
        scroll.snap(target);
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        target = Math.max(0, Math.min(maxScroll(), target));
        if (ensureTop != Integer.MIN_VALUE) {
            int above = ensureTop - y - 4;
            int below = ensureTop + ensureHeight - (y + height) + 4;
            if (above < target) target = above;
            else if (below > target) target = below;
            target = Math.max(0, Math.min(maxScroll(), target));
            ensureTop = Integer.MIN_VALUE;
        }
        scroll.target(target);
        float s = scroll.update(ui.dt);
        int off = Math.round(s);
        boolean inside = contains(mx, my);
        ui.g.enableScissor(x, y, x + width + bleed, y + height + bleed);
        ui.g.pose().pushMatrix();
        ui.g.pose().translate(0, -off);
        int top = y + off - 12;
        int bottom = y + height + off + 12;
        if (revealStart < 0 || !dev.erebus.client.util.Anim.Animations.enabled()) {
            int cmx = inside ? mx : -10000;
            int cmy = inside ? my + off : -10000;
            for (Widget w : children) {
                if (w.visible && w.bottom() >= top && w.y <= bottom) w.render(ui, cmx, cmy);
            }
        } else {
            renderRevealing(ui, inside ? mx : -10000, inside ? my + off : -10000, off, top, bottom);
        }
        ui.g.pose().popMatrix();
        ui.g.disableScissor();

        int max = maxScroll();
        if (max > 0) {
            int trackH = height - 4;
            int barH = Math.max(14, Math.round(trackH * (height / (float) (height + max))));
            int barY = y + 2 + Math.round((trackH - barH) * (s / max));
            boolean hot = draggingBar || (inside && mx >= x + width - 6);
            ui.round(x + width - 4, barY, 3, barH, 1, Colors.withAlpha(ui.theme.text(), hot ? 0x70 : 0x30));
        }
    }

    /** Each row fades in and drops into place a little after the one above it. */
    private void renderRevealing(Ui ui, int mx, int my, int off, int top, int bottom) {
        long t = System.currentTimeMillis() - revealStart;
        boolean done = true;
        float before = ui.alpha;
        for (Widget w : children) {
            if (!w.visible || w.bottom() < top || w.y > bottom) continue;
            long delay = Math.min(220, Math.max(0, (w.y - y - off)) * 2L / 3);
            float p = Math.max(0f, Math.min(1f, (t - delay) / 200f));
            if (p < 1f) done = false;
            if (p <= 0f) continue;
            float e = 1f - (1f - p) * (1f - p) * (1f - p); // ease out
            ui.alpha = before * e;
            ui.g.pose().pushMatrix();
            ui.g.pose().translate(0, (1f - e) * 6f);
            w.render(ui, mx, my);
            ui.g.pose().popMatrix();
        }
        ui.alpha = before;
        if (done) revealStart = -1;
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        if (!contains(mx, my)) return false;
        if (button == 0 && maxScroll() > 0 && mx >= x + width - 6) {
            draggingBar = true;
            dragStartY = my;
            dragStartScroll = target;
            ui.capture(this);
            return true;
        }
        double prev = ui.offsetY;
        ui.offsetY += scroll.get();
        try {
            return super.mouseClicked(ui, mx, my + Math.round(scroll.get()), button);
        } finally {
            ui.offsetY = prev;
        }
    }

    @Override
    public boolean drags(double mx, double my, boolean sideways) {
        if (!contains(mx, my)) return false;
        return maxScroll() > 0 && mx >= x + width - 6 || super.drags(mx, my + Math.round(scroll.get()), sideways);
    }

    @Override
    public void mouseDragged(Ui ui, double mx, double my, int button) {
        if (!draggingBar) return;
        int max = maxScroll();
        float ratio = (height + max) / (float) height;
        target = Math.max(0, Math.min(max, dragStartScroll + (float) ((my - dragStartY) * ratio)));
    }

    @Override
    public void mouseReleased(Ui ui, double mx, double my, int button) {
        draggingBar = false;
    }

    @Override
    public boolean mouseScrolled(Ui ui, double mx, double my, double amount) {
        if (!contains(mx, my)) return false;
        double prev = ui.offsetY;
        ui.offsetY += scroll.get();
        try {
            if (super.mouseScrolled(ui, mx, my + Math.round(scroll.get()), amount)) return true;
        } finally {
            ui.offsetY = prev;
        }
        if (maxScroll() <= 0) return false;
        target = Math.max(0, Math.min(maxScroll(), target - (float) amount * STEP));
        return true;
    }
}
