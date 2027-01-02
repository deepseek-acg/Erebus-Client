package dev.erebus.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import com.mojang.blaze3d.platform.InputConstants;

/** A keyboard key code (SDL scancode), or {@link #NONE} when unbound. */
public final class KeybindSetting extends Setting<Integer> {
    public static final int NONE = -1;
    /**
     * The settings version ({@code ConfigManager.SETTINGS_VERSION}) since which key codes are SDL scancodes. Before
     * 26.4 they were GLFW key codes, whose numbers disagree with SDL's everywhere: a saved key with a lower version is
     * converted with {@link #fromGlfw} when it loads. Released 1.1.0 was settings version 7 and still saved GLFW
     * codes; version 6 was only 26.4 test builds, so everything older than 8 is read as GLFW.
     */
    public static final int SDL_KEYS_SINCE = 8;

    private boolean hold;

    public KeybindSetting(String name, String description, int defaultValue) {
        super(name, description, defaultValue);
    }

    public KeybindSetting(String name, int defaultValue) {
        this(name, "", defaultValue);
    }

    /** Marks a key that works only while it is held, which Tap to hold turns into a switch. */
    public KeybindSetting hold() {
        hold = true;
        return this;
    }

    public boolean isHold() {
        return hold;
    }

    public boolean isBound() {
        return isBindable(value);
    }

    /**
     * Whether {@code key} can be a keybind: a key code above zero. Unknown keys arrive as -1, the same value as
     * {@link #NONE}, so they must never be matched against unbound settings. Every key handler reads press codes the same
     * way.
     */
    public static boolean isBindable(int key) {
        return key > 0;
    }

    public String keyName() {
        return keyName(value);
    }

    public static String keyName(int key) {
        if (!isBindable(key)) return "None";
        return InputConstants.Type.KEYBOARD.getOrCreate(key).getDisplayName().getString();
    }

    /** Any key that cannot be bound is stored as {@link #NONE}, never as a negative code that could match a key press. */
    @Override
    protected Integer sanitize(Integer v) {
        return v == null || !isBindable(v) ? NONE : v;
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(value);
    }

    @Override
    public void fromJson(JsonElement json) {
        if (json != null && json.isJsonPrimitive() && json.getAsJsonPrimitive().isNumber()) set(json.getAsInt());
    }

    /** A config from before 26.4 (or 1.1.0) holds a GLFW key code: it is converted when saved with an older version. */
    @Override
    public void fromSaved(JsonElement json, int version) {
        if (version < SDL_KEYS_SINCE && json != null && json.isJsonPrimitive() && json.getAsJsonPrimitive().isNumber()) {
            set(fromGlfw(json.getAsInt()));
        } else {
            fromJson(json);
        }
    }

    /**
     * The SDL scancode for a GLFW key code, as saved by a build from before 26.4, or {@link #NONE} when there is no
     * such key. Read as a scancode, an old code would bind a different key or none at all.
     */
    public static int fromGlfw(int glfw) {
        if (glfw <= 0) return NONE;
        // letters: GLFW A-Z is 65-90, SDL A-Z is 4-29
        if (glfw >= 65 && glfw <= 90) return glfw - 61;
        // digits: GLFW 0-9 is 48-57; SDL 1-9 is 30-38 and 0 is 39
        if (glfw >= 48 && glfw <= 57) return glfw == 48 ? 39 : glfw - 18;
        // F1-F12: GLFW 290-301, SDL 58-69; F13-F24: GLFW 302-313, SDL 104-115
        if (glfw >= 290 && glfw <= 301) return glfw - 232;
        if (glfw >= 302 && glfw <= 313) return glfw - 198;
        return switch (glfw) {
            case 32 -> 44;   // space
            case 39 -> 52;   // apostrophe
            case 44 -> 54;   // comma
            case 45 -> 45;   // minus
            case 46 -> 55;   // period
            case 47 -> 56;   // slash
            case 59 -> 51;   // semicolon
            case 61 -> 46;   // equal
            case 91 -> 47;   // left bracket
            case 92 -> 49;   // backslash
            case 93 -> 48;   // right bracket
            case 96 -> 53;   // grave accent
            case 256 -> 41;  // escape
            case 257 -> 40;  // enter
            case 258 -> 43;  // tab
            case 259 -> 42;  // backspace
            case 260 -> 73;  // insert
            case 261 -> 76;  // delete
            case 262 -> 79;  // right arrow
            case 263 -> 80;  // left arrow
            case 264 -> 81;  // down arrow
            case 265 -> 82;  // up arrow
            case 266 -> 75;  // page up
            case 267 -> 78;  // page down
            case 268 -> 74;  // home
            case 269 -> 77;  // end
            case 280 -> 57;  // caps lock
            case 281 -> 71;  // scroll lock
            case 282 -> 83;  // num lock
            case 283 -> 70;  // print screen
            case 284 -> 72;  // pause
            case 320 -> 98;  // keypad 0
            case 321 -> 89;  // keypad 1
            case 322 -> 90;  // keypad 2
            case 323 -> 91;  // keypad 3
            case 324 -> 92;  // keypad 4
            case 325 -> 93;  // keypad 5
            case 326 -> 94;  // keypad 6
            case 327 -> 95;  // keypad 7
            case 328 -> 96;  // keypad 8
            case 329 -> 97;  // keypad 9
            case 330 -> 99;  // keypad decimal
            case 331 -> 84;  // keypad divide
            case 332 -> 85;  // keypad multiply
            case 333 -> 86;  // keypad subtract
            case 334 -> 87;  // keypad add
            case 335 -> 88;  // keypad enter
            case 336 -> 103; // keypad equal
            case 340 -> 225; // left shift
            case 341 -> 224; // left control
            case 342 -> 226; // left alt
            case 343 -> 227; // left super
            case 344 -> 229; // right shift
            case 345 -> 228; // right control
            case 346 -> 230; // right alt
            case 347 -> 231; // right super
            case 348 -> 101; // menu
            default -> NONE;
        };
    }
}
