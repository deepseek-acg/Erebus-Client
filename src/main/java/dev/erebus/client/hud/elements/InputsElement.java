package dev.erebus.client.hud.elements;

import dev.erebus.client.gui.Ui;
import dev.erebus.client.hud.HudElement;
import dev.erebus.client.hud.HudStyle;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseClicks;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.util.Spring;
import net.minecraft.client.KeyMapping;

import java.util.HashMap;
import java.util.Map;

/**
 * What you're pressing: W, A, S and D as keycaps that light up while held, and the left and right mouse buttons with
 * how often you're clicking them. It reads the keyboard and mouse themselves, so a key a module presses never shows up
 * as one of your presses.
 */
public final class InputsElement extends HudElement {
    private static final int KEY = 20;
    private static final int KGAP = 3;
    private static final int MOUSE_W = 36;
    private static final int MOUSE_H = 24;
    private static final int MGAP = 3;
    private static final int BLOCK_GAP = 6;

    private final BoolSetting keys = add(new BoolSetting("Movement keys", "W, A, S and D.", true));
    private final BoolSetting mouse = add(new BoolSetting("Mouse buttons", "Left and right, and how often you click them.", true));
    private final BoolSetting clicks = add(new BoolSetting("CPS", "Clicks per second under each mouse button.", true));
    private final BoolSetting background = add(new BoolSetting("Background", true));

    private final Map<String, Spring> press = new HashMap<>();
    private boolean leftHeld;
    private boolean rightHeld;
    private int leftCps;
    private int rightCps;
    private boolean sample;

    public InputsElement() {
        super("inputs", "Inputs", "W, A, S and D lighting up as you hold them, and the mouse buttons with your clicks per "
                + "second.", false, HAnchor.LEFT, VAnchor.BOTTOM, 4, 100);
    }

    private int naturalW() {
        int keysW = keys.get() ? KEY * 3 + KGAP * 2 : 0;
        int mouseW = mouse.get() ? MOUSE_W * 2 + MGAP : 0;
        return Math.max(keysW, mouseW) + HudStyle.PAD * 2;
    }

    private int naturalH() {
        int h = 0;
        if (keys.get()) h += KEY * 2 + KGAP;
        if (keys.get() && mouse.get()) h += BLOCK_GAP;
        if (mouse.get()) h += MOUSE_H;
        return h + HudStyle.PAD * 2;
    }

    @Override
    protected int[] measure(Ui ui, boolean preview) {
        boolean live = ui.mc.player != null;
        if (!live && !preview) return new int[]{0, 0};
        if (!keys.get() && !mouse.get()) return new int[]{0, 0}; // nothing to show
        // keys can't be observed while a screen is open, so the editor shows one held, as the other elements show sample content
        sample = !live || (preview && ui.mc.screen != null);
        if (live && !sample) {
            boolean inGame = ui.mc.screen == null;
            leftHeld = inGame && held(ui.mc.options.keyAttack);
            rightHeld = inGame && held(ui.mc.options.keyUse);
            leftCps = MouseClicks.perSecond(0);
            rightCps = MouseClicks.perSecond(1);
        } else {
            // nothing to read (the editor opened from the title screen): show the card as it looks in use
            leftHeld = false;
            rightHeld = true;
            leftCps = 0;
            rightCps = 1;
        }
        if (!background.get()) return new int[]{naturalW() - HudStyle.PAD * 2, naturalH() - HudStyle.PAD * 2};
        return new int[]{naturalW(), naturalH()};
    }

    private static boolean held(KeyMapping mapping) {
        return InputSim.heldPhysically(mapping);
    }

    @Override
    protected void draw(Ui ui, int x, int y, boolean preview) {
        int pad = background.get() ? HudStyle.PAD : 0;
        if (background.get()) HudStyle.panel(ui, x, y, width, height);
        int bx = x + pad;
        int by = y + pad;
        boolean keyRow = keys.get();
        boolean live = ui.mc.screen == null;
        int inner = width - pad * 2;
        if (keyRow) {
            boolean w = sample || (live && held(ui.mc.options.keyUp));
            boolean a = !sample && live && held(ui.mc.options.keyLeft);
            boolean s = !sample && live && held(ui.mc.options.keyDown);
            boolean d = !sample && live && held(ui.mc.options.keyRight);
            int kx = bx + (inner - (KEY * 3 + KGAP * 2)) / 2;
            HudStyle.key(ui, kx + KEY + KGAP, by, KEY, KEY, "W", press(ui, "w", w));
            int row = by + KEY + KGAP;
            HudStyle.key(ui, kx, row, KEY, KEY, "A", press(ui, "a", a));
            HudStyle.key(ui, kx + KEY + KGAP, row, KEY, KEY, "S", press(ui, "s", s));
            HudStyle.key(ui, kx + (KEY + KGAP) * 2, row, KEY, KEY, "D", press(ui, "d", d));
        }
        if (mouse.get()) {
            int my = by + (keyRow ? KEY * 2 + KGAP + BLOCK_GAP : 0);
            int mx = bx + (inner - (MOUSE_W * 2 + MGAP)) / 2;
            HudStyle.key(ui, mx, my, MOUSE_W, MOUSE_H, "LMB", clicks.get() ? leftCps + " CPS" : null,
                    press(ui, "lmb", leftHeld));
            HudStyle.key(ui, mx + MOUSE_W + MGAP, my, MOUSE_W, MOUSE_H, "RMB", clicks.get() ? rightCps + " CPS" : null,
                    press(ui, "rmb", rightHeld));
        }
    }

    /** A key's press, eased over a few frames so the tile snaps on and fades off. */
    private float press(Ui ui, String key, boolean down) {
        Spring s = press.computeIfAbsent(key, k -> new Spring(0f, 430f, 34f));
        s.target(down ? 1f : 0f);
        return s.update(ui.dt);
    }
}
