package dev.erebus.client.mixin;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The game's own mouse handler, so a simulated cursor move or button goes the way the mouse's would. */
@Mixin(MouseHandler.class)
public interface MouseHandlerAccess {
    @Invoker("onMove")
    void erebus$onMove(long window, double x, double y, double xrel, double yrel);

    @Invoker("onButton")
    void erebus$onButton(long window, MouseButtonInfo button, int action);

    /** The cursor's raw window position, which the handler's own methods keep private now. */
    @org.spongepowered.asm.mixin.gen.Accessor("xpos")
    double erebus$xpos();

    @org.spongepowered.asm.mixin.gen.Accessor("ypos")
    double erebus$ypos();
}
