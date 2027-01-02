package dev.erebus.client.gui.widget;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.gui.Touch;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.input.KeyUses;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.theme.ThemeColor;
import dev.erebus.client.util.Colors;

import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntPredicate;

/**
 * Every key to pick from with a tap, for a keyboard that isn't there: a phone launcher often hides its buttons while a
 * menu is open, so there is nothing to answer "Press a key..." with. A key something already uses has a dot and says
 * what for.
 */
final class KeyPicker extends Container {
    private static final int PAD = 6, GAP = 2, SHORT = 6, WIDE = 3;
    /** Keys with a name of one to three letters: six in a row. */
    private static final int[] SHORT_KEYS = {
            InputConstants.KEY_A, InputConstants.KEY_B, InputConstants.KEY_C, InputConstants.KEY_D,
            InputConstants.KEY_E, InputConstants.KEY_F, InputConstants.KEY_G, InputConstants.KEY_H,
            InputConstants.KEY_I, InputConstants.KEY_J, InputConstants.KEY_K, InputConstants.KEY_L,
            InputConstants.KEY_M, InputConstants.KEY_N, InputConstants.KEY_O, InputConstants.KEY_P,
            InputConstants.KEY_Q, InputConstants.KEY_R, InputConstants.KEY_S, InputConstants.KEY_T,
            InputConstants.KEY_U, InputConstants.KEY_V, InputConstants.KEY_W, InputConstants.KEY_X,
            InputConstants.KEY_Y, InputConstants.KEY_Z, InputConstants.KEY_0, InputConstants.KEY_1,
            InputConstants.KEY_2, InputConstants.KEY_3, InputConstants.KEY_4, InputConstants.KEY_5,
            InputConstants.KEY_6, InputConstants.KEY_7, InputConstants.KEY_8, InputConstants.KEY_9,
            InputConstants.KEY_F1, InputConstants.KEY_F2, InputConstants.KEY_F3, InputConstants.KEY_F4,
            InputConstants.KEY_F5, InputConstants.KEY_F6, InputConstants.KEY_F7, InputConstants.KEY_F8,
            InputConstants.KEY_F9, InputConstants.KEY_F10, InputConstants.KEY_F11, InputConstants.KEY_F12,
            InputConstants.KEY_MINUS, InputConstants.KEY_EQUALS, InputConstants.KEY_LBRACKET,
            InputConstants.KEY_RBRACKET, InputConstants.KEY_BACKSLASH, InputConstants.KEY_SEMICOLON,
            InputConstants.KEY_APOSTROPHE, InputConstants.KEY_COMMA, InputConstants.KEY_PERIOD,
            InputConstants.KEY_SLASH, InputConstants.KEY_GRAVE};
    /** Keys with a longer name: three in a row. */
    private static final int[] WIDE_KEYS = {
            InputConstants.KEY_LSHIFT, InputConstants.KEY_RSHIFT, InputConstants.KEY_LCONTROL,
            InputConstants.KEY_RCONTROL, InputConstants.KEY_LALT, InputConstants.KEY_RALT,
            InputConstants.KEY_SPACE, InputConstants.KEY_TAB, InputConstants.KEY_CAPSLOCK,
            InputConstants.KEY_UP, InputConstants.KEY_DOWN, InputConstants.KEY_LEFT,
            InputConstants.KEY_RIGHT, InputConstants.KEY_RETURN, InputConstants.KEY_INSERT,
            InputConstants.KEY_HOME, InputConstants.KEY_END, InputConstants.KEY_PAGEUP,
            InputConstants.KEY_PAGEDOWN, InputConstants.KEY_PAUSE, InputConstants.KEY_SCROLLLOCK,
            InputConstants.KEY_NUMPAD0, InputConstants.KEY_NUMPAD1, InputConstants.KEY_NUMPAD2,
            InputConstants.KEY_NUMPAD3, InputConstants.KEY_NUMPAD4, InputConstants.KEY_NUMPAD5,
            InputConstants.KEY_NUMPAD6, InputConstants.KEY_NUMPAD7, InputConstants.KEY_NUMPAD8,
            InputConstants.KEY_NUMPAD9};

    private final List<KeyUses.Use> uses = KeyUses.all();

