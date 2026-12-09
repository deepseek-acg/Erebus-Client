package dev.erebus.client.hud;

import dev.erebus.client.gui.Ui;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.Setting;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A HUD element. Its position is stored as an anchor (screen edge or center on each axis) plus an
 * offset from that anchor, so layouts keep their place when the window or GUI scale changes.
 *
 * <p>Every element can be resized: its {@link #scale} setting scales the whole drawing (text, items, shapes) around
 * its top-left corner, so an element only ever lays itself out at its natural size and needs nothing of its own to
 * be resizable. {@link #width} and {@link #height} are the size it takes on screen, scale included.
 */
public abstract class HudElement {
    public enum HAnchor { LEFT, CENTER, RIGHT }

    public enum VAnchor { TOP, CENTER, BOTTOM }

    public final String id;
    public final String name;
    public final String description;

    public static final double MIN_SCALE = 0.5;
    public static final double MAX_SCALE = 3.0;

    private final List<Setting<?>> settings = new ArrayList<>();
    /** How big the element is drawn, 1 = its natural size. Set in the HUD editor (drag a corner, or scroll) or here. */
    public final NumberSetting scale;
    private final boolean defaultEnabled;
    private final HAnchor defaultH;
    private final VAnchor defaultV;
    private final int defaultOffX;
    private final int defaultOffY;

    /**
     * Set when the element threw while being measured or drawn: a broken card costs a card. Its stack trace is logged
     * and the element is skipped from then on, so a mistake in one element can't take the whole client down
     * mid-session. It still counts as on in the HUD page, so toggling it there gives it another try.
     */
    private boolean broken;

    private boolean enabled;
    public HAnchor hAnchor;
    public VAnchor vAnchor;
    public int offX;
    public int offY;

    /** Last computed bounds on screen, in GUI coordinates, scale included. */
    public int x;
    public int y;
    public int width;
    public int height;
    /** The last measured size before scaling: what {@link #draw} lays out in. */
    private int contentW;
    private int contentH;
    /**
     * The screen position and scale of the coordinate frame {@link #draw} is drawing in: a point (px, py) it draws is
     * at ({@link #renderX()} + px * {@link #renderScale()}, {@link #renderY()} + py * {@link #renderScale()}) on screen.
     * For elements that clip in screen space, which the pose doesn't move.
     */
    private int renderX;
    private int renderY;
    private float renderScale = 1f;

    protected HudElement(String id, String name, String description, boolean enabled,
                         HAnchor h, VAnchor v, int offX, int offY) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.defaultEnabled = enabled;
        this.enabled = enabled;
        this.defaultH = h;
        this.defaultV = v;
        this.defaultOffX = offX;
        this.defaultOffY = offY;
        scale = add(new NumberSetting("Scale", "How big this element is drawn. In the HUD editor, drag one of its corners or "
                + "scroll over it.", 1.0, MIN_SCALE, MAX_SCALE, 0.05).unit("x"));
        resetPosition();
    }

    protected <S extends Setting<?>> S add(S setting) {
        settings.add(setting);
        return setting;
    }

    public List<Setting<?>> settings() {
        return Collections.unmodifiableList(settings);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (enabled) broken = false; // turning it on again gives a failed element another try
    }

    /** Whether this element failed this session and is being skipped. */
    public boolean isBroken() {
        return broken;
    }

    public boolean defaultEnabled() {
        return defaultEnabled;
    }

    /** Back to the default place (the size is left alone: see {@link HudManager#resetLayout()}). */
    public void resetPosition() {
        hAnchor = defaultH;
        vAnchor = defaultV;
        offX = defaultOffX;
        offY = defaultOffY;
    }

    /** Text and content should hug the right edge when anchored right. */
    public boolean alignRight() {
        return hAnchor == HAnchor.RIGHT;
    }

    /** Stacked content should grow upward when anchored to the bottom. */
    public boolean growUp() {
        return vAnchor == VAnchor.BOTTOM;
    }

    /**
     * Measures the element and returns {width, height}. {@code preview} is true in the HUD editor,
     * where elements show sample content when there is nothing real to display.
     */
    protected abstract int[] measure(Ui ui, boolean preview);

    /** Draws the element with its top-left corner at (x, y) using the last measured size. */
    protected abstract void draw(Ui ui, int x, int y, boolean preview);

    /** Natural (unscaled) width from the last layout. */
    public int contentWidth() {
        return contentW;
    }

    /** Natural (unscaled) height from the last layout. */
    public int contentHeight() {
        return contentH;
    }

    /** Screen x of the origin of the frame {@link #draw} is drawing in right now. */
    public int renderX() {
        return renderX;
    }

    /** Screen y of the origin of the frame {@link #draw} is drawing in right now. */
    public int renderY() {
        return renderY;
    }

    /** The scale of the frame {@link #draw} is drawing in right now (1 when not scaled). */
    public float renderScale() {
        return renderScale;
    }

    /** Sets the scale and updates the on-screen size to match, without measuring again (for the editor's live resize). */
    public void setScale(double s) {
        scale.set(s);
        width = scaled(contentW);
        height = scaled(contentH);
    }

    private int scaled(int v) {
        return v <= 0 ? 0 : Math.max(1, (int) Math.round(v * scale.get()));
    }

    /** Measures and positions the element for a screen of the given size. Never throws: see {@link #broken}. */
    public void layout(Ui ui, int screenW, int screenH, boolean preview) {
        if (broken) {
            width = 0;
            height = 0;
            return;
        }
        guarded(() -> measureAndPlace(ui, screenW, screenH, preview));
    }

    private void measureAndPlace(Ui ui, int screenW, int screenH, boolean preview) {
        int[] size = measure(ui, preview);
        contentW = size[0];
        contentH = size[1];
        width = scaled(contentW);
        height = scaled(contentH);
        int px = switch (hAnchor) {
            case LEFT -> offX;
            case CENTER -> (screenW - width) / 2 + offX;
            case RIGHT -> screenW - width - offX;
        };
        int py = switch (vAnchor) {
            case TOP -> offY;
            case CENTER -> (screenH - height) / 2 + offY;
            case BOTTOM -> screenH - height - offY;
        };
        x = Math.max(0, Math.min(screenW - width, px));
        y = Math.max(0, Math.min(screenH - height, py));
    }

    /** Draws the element where the last layout put it. Never throws: see {@link #broken}. */
    public void render(Ui ui, boolean preview) {
        if (broken || width <= 0 || height <= 0) return;
        float alpha = ui.alpha;
        try {
            guarded(() -> drawFrame(ui, preview));
        } finally {
            ui.alpha = alpha; // an element that threw halfway through must not tint the rest of the HUD
        }
    }

    /** Runs one of an element's own steps, taking the element out of the frame instead of letting it throw. */
    private void guarded(Runnable step) {
        try {
            step.run();
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable t) {
            turnOff(t);
        }
    }

    /**
     * Takes a failed element out of the frame for the rest of the session. Its stack trace is logged, and a toast says
     * in game which card went missing: a bug in one element costs that element, not the client. The HUD page's switch
     * for it is still on, so toggling it there re-arms it (see {@link #setEnabled}).
     */
    private void turnOff(Throwable t) {
        broken = true;
        width = 0;
        height = 0;
        LoggerFactory.getLogger("Erebus")
                .error("HUD element '{}' failed and is hidden; turn it off and on in the HUD page to try again", id, t);
        Notifications.info(name, "failed and is hidden · turn it off and on in the HUD page");
    }

    private void drawFrame(Ui ui, boolean preview) {
        float s = scale.floatValue();
        int wasX = renderX, wasY = renderY;
        float wasScale = renderScale;
        // unscaled, draw() lays out straight on the screen; scaled, its coordinates are those of the translated pose
        renderX = 0;
        renderY = 0;
        renderScale = 1f;
        try {
            if (Math.abs(s - 1f) < 1e-3) {
                draw(ui, x, y, preview);
                return;
            }
            renderX = x;
            renderY = y;
            renderScale = s;
            // draw at natural size around the origin, scaled into place: elements read width and height while drawing
            // (backgrounds, right-aligned text), so for the duration those are the natural size too
            int sw = width, sh = height;
            width = contentW;
            height = contentH;
            ui.g.pose().pushMatrix();
            try {
                ui.g.pose().translate(x, y);
                ui.g.pose().scale(s, s);
                draw(ui, 0, 0, preview);
            } finally {
                ui.g.pose().popMatrix();
                width = sw;
                height = sh;
            }
        } finally {
            renderX = wasX;
            renderY = wasY;
            renderScale = wasScale;
        }
    }

    /** Re-anchors the element to the nearest edge for an absolute position chosen in the editor. */
    public void moveTo(int px, int py, int screenW, int screenH) {
        int cx = px + width / 2;
        int cy = py + height / 2;
        hAnchor = cx < screenW / 3 ? HAnchor.LEFT : cx > screenW * 2 / 3 ? HAnchor.RIGHT : HAnchor.CENTER;
        vAnchor = cy < screenH / 3 ? VAnchor.TOP : cy > screenH * 2 / 3 ? VAnchor.BOTTOM : VAnchor.CENTER;
        offX = switch (hAnchor) {
            case LEFT -> px;
            case CENTER -> px - (screenW - width) / 2;
            case RIGHT -> screenW - width - px;
        };
        offY = switch (vAnchor) {
            case TOP -> py;
            case CENTER -> py - (screenH - height) / 2;
            case BOTTOM -> screenH - height - py;
        };
        x = px;
        y = py;
    }

    public String anchorLabel() {
        String v = switch (vAnchor) {
            case TOP -> "top";
            case CENTER -> "middle";
            case BOTTOM -> "bottom";
        };
        String h = switch (hAnchor) {
            case LEFT -> "left";
            case CENTER -> "center";
            case RIGHT -> "right";
        };
        return vAnchor == VAnchor.CENTER && hAnchor == HAnchor.CENTER ? "center" : v + " " + h;
    }
}
