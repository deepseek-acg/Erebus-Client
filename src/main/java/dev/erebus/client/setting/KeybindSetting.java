package dev.erebus.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import com.mojang.blaze3d.platform.InputConstants;

/** A keyboard key code (GLFW), or {@link #NONE} when unbound. */
public final class KeybindSetting extends Setting<Integer> {
    public static final int NONE = -1;

    public KeybindSetting(String name, String description, int defaultValue) {
        super(name, description, defaultValue);
    }

    public KeybindSetting(String name, int defaultValue) {
        this(name, "", defaultValue);
    }

    public boolean isBound() {
        return isBindable(value);
    }

    /**
     * Whether {@code key} can be a keybind: a GLFW key code above zero. Unknown keys arrive as -1, the same value as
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
        return InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString();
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
}
