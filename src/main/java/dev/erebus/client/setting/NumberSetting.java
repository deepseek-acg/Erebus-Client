package dev.erebus.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.math.BigDecimal;
import java.math.MathContext;

public final class NumberSetting extends Setting<Double> {
    public final double min;
    public final double max;
    public final double step;
    private String unit = "";
    private boolean fine;
    /** Defaults this setting had before it changed (see {@link #formerDefault}). */
    private double[] formerDefaults = new double[0];
    /** The settings version the default changed in. */
    private int defaultChangedIn;

    public NumberSetting(String name, String description, double defaultValue, double min, double max, double step) {
        super(name, description, defaultValue);
        this.min = min;
        this.max = max;
        this.step = step;
    }

    public NumberSetting(String name, double defaultValue, double min, double max, double step) {
        this(name, "", defaultValue, min, max, step);
    }

    public NumberSetting unit(String unit) {
        this.unit = unit;
        return this;
    }

    /**
     * Gives most of the slider to the small values, for a setting from 0 whose steps are far finer than a pixel of an
     * even one. Dragged, it stops at two digits (0.0013, 0.27, 4.1); any step in between can be typed.
     */
    public NumberSetting fine() {
        this.fine = true;
        return this;
    }

    public boolean isFine() {
        return fine;
    }

    /** What the value is counted in, as it is shown after the number; empty for a plain number. */
    public String unit() {
        return unit;
    }

    /** The value without its unit, as it would be typed. */
    public String text() {
        return Numbers.number(value, step);
    }

    /**
     * The defaults this setting had before it changed. Every setting is saved, chosen or not, so a config would keep
     * an old default forever; a saved value equal to one of them was never picked, and loads as the new default. More
     * than one is given when the old default was rounded onto the step grid on load and saved back rounded.
     *
     * @param changedIn the settings version ({@code ConfigManager.SETTINGS_VERSION}) that brought the new default. Only
     *                  a config older than it is moved: in a later one the old value was picked by hand, and stays
     */
    public NumberSetting formerDefault(int changedIn, double... oldDefaults) {
        this.defaultChangedIn = changedIn;
        this.formerDefaults = oldDefaults.clone();
        return this;
    }

    public int intValue() {
        return (int) Math.round(get());
    }

    public float floatValue() {
        return get().floatValue();
    }

    /** Normalized position of the value between min and max. */
    public double fraction() {
        double f = max == min ? 0 : (value - min) / (max - min);
        return fine ? Math.cbrt(f) : f;
    }

    public void setFraction(double f) {
        double part = Math.max(0, Math.min(1, f));
        if (fine) set(new BigDecimal(min + part * part * part * (max - min)).round(new MathContext(2)).doubleValue());
        else set(min + part * (max - min));
    }

    @Override
    protected Double sanitize(Double v) {
        if (v == null || v.isNaN()) return null;
        return Numbers.snap(v, min, max, step);
    }

    public String format() {
        return Numbers.number(value, step) + unit;
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(value);
    }

    @Override
    public void fromJson(JsonElement json) {
        if (isNumber(json)) set(json.getAsDouble());
    }

    @Override
    public void fromSaved(JsonElement json, int version) {
        if (version < defaultChangedIn && isNumber(json)) {
            double saved = json.getAsDouble();
            for (double old : formerDefaults) {
                if (Math.abs(saved - old) < 1e-9) {
                    reset();
                    return;
                }
            }
        }
        fromJson(json);
    }

    private static boolean isNumber(JsonElement json) {
        return json != null && json.isJsonPrimitive() && json.getAsJsonPrimitive().isNumber();
    }
}
