package dev.erebus.client.gui.style;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.util.Anim;

import java.util.function.IntPredicate;

/** A place that can be pressed and is drawn by whoever made it. */
final class Spot extends Widget {
    interface Painter {
        /** {@code hover} goes from 0 to 1 while the mouse is on it. */
        void paint(Ui ui, Spot at, float hover);
    }

    private final Painter painter;
    private final Anim hover = new Anim(0f, 20f);
    private IntPredicate press = b -> false;
    private String tip;

    Spot(int x, int y, int w, int h, Painter painter) {
        bounds(x, y, w, h);
        this.painter = painter;
    }

    /** What a press of a mouse button does: 0 left, 1 right, 2 middle. Returns whether it did anything. */
    Spot press(IntPredicate press) {
        this.press = press;
        return this;
    }

    /** What a left click does. */
    Spot click(Runnable run) {
        return press(b -> {
            if (b != 0) return false;
            run.run();
            return true;
        });
    }

    Spot tip(String tip) {
        this.tip = tip;
        return this;
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        boolean hot = contains(mx, my);
        if (hot) {
            ui.cursor(CursorTypes.POINTING_HAND);
            if (tip != null) ui.tooltip(tip, tip);
        }
        hover.target(hot ? 1f : 0f);
        painter.paint(ui, this, hover.update(ui.dt));
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        return contains(mx, my) && press.test(button);
    }
}
