package dev.erebus.client.gui.widget;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.gui.Touch;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;

/** One slider with two handles: the low and the high end of a range, each dragged on its own. */
public final class RangeSlider extends Widget {
    private final DoubleSupplier lowFraction;
    private final DoubleSupplier highFraction;
    private final DoubleConsumer setLow;
    private final DoubleConsumer setHigh;
    private boolean dragging;
    /** Which end the drag moves: true = the high one. */
    private boolean highEnd;
    /** Both ends were together under the click: the first drag direction picks the end to move. */
    private boolean choosing;
    private double pressX;
    private final Anim shownLow;
    private final Anim shownHigh;

    public RangeSlider(int x, int y, int w, DoubleSupplier lowFraction, DoubleSupplier highFraction,
                       DoubleConsumer setLow, DoubleConsumer setHigh) {
        bounds(x, y, w, 10);
        this.lowFraction = lowFraction;
        this.highFraction = highFraction;
        this.setLow = setLow;
        this.setHigh = setHigh;
        this.shownLow = new Anim((float) lowFraction.getAsDouble(), 30f);
        this.shownHigh = new Anim((float) highFraction.getAsDouble(), 30f);
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        boolean hot = dragging || contains(mx, my);
        if (hot) ui.cursor(CursorTypes.RESIZE_EW);
        shownLow.target((float) lowFraction.getAsDouble());
        shownHigh.target((float) highFraction.getAsDouble());
        float lo, hi;
        if (dragging) {
            lo = shownLow.target();
            hi = shownHigh.target();
            shownLow.snap(lo);
            shownHigh.snap(hi);
        } else {
            lo = shownLow.update(ui.dt);
            hi = shownHigh.update(ui.dt);
        }
        int ty = y + (height - 3) / 2;
        ui.round(x, ty, width, 3, 2, ui.theme.track());
        int x1 = x + Math.round(width * lo);
        int x2 = x + Math.round(width * hi);
        if (x2 - x1 > 2) ui.round(x1, ty, x2 - x1, 3, 2, ui.theme.accent());
        int knob = hot ? 10 : 8;
        knob(ui, x1, knob);
        knob(ui, x2, knob);
    }

    private void knob(Ui ui, int centre, int size) {
        int kx = Math.max(x - 1, Math.min(x + width - size + 1, centre - size / 2));
        ui.round(kx, y + height / 2 - size / 2, size, size, size / 2, Colors.lighten(ui.theme.accent(), 0.35f));
    }

    /** A finger gets more room above and below than the thin line. */
    private boolean over(double mx, double my) {
        int more = Touch.size(0, 7);
        return mx >= x - 3 && mx < x + width + 3 && my >= y - more && my < y + height + more;
    }

    @Override
    public boolean drags(double mx, double my, boolean sideways) {
        return sideways && over(mx, my);
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        if (button != 0 || !over(mx, my)) return false;
        double f = clamp((mx - x) / width);
        double lo = lowFraction.getAsDouble(), hi = highFraction.getAsDouble();
        double dl = Math.abs(f - lo), dh = Math.abs(f - hi);
        double together = 5.0 / Math.max(1, width); // ends closer than half a knob look like one
        boolean collapsed = Math.abs(lo - hi) < together;
        // with both ends together under the click, the drag direction picks the end, so a collapsed range opens
        // whichever way it is dragged; otherwise the nearer end moves
        choosing = collapsed && Math.abs(f - lo) < together;
        highEnd = collapsed ? f >= lo : dh < dl;
        dragging = true;
        pressX = mx;
        ui.capture(this);
        if (!choosing) update(f);
        return true;
    }

    @Override
    public void mouseDragged(Ui ui, double mx, double my, int button) {
        if (!dragging) return;
        if (choosing) {
            if (Math.abs(mx - pressX) < 0.5) return; // still waiting for a direction
            highEnd = mx > pressX;
            choosing = false;
        }
        double f = clamp((mx - x) / width);
        // dragged past the other end: carry on with that one, so a grabbed end never pins against the other
        if (!highEnd && f > highFraction.getAsDouble()) highEnd = true;
        else if (highEnd && f < lowFraction.getAsDouble()) highEnd = false;
        update(f);
    }

    @Override
    public void mouseReleased(Ui ui, double mx, double my, int button) {
        dragging = false;
        choosing = false;
    }

    private void update(double f) {
        if (highEnd) setHigh.accept(f);
        else setLow.accept(f);
    }

    private static double clamp(double f) {
        return Math.max(0, Math.min(1, f));
    }
}
