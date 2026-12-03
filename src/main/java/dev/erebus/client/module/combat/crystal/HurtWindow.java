package dev.erebus.client.module.combat.crystal;

/**
 * The opponent's server-side hurt cooldown, in client ticks (MC LivingEntity.java:1199-1213). For 10 server ticks after
 * a fresh hurt, a further hit applies only its excess over {@code lastHurt}, and does not restart the window.
 *
 * @param freeClickTick the first client tick whose click reaches the server after the 10-tick window has ended
 *                      ({@link Integer#MIN_VALUE}: no window running)
 * @param lastHurt      the f the window compares against (after difficulty and shield, before armour); NaN = unknown
 */
public record HurtWindow(int freeClickTick, float lastHurt) {
    /** No window: every click lands fresh. */
    public static final HurtWindow NONE = new HurtWindow(Integer.MIN_VALUE, 0f);

    /** Whether a click at {@code clickTick} arrives after the window (the hit is fresh). */
    public boolean freshAt(int clickTick) {
        return clickTick >= freeClickTick;
    }

    /**
     * f as vanilla applies it for a click at {@code clickTick}: fresh → f; inside the window → the excess
     * {@code max(0, f − lastHurt)}, or 0 when lastHurt is unknown (the conservative reading).
     */
    public float applied(float f, int clickTick) {
        if (freshAt(clickTick)) return f;
        if (Float.isNaN(lastHurt)) return 0f;
        return Math.max(0f, f - lastHurt);
    }
}
