package dev.erebus.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

/** An on/off switch. Every one starts off: nothing is on that the player didn't turn on. */
public final class BoolSetting extends Setting<Boolean> {
    /**
     * @param working the value the module is built around, on or off. It isn't the default, which is always off: it is
     *                used while Advanced mode hides the switch, and for configs from when it was the default.
     */
    public BoolSetting(String name, String description, boolean working) {
        super(name, description, false, working);
    }

    public BoolSetting(String name, boolean working) {
        this(name, "", working);
    }

    /** The settings version the default changed in, 0 for never. */
    private int defaultChangedIn;

    /**
     * The {@link #working} value was the other way round until {@code changedIn}: a config from before that holds the
     * old one because every setting is saved, not because anyone picked it (see {@link NumberSetting#formerDefault}).
     */
    public BoolSetting defaultFlipped(int changedIn) {
        this.defaultChangedIn = changedIn;
        return this;
    }

    @Override
    public void fromSaved(JsonElement json, int version) {
        if (version < defaultChangedIn) useWorking();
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
