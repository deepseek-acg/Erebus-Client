package dev.erebus.client.input;

import net.minecraft.client.Minecraft;

import java.util.ArrayDeque;

/**
 * Clicks the player makes with the mouse, for the Inputs HUD. A press is recorded the moment it happens rather than
 * sampled once a frame, so a quick click is never missed at a low frame rate, and a click a module makes (simulated
 * input working in a screen, or anything pressed while a screen is open) is not the player's and is left out.
 */
public final class MouseClicks {
    private static final long WINDOW_MS = 1000;
    private static final ArrayDeque<Long> LEFT = new ArrayDeque<>();
    private static final ArrayDeque<Long> RIGHT = new ArrayDeque<>();

    private MouseClicks() {
    }

    /**
     * A mouse button went down, as the game's event reports it (SDL numbering: 1 left, 2 middle, 3 right): counted for
     * the last-second rate unless a module or a screen made it.
     */
    public static void press(int sdlButton) {
        if (InputSim.simulating() || Minecraft.getInstance().gui.screen() != null) return;
        ArrayDeque<Long> clicks = queue(sdlButton == 1 ? 0 : sdlButton == 3 ? 1 : -1);
        if (clicks == null) return;
        long now = System.currentTimeMillis();
        clicks.addLast(now);
        // bounded even when the element is off: only the window is ever kept
        while (!clicks.isEmpty() && now - clicks.peekFirst() >= WINDOW_MS) clicks.removeFirst();
    }

    /** Clicks of a mouse button in the last second (0 left, 1 right). */
    public static int perSecond(int button) {
        ArrayDeque<Long> clicks = queue(button);
        if (clicks == null) return 0;
        long now = System.currentTimeMillis();
        while (!clicks.isEmpty() && now - clicks.peekFirst() >= WINDOW_MS) clicks.removeFirst();
        return clicks.size();
    }

    private static ArrayDeque<Long> queue(int button) {
        return button == 0 ? LEFT : button == 1 ? RIGHT : null;
    }
}
