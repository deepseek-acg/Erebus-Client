package dev.erebus.client.gui.widget;

import com.mojang.blaze3d.platform.InputConstants;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.gui.Touch;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.input.KeyGuard;
import dev.erebus.client.input.KeyUses;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Colors;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;

import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Click, then press a key to bind it. Escape cancels; Backspace or Delete unbinds. The arrow at its end opens every key
 * as a list ({@link KeyPicker}), as a tap anywhere on it does in Touch mode. A warning sign says when the key already
 * does something else.
 */
public final class KeybindButton extends Widget {
    private final IntSupplier getter;
    private final IntConsumer setter;
    /** What the key is for: the setting, macro, set or key mapping. */
    private final Object owner;
    private static final int LIST = 13;
    /** What else the key does, looked up again when the key changes and once a second. */
    private List<String> others = List.of();
    private int checkedKey = KeybindSetting.NONE;
    private long checkedAt;

    public KeybindButton(int x, int y, int w, int h, Object owner, IntSupplier getter, IntConsumer setter) {
        bounds(x, y, w, h);
        this.owner = owner;
        this.getter = getter;
        this.setter = setter;
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        boolean listening = ui.isFocused(this);
        boolean hot = contains(mx, my);
        if (hot) ui.cursor(CursorTypes.POINTING_HAND);
        int bg = listening ? ui.theme.accent() : hot ? Colors.withAlpha(ui.theme.accent(), 0x40) : ui.theme.track();
        ui.round(x, y, width, height, ui.smallRadius(), bg);
        String label = listening ? "Press a key..." : KeybindSetting.keyName(getter.getAsInt());
        int color = listening ? ui.theme.onAccent() : ui.theme.text();
        int left = x + 4, room = width - LIST - 5;
        String taken = listening ? null : taken();
        if (taken != null) {
            ui.warningSign(left, Ui.centerY(y, height), Theme.WARN);
            left += 11;
            room -= 11;
            if (hot) ui.tooltip(owner, taken);
        }
        ui.textCentered(ui.ellipsize(label, room), left + room / 2, Ui.centerY(y, height), color);
        ui.icon(Icon.CHEVRON_DOWN, right() - LIST + 2, y + (height - 7) / 2f, 7,
                Colors.mulAlpha(color, hot && overList(mx) ? 1f : 0.5f));
    }

    private boolean overList(double mx) {
        return mx >= right() - LIST;
    }

    /** Says what else the key does, or null when it is free. */
    private String taken() {
        int key = getter.getAsInt();
        long now = System.currentTimeMillis();
        if (key != checkedKey || now - checkedAt > 1000) {
            checkedKey = key;
            checkedAt = now;
            others = KeybindSetting.isBindable(key) ? KeyUses.others(KeyUses.all(), key, owner) : List.of();
        }
        return others.isEmpty() ? null : "This key is also used by " + String.join(", ", others) + ".";
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        if (!contains(mx, my)) return false;
        if (button == 1) {
            setter.accept(KeybindSetting.NONE);
            ui.focus(null);
            return true;
        }
        if (button == 0 && (overList(mx) || Touch.on() && !ui.isFocused(this))) {
            KeyPicker.open(ui, this, owner, getter.getAsInt(),
                    key -> KeyGuard.canBind(key, boundKey(ui, true), boundKey(ui, false)), setter,
                    () -> ui.focus(this));
            return true;
        }
        ui.focus(ui.isFocused(this) ? null : this);
        return true;
    }

    @Override
    public boolean keyPressed(Ui ui, int key, int modifiers) {
        if (key == InputConstants.KEY_ESCAPE) {
            ui.focus(null);
        } else if (key == InputConstants.KEY_BACKSPACE || key == InputConstants.KEY_DELETE) {
            setter.accept(KeybindSetting.NONE);
            ui.focus(null);
        } else if (!KeyGuard.canBind(key, boundKey(ui, true), boundKey(ui, false))) {
            // an unknown Fn or media key (its -1 code would clear the bind), or a game debug key (a bind that would
            // never fire): keep listening
        } else {
            setter.accept(key);
            ui.focus(null);
        }
        ui.swallowNextChar();
        return true;
    }

    /** The key the game's debug modifier ({@code modifier}) or debug overlay ({@code !modifier}) is bound to now. */
    private static int boundKey(Ui ui, boolean modifier) {
        if (ui.mc == null || ui.mc.options == null) return KeybindSetting.NONE;
        var mapping = modifier ? ui.mc.options.keyDebugModifier : ui.mc.options.keyDebugOverlay;
        return mapping == null ? KeybindSetting.NONE : KeyMappingHelper.getBoundKeyOf(mapping).getValue();
    }
}
