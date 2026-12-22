package dev.erebus.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public final class BoolSetting extends Setting<Boolean> {
    public BoolSetting(String name, String description, boolean defaultValue) {
        super(name, description, defaultValue);
    }

    public BoolSetting(String name, boolean defaultValue) {
        this(name, "", defaultValue);
    }

    /** The settings version the default changed in, 0 for never. */
    private int defaultChangedIn;

    /**
     * The default was the other way round until {@code changedIn}: a config from before that holds the old one because
     * every setting is saved, not because anyone picked it (see {@link NumberSetting#formerDefault}).
     */
    public BoolSetting defaultFlipped(int changedIn) {
        this.defaultChangedIn = changedIn;
        return this;
    }

    @Override
    public void fromSaved(JsonElement json, int version) {
        if (version < defaultChangedIn) reset();
        else fromJson(json);
    }

    public void toggle() {
        set(!value);
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(value);
    }

    @Override
    public void fromJson(JsonElement json) {
        if (json != null && json.isJsonPrimitive() && json.getAsJsonPrimitive().isBoolean()) set(json.getAsBoolean());
    }
}
