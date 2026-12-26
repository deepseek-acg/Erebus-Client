package dev.erebus.client.setting;

import com.google.gson.JsonElement;

import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * A named, persisted value that the dashboard renders as an editing widget.
 * Shared by HUD elements and (later) modules.
 */
public abstract class Setting<T> {
    public final String id;
    public final String name;
    public final String description;
    protected final T defaultValue;
    /** What the module is built around: the default, except for a switch, which starts off whatever it is. */
    protected final T working;
    protected T value;
    private Consumer<T> onChange;
    private BooleanSupplier visible = () -> true;
    /** Section the setting is listed under in the dashboard; null = the default section. */
    public String group;
    /**
     * Whether it holds something about the player rather than how a module works (a friends list): settings shared with
     * someone else leave it out unless asked to.
     */
    public boolean personal;
    /** Whether Advanced mode has to be on for it to show; while it is off, {@link #safe} is used in its place. */
    private boolean advanced;
    private T safe;
    /** Whether Advanced mode is on: on until the client says, so a setting made on its own keeps its value. */
    private static BooleanSupplier advancedMode = () -> true;

    protected Setting(String name, String description, T defaultValue) {
        this(name, description, defaultValue, defaultValue);
    }

    /** With a {@link #working} value of its own, for a setting that starts off. */
    protected Setting(String name, String description, T defaultValue, T working) {
        this.id = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
        this.name = name;
        this.description = description;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
        this.working = working;
    }

    /** The value in use: the safe one for a minor setting while Advanced mode is off, else the one set. */
    public T get() {
        return advanced && !advancedMode.getAsBoolean() ? safe : value;
    }

    /** The value set, whatever Advanced mode says: what is saved and shown for editing. */
    public T chosen() {
        return value;
    }

    /** Tells every setting whether Advanced mode is on. */
    public static void advancedMode(BooleanSupplier on) {
        advancedMode = on;
    }

    /**
     * Marks it as a minor setting: hidden while Advanced mode is off, which then uses its {@link #working} value
     * instead of what was set, so a module isn't held up by a switch nobody can see. The value set is kept, and is back
     * in use when Advanced mode is.
     */
    public <S extends Setting<T>> S advanced() {
        return advanced(working);
    }

    /** {@link #advanced()} with a value to use while Advanced mode is off other than the default. */
    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S advanced(T safeValue) {
        this.advanced = true;
        this.safe = safeValue;
        return (S) this;
    }

    public boolean isAdvanced() {
        return advanced;
    }

    public void set(T v) {
        T sanitized = sanitize(v);
        if (sanitized == null || sanitized.equals(value)) return;
        value = sanitized;
        if (onChange != null) onChange.accept(value);
    }

    public T defaultValue() {
        return defaultValue;
    }

    public void reset() {
        set(defaultValue);
    }

    /** Sets the value the module is built around: for a config from when that was still the default. */
    public void useWorking() {
        set(working);
    }

    protected T sanitize(T v) {
        return v;
    }

    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S onChange(Consumer<T> listener) {
        this.onChange = listener;
        return (S) this;
    }

    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S visibleWhen(BooleanSupplier condition) {
        this.visible = condition;
        return (S) this;
    }

    /** Marks it as {@link #personal}. */
    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S personal() {
        this.personal = true;
        return (S) this;
    }

    public boolean isVisible() {
        return (!advanced || advancedMode.getAsBoolean()) && visible.getAsBoolean();
    }

    public abstract JsonElement toJson();

    public abstract void fromJson(JsonElement json);

    /**
     * Loads a value from a saved config or a share. {@code version} is the settings version that wrote it (0 when none
     * was written): a setting whose default has changed since moves a value nobody picked to the new one.
     */
    public void fromSaved(JsonElement json, int version) {
        fromJson(json);
    }
}
