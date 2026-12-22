package dev.erebus.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.List;
import java.util.function.BooleanSupplier;

public final class ModeSetting extends Setting<String> {
    private final List<String> modes;
    /** A mode that isn't offered until its lock opens, and that lock. */
    private String lockedMode;
    private BooleanSupplier open;

    public ModeSetting(String name, String description, String defaultValue, String... modes) {
        super(name, description, defaultValue);
        this.modes = List.of(modes);
    }

    /** Mode setting without a description. */
    public static ModeSetting of(String name, String defaultValue, String... modes) {
        return new ModeSetting(name, "", defaultValue, modes);
    }

    /**
     * Leaves {@code mode} out until {@code open} says so. A saved choice of it is kept, but reads as the default
     * while it is locked.
     */
    public ModeSetting lock(String mode, BooleanSupplier open) {
        lockedMode = mode;
        this.open = open;
        return this;
    }

    private boolean locked(String mode) {
        return mode.equals(lockedMode) && !open.getAsBoolean();
    }

    /** The modes on offer right now. */
    public List<String> modes() {
        return modes.stream().filter(m -> !locked(m)).toList();
    }

    /** With one mode on offer there is nothing to pick: a control that ignores every click is not shown. */
    @Override
    public boolean isVisible() {
        return super.isVisible() && modes().size() > 1;
    }

    /** The mode in effect: the chosen one, or the default while that one is locked. */
    @Override
    public String get() {
        return locked(value) ? defaultValue : value;
    }

    public boolean is(String mode) {
        return get().equals(mode);
    }

    public void cycle(int dir) {
        List<String> offered = modes();
        if (offered.size() < 2) return; // nothing to pick, and a locked choice is not to be written over
        set(offered.get(Math.floorMod(offered.indexOf(get()) + dir, offered.size())));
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
        if (json != null && json.isJsonPrimitive()) set(json.getAsString());
    }
}
