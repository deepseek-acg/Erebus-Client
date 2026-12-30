package dev.erebus.client.mixin;

import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Where a container screen sits and which slot the cursor is over; see {@link dev.erebus.client.util.Hovered}. */
@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenAccess {
    @Accessor("leftPos")
    int erebus$leftPos();

    @Accessor("topPos")
    int erebus$topPos();

    @Invoker("getHoveredSlot")
    SlotWidget erebus$hoveredSlotWidget();
}
