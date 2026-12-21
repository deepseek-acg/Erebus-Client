package dev.erebus.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public final class NumberSetting extends Setting<Double> {
    public final double min;
    public final double max;
    public final double step;
    private String unit = "";
    /** Defaults this setting had before it changed; a saved value equal to any of them loads as the new default. */
    private double[] formerDefaults = new double[0];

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
     * The defaults this setting had before it changed. Every setting is saved, chosen or not, so a config would keep
     * an old default forever; a saved value equal to one of them was never picked, and loads as the new default. More
     * than one is given when the old default was rounded onto the step grid on load and saved back rounded.
     */
    public NumberSetting formerDefault(double... oldDefaults) {
        this.formerDefaults = oldDefaults.clone();
        return this;
    }

    public int intValue() {
        return (int) Math.round(value);
    }

    public float floatValue() {
        return value.floatValue();
    }

    /** Normalized position of the value between min and max. */
    public double fraction() {
        return max == min ? 0 : (value - min) / (max - min);
    }

    public void setFraction(double f) {
        set(min + Math.max(0, Math.min(1, f)) * (max - min));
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
        if (json == null || !json.isJsonPrimitive() || !json.getAsJsonPrimitive().isNumber()) return;
        double saved = json.getAsDouble();
        boolean untouched = false;
        for (double old : formerDefaults) untouched |= Math.abs(saved - old) < 1e-9;
        set(untouched ? defaultValue : saved);
    }
}
