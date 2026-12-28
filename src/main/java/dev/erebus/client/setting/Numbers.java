package dev.erebus.client.setting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** Snapping and formatting shared by the numeric settings, so a single slider and a range end read the same. */
final class Numbers {
    private Numbers() {
    }

    /** Clamps to the setting's bounds, rounds onto its step grid and trims floating-point dust. */
    static double snap(double v, double min, double max, double step) {
        double snapped = step > 0 ? Math.round((v - min) / step) * step + min : v;
        snapped = Math.max(min, Math.min(max, snapped));
        return Math.round(snapped * 1e6) / 1e6;
    }

    /** Whole numbers for whole steps, one or two decimals otherwise, and only the ones there are for a finer step. */
    static String number(double v, double step) {
        if (step < 0.01) {
            return BigDecimal.valueOf(v).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        }
        return step >= 1 && Math.abs(step - Math.rint(step)) < 1e-9
                ? Integer.toString((int) Math.round(v))
                : String.format(Locale.ROOT, step >= 0.1 ? "%.1f" : "%.2f", v);
    }
}
