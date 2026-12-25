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
    /** The slider spreads values by ratio instead of evenly, for ranges spanning orders of magnitude. */
    private boolean log;
    /** This setting was saved as one number before it became a range, so a config may still hold that number. */
    private boolean legacyNumber;
    /** A saved single number is both ends, for a range that only splits a value that was one number (a delay). */
    private boolean legacyExact;
    /** What that single value started at, or null for the low end of the range's default. */
    private Double legacyDefault;
    /** The range this setting started at before its default changed, or null. */
    private Range formerDefault;
    /** The settings version the default changed in. */
    private int defaultChangedIn;
    private Range formattedFor;
    private String formatted;

    public RangeSetting(String name, String description, double low, double high,
                        double min, double max, double step) {
        super(name, description, new Range(low, high));
        this.min = min;
        this.max = max;
        this.step = step;
    }

    /**
     * Loads the single value this setting was saved as before it became a range, as the top speed, leaving the floor
     * it starts with. Only the settings that were one slider ask for this: a range that never had a single form
     * ignores a bare number, as it always has.
     */
    public RangeSetting legacyNumber() {
        this.legacyNumber = true;
        return this;
    }

    /** The two sliders this range replaced, so a config written before it still loads its values. */
    public RangeSetting legacy(String lowId, String highId) {
        this.legacyLow = lowId;
        this.legacyHigh = highId;
        return this;
    }

    /**
     * Loads the single value this setting was saved as before it became a range as both ends: a delay that was one
     * number stays exactly that number until the player changes it, instead of turning into a spread. The one value
     * that was the old default takes the new range, since nobody chose it.
     */
    public RangeSetting legacyExact() {
        this.legacyExact = true;
        return this;
    }

    /** {@link #legacyExact()} for a single value that started at {@code was} instead of the range's low end. */
    public RangeSetting legacyExact(double was) {
        this.legacyDefault = was;
        return legacyExact();
    }

    /**
     * The default this setting had before it changed. Every setting is saved, chosen or not, so a config would keep
     * the old default forever; a saved range that is exactly the old default was never picked, and loads as the new.
     *
     * @param changedIn the settings version ({@code ConfigManager.SETTINGS_VERSION}) that brought the new default. Only
     *                  a config older than it is moved: in a later one the old range was picked by hand, and stays
     */
    public RangeSetting formerDefault(int changedIn, double low, double high) {
        this.defaultChangedIn = changedIn;
        this.formerDefault = new Range(low, high);
        return this;
    }

    public RangeSetting unit(String unit) {
        this.unit = unit;
        this.formattedFor = null;
        return this;
    }

    /**
     * Spread the slider by ratio (each doubling the same distance), so the low values of a wide range like 5 – 3000
     * get as much of the track as the high ones. Needs min above 0.
     */
    public RangeSetting logScale() {
        this.log = min > 0;
        return this;
    }

    private double toFraction(double v) {
        if (max == min) return 0;
        if (log) return Math.log(v / min) / Math.log(max / min);
        return (v - min) / (max - min);
    }

    private double fromFraction(double f) {
        f = clamp(f);
        if (log) return min * Math.pow(max / min, f);
        return min + f * (max - min);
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
        return toFraction(value.low());
    }

    /** Normalized position of the high end between min and max. */
    public double highFraction() {
        return toFraction(value.high());
    }

    /** Moves the low end; it stops at the high one instead of crossing it. */
    public void setLowFraction(double f) {
        set(new Range(Math.min(snap(fromFraction(f)), value.high()), value.high()));
    }

    /** Moves the high end; it stops at the low one instead of crossing it. */
    public void setHighFraction(double f) {
        set(new Range(value.low(), Math.max(snap(fromFraction(f)), value.low())));
    }

    /** The range as text; rebuilt only when it changes, since sliders show it every frame. */
    public String format() {
        Range v = value;
        if (v.equals(formattedFor)) return formatted;
        formatted = Math.abs(v.low() - v.high()) < 1e-9 ? number(v.low()) + unit
                : number(v.low()) + " – " + number(v.high()) + unit;
        formattedFor = v;
        return formatted;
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
        if (json == null) return;
        // a config from before this setting was a range holds the one value it used to be: keep that as the top speed
        // and leave the gentle floor the range starts with, rather than dropping the player's number
        if (legacyNumber && json.isJsonPrimitive() && json.getAsJsonPrimitive().isNumber()) {
            double v = json.getAsDouble();
            set(new Range(Math.min(defaultValue.low(), v), v));
            return;
        }
        if (legacyExact && json.isJsonPrimitive() && json.getAsJsonPrimitive().isNumber()) {
            double v = snap(json.getAsDouble());
            // the value the old single slider started at is not a choice: it takes the new range. Anything else is
            // the number the player picked, and stays exactly that number.
            double was = snap(legacyDefault != null ? legacyDefault : defaultValue.low());
            set(Math.abs(v - was) < 1e-9 ? defaultValue : new Range(v, v));
            return;
        }
        Range saved = savedRange(json);
        if (saved != null) set(saved);
    }

    @Override
    public void fromSaved(JsonElement json, int version) {
        Range saved = savedRange(json);
        if (version < defaultChangedIn && formerDefault != null && saved != null
                && Math.abs(saved.low() - formerDefault.low()) < 1e-9
                && Math.abs(saved.high() - formerDefault.high()) < 1e-9) {
            reset();
            return;
        }
        fromJson(json);
    }

    /** The range a config holds as two numbers, or null when it holds something else. */
    private static Range savedRange(JsonElement json) {
        if (json == null || !json.isJsonArray()) return null;
        JsonArray a = json.getAsJsonArray();
        if (a.size() < 2 || !isNumber(a.get(0)) || !isNumber(a.get(1))) return null;
        return new Range(a.get(0).getAsDouble(), a.get(1).getAsDouble());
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
