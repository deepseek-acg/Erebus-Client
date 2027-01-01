package dev.erebus.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ModeSetting extends Setting<String> {
    private final List<String> modes;
    private int defaultChangedIn;
    private String formerDefault;
    /** What modes used to be called, for configs and shares saved under the old names. */
    private final Map<String, String> renamed = new HashMap<>();

    /**
     * @param working the mode the module is built around. It is also the default, unless one of {@code modes} turns the
     *                thing off ({@link #meansOff}): then that one is, as every switch starts off.
     */
    public ModeSetting(String name, String description, String working, String... modes) {
        super(name, description, List.of(modes).stream().filter(ModeSetting::meansOff).findFirst().orElse(working),
                working);
        this.modes = List.of(modes);
    }

    /** Whether this mode is the one that switches a setting off. */
    public static boolean meansOff(String mode) {
        return mode.equals("Off") || mode.equals("None") || mode.equals("Never");
    }

    /** Mode setting without a description. */
    public static ModeSetting of(String name, String working, String... modes) {
        return new ModeSetting(name, "", working, modes);
    }

    /**
     * For a default that was {@code old} before settings version {@code changedIn}: an older config holding it gets the
     * new default once, as with {@link NumberSetting#formerDefault}.
     */
    public ModeSetting formerDefault(int changedIn, String old) {
        this.defaultChangedIn = changedIn;
        this.formerDefault = old;
        return this;
    }

    /** For a mode that was called {@code was}: a config or share that still has the old name gets the mode. */
    public ModeSetting renamed(String was, String now) {
        renamed.put(was, now);
        return this;
    }

    @Override
    public void fromSaved(JsonElement json, int version) {
        fromJson(json);
        if (version < defaultChangedIn && value.equals(formerDefault)) reset();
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
        return new JsonPrimitive(value);
    }

    @Override
    public void fromJson(JsonElement json) {
        if (json == null || !json.isJsonPrimitive()) return;
        String saved = json.getAsString();
        set(modes.contains(saved) ? saved : renamed.getOrDefault(saved, saved));
    }
}
