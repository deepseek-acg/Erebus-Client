package dev.erebus.client.util;

import dev.erebus.client.mixin.ContainerScreenAccess;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.jspecify.annotations.Nullable;

/** Reads the slot under the cursor. It lives outside the mixin, which may hold nothing but accessors. */
public final class Hovered {
    private Hovered() {
    }

    /** The slot the cursor is over, or null when it is over none. */
    public static @Nullable Slot slot(AbstractContainerScreen<?> screen) {
        SlotWidget w = ((ContainerScreenAccess) screen).erebus$hoveredSlotWidget();
        return w == null ? null : w.slot();
    }
}
