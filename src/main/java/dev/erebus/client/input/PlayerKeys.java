package dev.erebus.client.input;

import com.mojang.blaze3d.platform.InputConstants;
import dev.erebus.client.Erebus;
import dev.erebus.client.module.Module;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.setting.Setting;
import net.minecraft.client.Minecraft;

/**
 * What the player themselves holds down, never what a module presses. The window system answers that on a computer; on
 * a phone, where a launcher makes the keys up, {@link HeldKeys} takes over when it can't. Also where the "only while
 * holding" keys of modules are read, which a tap can switch ({@link TapHold}).
 */
public final class PlayerKeys {
    private static final HeldKeys MOUSE = new HeldKeys();
    private static final HeldKeys KEYBOARD = new HeldKeys();
    private static final TapHold TAPS = new TapHold();

    private PlayerKeys() {
    }

    /** The game was sent a mouse button. */
    public static void mouseSent(int button, int action) {
        if (!InputSim.simulating()) MOUSE.sent(button, action != InputConstants.RELEASE);
    }

    /** The game was sent a key. */
    public static void keySent(int key, int action) {
        if (!InputSim.simulating() && KeybindSetting.isBindable(key)) {
            KEYBOARD.sent(key, action != InputConstants.RELEASE);
        }
    }

    /** Starts a client tick. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isWindowActive()) {
            MOUSE.clear();
            KEYBOARD.clear();
        }
        MOUSE.tick(PlayerKeys::systemMouse);
        KEYBOARD.tick(PlayerKeys::systemKey);
        if (!tapping() || mc.player == null || mc.player.isDeadOrDying()) TAPS.clear();
        else TAPS.keep(key -> holder(key) != null);
    }

    /** Whether the player holds a key down. */
    public static boolean keyDown(int key) {
        return KeybindSetting.isBindable(key) && KEYBOARD.held(key, systemKey(key));
    }

    /** Whether the player holds a mouse button down. */
    public static boolean mouseDown(int button) {
        return MOUSE.held(button, systemMouse(button));
    }

    /** Whether a module's hold key ({@link KeybindSetting#hold}) is held, or tapped on with Tap to hold. */
    public static boolean holding(int key) {
        return tapping() ? TAPS.held(key) : keyDown(key);
    }

    /** The player pressed a key while playing: with Tap to hold on it switches the hold key it is, if any. */
    public static void tapped(int key) {
        if (!tapping()) return;
        String who = holder(key);
        if (who != null) Notifications.info(who, TAPS.tap(key) ? "Holding. Tap again to let go." : "Let go.");
    }

    private static boolean tapping() {
        return Erebus.client().tapToHold.get();
    }

    /** The module that is on and has {@code key} as its hold key, or null. */
    private static String holder(int key) {
        for (Module m : Erebus.modules().all()) {
            if (!m.isAvailable() || !m.isEnabled()) continue;
            for (Setting<?> s : m.settings()) {
                if (s instanceof KeybindSetting k && k.isHold() && k.get() == key && k.isVisible()) return m.name;
            }
        }
        return null;
    }

    // ---- for the Input test: each part of the answer on its own

    /** Whether the game was sent a press without a release yet. */
    public static boolean sent(InputConstants.Key key) {
        return (isMouse(key) ? MOUSE : KEYBOARD).pressed(key.getValue());
    }

    /** What the window system says about it. */
    public static boolean system(InputConstants.Key key) {
        return isMouse(key) ? systemMouse(key.getValue()) : systemKey(key.getValue());
    }

    /** How held buttons ({@code mouse}) or keys are told: "not known yet", "asked" or "from presses". */
    public static String source(boolean mouse) {
        return switch ((mouse ? MOUSE : KEYBOARD).trust()) {
            case UNKNOWN -> "hold one to test";
            case SYSTEM -> "works";
            case PRESSES -> "follows presses";
        };
    }

    private static boolean isMouse(InputConstants.Key key) {
        return key.getType() == InputConstants.Type.MOUSE;
    }

    private static boolean systemKey(int key) {
        return KeybindSetting.isBindable(key) && InputConstants.isKeyDown(key);
    }

    /** InputConstants numbering: 1 left, 2 middle, 3 right, 4 and 5 extra. */
    private static boolean systemMouse(int button) {
        int mask = switch (button) {
            case InputConstants.MOUSE_BUTTON_LEFT -> org.lwjgl.sdl.SDLMouse.SDL_BUTTON_LMASK;
            case InputConstants.MOUSE_BUTTON_MIDDLE -> org.lwjgl.sdl.SDLMouse.SDL_BUTTON_MMASK;
            case InputConstants.MOUSE_BUTTON_RIGHT -> org.lwjgl.sdl.SDLMouse.SDL_BUTTON_RMASK;
            case InputConstants.MOUSE_BUTTON_4 -> org.lwjgl.sdl.SDLMouse.SDL_BUTTON_X1MASK;
            case InputConstants.MOUSE_BUTTON_5 -> org.lwjgl.sdl.SDLMouse.SDL_BUTTON_X2MASK;
            default -> 0;
        };
        return mask != 0 && (org.lwjgl.sdl.SDLMouse.SDL_GetMouseState(null, null) & mask) != 0;
    }
}
