package dev.erebus.client.setting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/**
 * A low-high range of one value, rendered as a single slider with two ends: a reaction time, a click speed or a
 * distance range is set in one place, and the low end can never be dragged past the high one.
 */
public final class RangeSetting extends Setting<RangeSetting.Range> {
    /** The two ends of the range. */
    public record Range(double low, double high) {
    }

    public final double min;
    public final double max;
    public final double step;
    private String unit = "";
    private String legacyLow = "";
    private String legacyHigh = "";

    public RangeSetting(String name, String description, double low, double high,
                        double min, double max, double step) {
        super(name, description, new Range(low, high));
        this.min = min;
        this.max = max;
        this.step = step;
    }

    /** The two sliders this range replaced, so a config written before it still loads its values. */
    public RangeSetting legacy(String lowId, String highId) {
        this.legacyLow = lowId;
        this.legacyHigh = highId;
        return this;
    }

    public RangeSetting unit(String unit) {
        this.unit = unit;
        return this;
    }

    public double low() {
        return value.low();
    }

    public double high() {
        return value.high();
    }

    public float lowFloat() {
        return (float) value.low();
    }

    public float highFloat() {
        return (float) value.high();
    }

    public int lowInt() {
        return (int) Math.round(value.low());
    }

    public int highInt() {
        return (int) Math.round(value.high());
    }

    /** Normalized position of the low end between min and max. */
    public double lowFraction() {
        return max == min ? 0 : (value.low() - min) / (max - min);
    }

    /** Normalized position of the high end between min and max. */
    public double highFraction() {
        return max == min ? 0 : (value.high() - min) / (max - min);
    }

    /** Moves the low end; it stops at the high one instead of crossing it. */
    public void setLowFraction(double f) {
        set(new Range(Math.min(snap(min + clamp(f) * (max - min)), value.high()), value.high()));
    }

    /** Moves the high end; it stops at the low one instead of crossing it. */
    public void setHighFraction(double f) {
        set(new Range(value.low(), Math.max(snap(min + clamp(f) * (max - min)), value.low())));
    }

    public String format() {
        if (Math.abs(value.low() - value.high()) < 1e-9) return number(value.low()) + unit;
        return number(value.low()) + " – " + number(value.high()) + unit;
    }

    @Override
    protected Range sanitize(Range r) {
        if (r == null || Double.isNaN(r.low()) || Double.isNaN(r.high())) return null;
        double lo = snap(r.low()), hi = snap(r.high());
        return lo <= hi ? new Range(lo, hi) : new Range(hi, lo);
    }

    @Override
    public JsonElement toJson() {
        JsonArray a = new JsonArray();
        a.add(new JsonPrimitive(value.low()));
        a.add(new JsonPrimitive(value.high()));
        return a;
    }

    @Override
    public void fromJson(JsonElement json) {
        if (json == null || !json.isJsonArray()) return;
        JsonArray a = json.getAsJsonArray();
        if (a.size() < 2 || !isNumber(a.get(0)) || !isNumber(a.get(1))) return;
        set(new Range(a.get(0).getAsDouble(), a.get(1).getAsDouble()));
    }

    /** Loads the values of the two sliders this range replaced, when the config still has them. */
    public void fromLegacy(JsonObject o) {
        if (legacyLow.isEmpty() || legacyHigh.isEmpty()) return;
        JsonElement lo = o.get(legacyLow), hi = o.get(legacyHigh);
        if (!isNumber(lo) || !isNumber(hi)) return;
        set(new Range(lo.getAsDouble(), hi.getAsDouble()));
    }

    private double snap(double v) {
        return Numbers.snap(v, min, max, step);
    }

    private String number(double v) {
        return Numbers.number(v, step);
    }

    private static double clamp(double f) {
        return Math.max(0, Math.min(1, f));
    }

    private static boolean isNumber(JsonElement e) {
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber();
    }
}
