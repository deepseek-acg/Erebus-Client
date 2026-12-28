package dev.erebus.client.gui;

import dev.erebus.client.Erebus;
import dev.erebus.client.gui.dashboard.DashboardScreen;
import dev.erebus.client.gui.dropdown.DropdownScreen;
import dev.erebus.client.setting.KeybindSetting;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.Minecraft;

/** The client's menu in the shape the player picked: the dashboard window or the dropdown panels. */
public final class Menus {
    private Menus() {
    }

    /** Opens the menu. */
    public static void open() {
        Minecraft.getInstance().gui.setScreen(Erebus.client().menuStyle.is("Dropdown") ? new DropdownScreen()
                : new DashboardScreen());
    }

    /** Switches to the other shape, now and for the next time the menu is opened. */
    public static void use(String style) {
        Erebus.client().menuStyle.set(style);
        Erebus.config().save();
        open();
    }

    /** Whether this key closes an open menu: the menu key does, unless that is switched off. */
    public static boolean closes(int key) {
        return Erebus.client().menuKeyCloses.get() && Erebus.menuKey() != null && KeybindSetting.isBindable(key)
                && KeyMappingHelper.getBoundKeyOf(Erebus.menuKey()).getValue() == key;
    }
}
