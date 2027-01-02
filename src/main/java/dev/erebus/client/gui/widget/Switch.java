package dev.erebus.client.gui.widget;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.gui.Touch;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Animated on/off toggle. */
public final class Switch extends Widget {
    public static final int W = 30;
    public static final int H = 16;

    private final BooleanSupplier getter;
    private final Consumer<Boolean> setter;
    private final Anim knob;

    public Switch(int x, int y, BooleanSupplier getter, Consumer<Boolean> setter) {
        this(x, y, W, H, getter, setter);
    }

    public Switch(int x, int y, int w, int h, BooleanSupplier getter, Consumer<Boolean> setter) {
        bounds(x, y, w, h);
        this.getter = getter;
        this.setter = setter;
        this.knob = new Anim(getter.getAsBoolean() ? 1f : 0f, 22f);
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        boolean on = getter.getAsBoolean();
        knob.target(on ? 1f : 0f);
        float k = knob.update(ui.dt);
        boolean hot = contains(mx, my);
        if (hot) ui.cursor(CursorTypes.POINTING_HAND);
        draw(ui, x, y, width, height, on, k, hot);
    }

    /**
     * Draws a switch, so widgets that are not switches themselves (a tall list row) can show one without nesting
     * another widget. {@code knob} is its animated 0..1 position; {@code on} only tints the hover state.
     */
    public static void draw(Ui ui, int x, int y, int w, int h, boolean on, float knob, boolean hot) {
        int track = Colors.lerp(Colors.mulAlpha(ui.theme.track(), 0.9f), ui.theme.accent(), knob);
        if (hot && !on) track = Colors.lerp(track, Colors.withAlpha(ui.theme.accent(), 0x66), 0.6f);
        // the legacy side's theme asks for square controls; every user theme keeps its pill, even at 0 corner radius
        boolean square = ui.theme.square;
        ui.round(x, y, w, h, square ? 0 : h / 2, track);
        ui.border(x, y, w, h, square ? 0 : h / 2, Colors.withAlpha(ui.theme.border(), square ? 0x90 : 0x00));
        int d = h - 4;
        int kx = x + 2 + Math.round((w - 4 - d) * knob);
        int offKnob = ui.theme.onLight() ? 0xFF7C7C86 : Colors.lighten(ui.theme.dim(), 0.15f);
        int knobColor = Colors.lerp(offKnob, ui.theme.onAccent(), knob);
        ui.round(kx, y + 2, d, d, square ? 0 : d / 2, knobColor);
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        int more = Touch.size(0, 7);
        if (button != 0 || mx < x - more || mx >= right() + more || my < y - more
                || my >= bottom() + more) return false;
        setter.accept(!getter.getAsBoolean());
        return true;
    }
}