    /**
     * Opens the list next to a button.
     *
     * @param owner what the key is for, so its own key doesn't count as taken
     * @param can   whether a key can be picked at all
     * @param press starts listening for a key press instead
     */
    static void open(Ui ui, Widget from, Object owner, int now, IntPredicate can, IntConsumer pick, Runnable press) {
        ui.openPopover(new KeyPicker(ui, from, owner, now, can, pick, press));
    }

    private KeyPicker(Ui ui, Widget from, Object owner, int now, IntPredicate can, IntConsumer pick, Runnable press) {
        int cell = Touch.size(30, 32), high = Touch.size(16, 21);
        int inner = SHORT * cell + (SHORT - 1) * GAP;
        int w = inner + PAD * 2 + 6;
        int h = Math.min(high * 9 + PAD * 2, ui.areaH - 8);
        int top = (int) Math.round(from.bottom() + 4 - ui.offsetY);
        if (top + h > ui.areaH - 4) top = (int) Math.round(from.y - 4 - h - ui.offsetY);
        if (top < 4) top = Math.max(4, (ui.areaH - h) / 2); // no room over or under the button: over it
        int left = Math.max(4, Math.min(ui.areaW - w - 4, from.right() - w));
        bounds(left, top, w, h);

        int half = (inner - GAP) / 2;
        add(new Button(x + PAD, y + PAD, half, high, "Press a key", Button.Style.SECONDARY, () -> {
            ui.closePopover();
            press.run();
        }));
        add(new Button(x + PAD + half + GAP, y + PAD, inner - half - GAP, high, "None", Button.Style.GHOST, () -> {
            ui.closePopover();
            pick.accept(KeybindSetting.NONE);
        }));
        int listTop = y + PAD + high + 4;
        ScrollPanel list = add(new ScrollPanel(x + PAD, listTop, inner + 6, y + height - PAD - listTop));
        int next = keys(list, SHORT_KEYS, SHORT, listTop, inner, high, owner, now, can, pick);
        keys(list, WIDE_KEYS, WIDE, next, inner, high, owner, now, can, pick);
    }

    private int keys(ScrollPanel list, int[] keys, int columns, int top, int inner, int high, Object owner, int now,
                     IntPredicate can, IntConsumer pick) {
        int cell = (inner - (columns - 1) * GAP) / columns, n = 0;
        for (int key : keys) {
            if (!can.test(key)) continue;
            list.add(new Key(list.x + n % columns * (cell + GAP), top + n / columns * (high + GAP), cell, high, key,
                    key == now, KeyUses.others(uses, key, owner), pick));
            n++;
        }
        return top + (n + columns - 1) / columns * (high + GAP);
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        int r = ui.theme.radius;
        Render2D.shadow(ui.g, x, y, width, height, r, 8, 0x90000000);
        ui.round(x, y, width, height, r, Colors.withAlpha(ui.theme.get(ThemeColor.BACKGROUND), 0xF7));
        ui.border(x, y, width, height, r, ui.theme.border());
        super.render(ui, mx, my);
    }

    /** One key of the list. */
    private static final class Key extends Widget {
        private final int key;
        private final boolean now;
        private final String taken;
        private final IntConsumer pick;

        Key(int x, int y, int w, int h, int key, boolean now, List<String> others, IntConsumer pick) {
            bounds(x, y, w, h);
            this.key = key;
            this.now = now;
            this.taken = others.isEmpty() ? null : "Already used by " + String.join(", ", others) + ".";
            this.pick = pick;
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            boolean hot = contains(mx, my);
            if (hot) {
                ui.cursor(CursorTypes.POINTING_HAND);
                if (taken != null) ui.tooltip(this, taken);
            }
            ui.round(x, y, width, height, ui.smallRadius(), now ? ui.theme.accent()
                    : hot ? Colors.withAlpha(ui.theme.accent(), 0x40) : ui.theme.track());
            int color = now ? ui.theme.onAccent() : taken == null ? ui.theme.text() : ui.theme.dim();
            ui.textCentered(ui.ellipsize(KeybindSetting.keyName(key), width - 4), x + width / 2,
                    Ui.centerY(y, height), color);
            if (taken != null) ui.round(right() - 5, y + 2, 3, 3, 1, Theme.WARN);
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (button != 0 || !contains(mx, my)) return false;
            ui.closePopover();
            pick.accept(key);
            return true;
        }
    }
}
