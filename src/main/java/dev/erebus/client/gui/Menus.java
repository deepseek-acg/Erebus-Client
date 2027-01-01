package dev.erebus.client.gui;

import dev.erebus.client.Erebus;
import dev.erebus.client.gui.style.MenuStyle;
import dev.erebus.client.setting.KeybindSetting;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.Minecraft;

/** The client's menu in the shape the player picked (see {@link MenuStyle}). */
public final class Menus {
    private Menus() {
    }

    /** Opens the menu. */
    public static void open() {
        Minecraft.getInstance().gui.setScreen(MenuStyle.byLabel(Erebus.client().menuStyle.get()).create());
    }

    /** Switches to another shape, for the next time the menu is opened. */
    public static void use(MenuStyle style) {
        Erebus.client().menuStyle.set(style.label);
        MenuState.pick();
        Erebus.config().save();
    }

    /** Whether this key closes an open menu: the menu key does, unless that is switched off. */
    public static boolean closes(int key) {
        return Erebus.client().menuKeyCloses.get() && Erebus.menuKey() != null && KeybindSetting.isBindable(key)
                && KeyMappingHelper.getBoundKeyOf(Erebus.menuKey()).getValue() == key;
    }
}
