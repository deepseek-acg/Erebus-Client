package dev.erebus.client.gui;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;

/** Erebus's way in without a key: two buttons in the corner of the pause screen, for a phone ({@link Touch}). */
public final class PauseButtons {
    private PauseButtons() {
    }

    public static void register() {
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (!Touch.pauseButtons() || !(screen instanceof PauseScreen pause) || !pause.showsPauseMenu()) return;
            Screens.getWidgets(screen).add(Button.builder(Component.literal("Erebus"), b -> Menus.open())
                    .bounds(6, 6, 90, 20).build());
            Screens.getWidgets(screen).add(Button.builder(Component.literal("Quick panel"),
                    b -> mc.gui.setScreen(new QuickPanelScreen())).bounds(6, 30, 90, 20).build());
        });
    }
}
