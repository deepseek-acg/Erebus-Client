package dev.erebus.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.List;

public final class ModeSetting extends Setting<String> {
    private final List<String> modes;

    public ModeSetting(String name, String description, String defaultValue, String... modes) {
        super(name, description, defaultValue);
        this.modes = List.of(modes);
    }

    /** Mode setting without a description. */
    public static ModeSetting of(String name, String defaultValue, String... modes) {
        return new ModeSetting(name, "", defaultValue, modes);
    }

    /** The modes on offer. */
    public List<String> modes() {
        return modes;
    }

    /** With one mode there is nothing to pick: a control that ignores every click is not shown. */
    @Override
    public boolean isVisible() {
        return super.isVisible() && modes.size() > 1;
    }

    public boolean is(String mode) {
        return get().equals(mode);
    }

    public void cycle(int dir) {
        set(modes.get(Math.floorMod(modes.indexOf(value) + dir, modes.size())));
    }

    @Override
    protected String sanitize(String v) {
        return modes.contains(v) ? v : null;
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(get());
    }

    @Override
    public void fromJson(JsonElement json) {
        if (json != null && json.isJsonPrimitive()) set(json.getAsString());
    }
}
